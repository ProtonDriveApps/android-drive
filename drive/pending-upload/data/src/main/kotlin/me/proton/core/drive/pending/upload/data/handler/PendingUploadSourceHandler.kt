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

package me.proton.core.drive.pending.upload.data.handler

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.extension.bytes
import me.proton.core.drive.base.domain.extension.toHex
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.GetCacheFolder
import me.proton.core.drive.base.domain.usecase.GetDownloadStagingTempFolder
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.link.domain.extension.decryptedFileName
import me.proton.core.drive.linkdownload.domain.entity.DownloadState
import me.proton.core.drive.linkdownload.domain.usecase.SetDownloadState
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.extension.revisionUid
import me.proton.core.drive.linkupload.domain.extension.volumeType
import me.proton.core.drive.pending.upload.domain.entity.PendingFile
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.extension.isWrittenByThisApp
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.pending.upload.domain.usecase.GetPendingFileFromUri
import me.proton.core.drive.pending.upload.domain.usecase.ShouldKeepUploadedFileLocally
import me.proton.core.drive.upload.domain.entity.UploadSourceResult
import me.proton.core.drive.upload.domain.handler.UploadSourceHandler
import me.proton.core.util.kotlin.CoreLogger
import me.proton.drive.sdk.entity.RevisionUid
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestOutputStream
import java.security.MessageDigest
import javax.inject.Inject

class PendingUploadSourceHandler @Inject constructor(
    private val getPendingFileFromUri: GetPendingFileFromUri,
    private val shouldKeepUploadedFileLocally: ShouldKeepUploadedFileLocally,
    private val getCacheFolder: GetCacheFolder,
    private val getDownloadStagingTempFolder: GetDownloadStagingTempFolder,
    private val setDownloadState: SetDownloadState,
    private val repository: PendingUploadRepository,
    private val uploadedFileCacheLock: UploadedFileCacheLock,
    private val configurationProvider: ConfigurationProvider,
) : UploadSourceHandler {

    override suspend fun onUploadFinished(
        userId: UserId,
        uriString: String,
        result: UploadSourceResult,
    ) {
        if (result !is UploadSourceResult.Succeeded) return
        val pendingFile = getPendingFileFromUri(userId, uriString) ?: return
        onSucceeded(pendingFile, result.uploadFileLink, result.contentDigest)
    }

    private suspend fun onSucceeded(
        pendingFile: PendingFile,
        uploadFileLink: UploadFileLink,
        contentDigest: String?,
    ) = with(pendingFile) {
        withContext(NonCancellable + Dispatchers.IO) {
            val pendingUpload = repository.getPendingUpload(userId, id)
            val revisionUid = uploadFileLink.revisionUid
            if (file.exists() && revisionUid != null) {
                keepInCache(pendingUpload?.origin, revisionUid, uploadFileLink, contentDigest)
            }
            if (!folder.deleteRecursively()) throw IOException("Cannot delete the uploaded pending file")
            uploadFileLink.linkId?.let { fileId -> recordSavedFile(pendingUpload, fileId) }
            repository.delete(userId, listOf(id))
        }
    }

    private suspend fun PendingFile.recordSavedFile(pendingUpload: PendingUpload?, fileId: FileId) {
        if (pendingUpload?.origin == PendingUpload.Origin.OTHER_APP) {
            repository.insertSavedFile(userId, id, fileId)
        }
    }

    private suspend fun PendingFile.keepInCache(
        origin: PendingUpload.Origin?,
        revisionUid: RevisionUid,
        uploadFileLink: UploadFileLink,
        contentDigest: String?,
    ) {
        val isKept = if (origin?.isWrittenByThisApp == true) {
            moveIntoCache(revisionUid)
        } else {
            copyIntoCache(revisionUid, contentDigest)
        }
        if (!isKept) return
        coRunCatchingException {
            setDownloadState(RevisionContext(userId, revisionUid, uploadFileLink.volumeType), DownloadState.Ready)
        }.onFailure { error ->
            CoreLogger.w(LogTag.UPLOAD, error, "Cannot set uploaded pending file ${id.logId()} as downloaded")
        }
    }

    private suspend fun PendingFile.moveIntoCache(revisionUid: RevisionUid): Boolean =
        shouldKeepUploadedFileLocally() && keeping {
            Files.move(file.toPath(), cacheFile(revisionUid).toPath(), StandardCopyOption.ATOMIC_MOVE)
            true
        }

    private suspend fun PendingFile.copyIntoCache(revisionUid: RevisionUid, contentDigest: String?): Boolean {
        if (contentDigest == null) {
            CoreLogger.i(
                LogTag.UPLOAD,
                "Uploaded pending file ${id.logId()} has no upload digest, not kept in the cache",
            )
            return false
        }
        return uploadedFileCacheLock.withLock {
            shouldKeepUploadedFileLocally(additionalSpace = file.length().bytes) && keeping {
                val target = cacheFile(revisionUid)
                val copy = File(getDownloadStagingTempFolder(userId, revisionUid), target.name + COPY_SUFFIX)
                copyTo(target, copy, contentDigest).also { isCopied ->
                    if (!isCopied) {
                        CoreLogger.w(
                            LogTag.UPLOAD,
                            "Uploaded pending file ${id.logId()} changed after its upload, not kept in the cache",
                        )
                    }
                }
            }
        }
    }

    private inline fun PendingFile.keeping(block: () -> Boolean): Boolean =
        coRunCatchingException(block).getOrElse { error ->
            CoreLogger.w(
                LogTag.UPLOAD,
                "Cannot keep uploaded pending file ${id.logId()} in the cache: ${error.javaClass.simpleName}",
            )
            false
        }

    private suspend fun PendingFile.cacheFile(revisionUid: RevisionUid): File =
        File(getCacheFolder(userId, revisionUid), revisionUid.decryptedFileName)

    private fun PendingFile.copyTo(
        target: File,
        copy: File,
        contentDigest: String,
    ): Boolean {
        try {
            val messageDigest = MessageDigest.getInstance(configurationProvider.contentDigestAlgorithm)
            file.inputStream().use { input ->
                FileOutputStream(copy).use { output ->
                    input.copyTo(DigestOutputStream(output, messageDigest))
                    output.channel.force(true)
                }
            }
            if (messageDigest.digest().toHex() != contentDigest) {
                copy.delete()
                return false
            }
            Files.move(copy.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            return true
        } catch (e: IOException) {
            copy.delete()
            throw e
        }
    }

    private companion object {
        const val COPY_SUFFIX = ".copy"
    }
}
