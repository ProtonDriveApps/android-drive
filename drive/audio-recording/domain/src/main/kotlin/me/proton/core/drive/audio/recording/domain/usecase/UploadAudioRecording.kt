/*
 * Copyright (c) 2026 Proton AG.
 * This file is part of Proton Core.
 *
 * Proton Core is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Core is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Core.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.core.drive.audio.recording.domain.usecase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.audio.recording.domain.entity.AUDIO_RECORDING_EXTENSION
import me.proton.core.drive.audio.recording.domain.entity.AUDIO_RECORDING_FOLDER
import me.proton.core.drive.audio.recording.domain.entity.AUDIO_RECORDING_MIME_TYPE
import me.proton.core.drive.audio.recording.domain.entity.TRANSCRIPT_EXTENSION
import me.proton.core.drive.audio.recording.domain.entity.TRANSCRIPT_MIME_TYPE
import me.proton.core.drive.audio.recording.domain.entity.UploadNotStartedException
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.extension.trimForbiddenChars
import me.proton.core.drive.base.domain.usecase.CreateUuid
import me.proton.core.drive.base.domain.usecase.GetPermanentTempFolder
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.crypto.domain.usecase.GetDecryptedDriveLink
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.InvalidLinkName
import me.proton.core.drive.link.domain.usecase.ValidateLinkName
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.usecase.AddPendingFileFromFile
import me.proton.core.drive.pending.upload.domain.usecase.AddPendingFileFromText
import me.proton.core.drive.pending.upload.domain.usecase.CompletePendingFile
import me.proton.core.drive.pending.upload.domain.usecase.DeletePendingUploads
import me.proton.core.drive.pending.upload.domain.usecase.GetPendingFileFolder
import me.proton.core.drive.pending.upload.domain.usecase.UploadPendingFiles
import me.proton.core.drive.pending.upload.domain.util.PendingFileName
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

/**
 * Adds a recording, its transcript, or both as pending files of a folder, as `<name>.m4a` and
 * `<name>.txt` with the name trimmed, and starts their upload.
 *
 * - Each file name is checked as the upload names the file: without forbidden characters, then
 *   [ValidateLinkName]. Nothing is added when the check fails, and
 *   [InvalidLinkName.ExceedsMaxLength] carries the limit for the name without its extension.
 * - Only a file directly in the user's [AUDIO_RECORDING_FOLDER] is accepted.
 * - If a file cannot be added, no pending file is left and the recording stays in place, unless the
 *   recording can no longer be moved back: then it stays pending with the transcript, its addition
 *   is completed again, and [UploadNotStartedException] carries the cause, as when the upload
 *   cannot start.
 * - The recording keeps the time it was last modified.
 * - A recording that is not uploaded is deleted once the transcript is a pending file.
 * - If the upload cannot start, the files stay pending and [UploadNotStartedException] carries the
 *   cause.
 */
class UploadAudioRecording @Inject constructor(
    private val getPermanentTempFolder: GetPermanentTempFolder,
    private val getDriveLink: GetDecryptedDriveLink,
    private val validateLinkName: ValidateLinkName,
    private val createUuid: CreateUuid,
    private val addPendingFileFromFile: AddPendingFileFromFile,
    private val addPendingFileFromText: AddPendingFileFromText,
    private val completePendingFile: CompletePendingFile,
    private val getPendingFileFolder: GetPendingFileFolder,
    private val deletePendingUploads: DeletePendingUploads,
    private val uploadPendingFiles: UploadPendingFiles
) {

    @Suppress("LongParameterList")
    suspend operator fun invoke(
        userId: UserId,
        folderId: FolderId,
        file: File,
        name: String,
        includeAudio: Boolean,
        transcript: String?,
        coroutineContext: CoroutineContext = Dispatchers.IO
    ): Result<Unit> = coRunCatchingException(coroutineContext) {
        require(includeAudio || transcript != null) { "Nothing to upload" }
        require(name.isNotBlank()) { "No name" }
        listOfNotNull(
            AUDIO_RECORDING_EXTENSION.takeIf { includeAudio },
            TRANSCRIPT_EXTENSION.takeIf { transcript != null }
        ).forEach { extension -> validateFileName(name.trim(), extension) }
        val recordings = getPermanentTempFolder(userId, AUDIO_RECORDING_FOLDER, coroutineContext).canonicalFile
        require(file.canonicalFile.parentFile == recordings) { "Not a recording" }
        val folder = getDriveLink(userId, folderId).toResult().getOrThrow()
        withContext(NonCancellable) {
            val pendingUploads = addPendingFiles(
                userId = userId,
                folder = folder,
                recording = file.takeIf { includeAudio },
                transcript = transcript,
                name = name.trim()
            )
            if (!includeAudio) {
                file.delete()
            }
            uploadPendingFiles(
                folder = folder,
                ids = pendingUploads.map { pendingUpload -> pendingUpload.id },
                background = true,
                priority = UploadFileLink.USER_PRIORITY
            ).onFailure { error -> throw UploadNotStartedException(error) }
        }
    }

    private fun validateFileName(name: String, extension: String) {
        validateLinkName("$name.$extension".trimForbiddenChars()).onFailure { error ->
            throw if (error is InvalidLinkName.ExceedsMaxLength) {
                InvalidLinkName.ExceedsMaxLength(error.maxLength - extension.length - 1)
            } else {
                error
            }
        }
    }

    private suspend fun addPendingFiles(
        userId: UserId,
        folder: DriveLink.Folder,
        recording: File?,
        transcript: String?,
        name: String
    ): List<PendingUpload> {
        val text = transcript?.let { addTranscript(userId, folder, transcript, name) }
        val audio = recording?.let {
            addRecording(userId, folder, recording, name).onFailure { error ->
                if (error !is UploadNotStartedException) {
                    text?.let {
                        deletePendingUploads(userId, setOf(text.id)).onFailure { e -> error.addSuppressed(e) }
                    }
                }
            }.getOrThrow()
        }
        return listOfNotNull(audio, text)
    }

    private suspend fun addTranscript(
        userId: UserId,
        folder: DriveLink.Folder,
        transcript: String,
        name: String
    ): PendingUpload {
        val id = createUuid().toString()
        return addPendingFileFromText(
            userId = userId,
            text = transcript,
            name = "$name.$TRANSCRIPT_EXTENSION",
            origin = PendingUpload.Origin.AUDIO_RECORDING,
            destination = folder.id,
            id = id,
            mimeType = TRANSCRIPT_MIME_TYPE
        ).onFailure { error ->
            deletePendingUploads(userId, setOf(id)).onFailure { e -> error.addSuppressed(e) }
        }.getOrThrow()
    }

    private suspend fun addRecording(
        userId: UserId,
        folder: DriveLink.Folder,
        recording: File,
        name: String
    ): Result<PendingUpload> {
        val id = createUuid().toString()
        val fileName = "$name.$AUDIO_RECORDING_EXTENSION"
        val lastModified = recording.lastModified().takeIf { time -> time > 0 }
        val result = addPendingFileFromFile(
            userId = userId,
            file = recording,
            name = fileName,
            origin = PendingUpload.Origin.AUDIO_RECORDING,
            destination = folder.id,
            id = id,
            mimeType = AUDIO_RECORDING_MIME_TYPE
        ).onSuccess { pendingUpload ->
            lastModified?.let { time -> pendingFile(userId, id, pendingUpload.name).setLastModified(time) }
        }
        val error = result.exceptionOrNull() ?: return result
        if (!recording.exists()) {
            putBack(userId, id, fileName, recording).onFailure { e -> error.addSuppressed(e) }
        }
        if (!recording.exists() && pendingFile(userId, id, fileName).isFile) {
            keepPending(userId, id, fileName, lastModified).onFailure { e -> error.addSuppressed(e) }
            return Result.failure(UploadNotStartedException(error))
        }
        lastModified?.let { time -> recording.takeIf { recording.exists() }?.setLastModified(time) }
        return result
    }

    private suspend fun putBack(
        userId: UserId,
        id: String,
        fileName: String,
        recording: File
    ): Result<Unit> = coRunCatchingException {
        val committed = pendingFile(userId, id, fileName)
        if (committed.isFile) {
            if (!committed.renameTo(recording)) throw IOException("Cannot move the recording back")
            deletePendingUploads(userId, setOf(id)).getOrThrow()
        }
    }

    private suspend fun keepPending(
        userId: UserId,
        id: String,
        fileName: String,
        lastModified: Long?
    ): Result<PendingUpload> = coRunCatchingException {
        lastModified?.let { time -> pendingFile(userId, id, fileName).setLastModified(time) }
        completePendingFile(userId, id).getOrThrow()
    }

    private suspend fun pendingFile(
        userId: UserId,
        id: String,
        fileName: String
    ): File = File(getPendingFileFolder(userId, id), PendingFileName.encode(fileName))
}
