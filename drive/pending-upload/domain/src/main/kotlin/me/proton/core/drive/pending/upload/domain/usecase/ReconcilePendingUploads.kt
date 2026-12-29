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

package me.proton.core.drive.pending.upload.domain.usecase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.base.domain.extension.bytes
import me.proton.core.drive.base.domain.log.LogTag.PENDING_UPLOAD
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.GetPendingUploadFolder
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.domain.usecase.GetMimeType
import me.proton.core.drive.linkupload.domain.usecase.GetUploadFileLinks
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.extension.syncFolder
import me.proton.core.drive.pending.upload.domain.filesystem.PendingFileSystem
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.pending.upload.domain.util.PendingFileName
import me.proton.core.util.kotlin.CoreLogger
import java.io.IOException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

class ReconcilePendingUploads @Inject constructor(
    private val repository: PendingUploadRepository,
    private val getPendingUploadFolder: GetPendingUploadFolder,
    private val getMimeType: GetMimeType,
    private val configurationProvider: ConfigurationProvider,
    private val getPendingFileUri: GetPendingFileUri,
    private val getUploadFileLinks: GetUploadFileLinks,
    private val pendingFileSystem: PendingFileSystem,
) {

    suspend operator fun invoke(userId: UserId, coroutineContext: CoroutineContext = Dispatchers.IO): Result<Unit> =
        coRunCatchingException(coroutineContext) {
            val now = TimestampMs()
            val pendingUploads = repository.getAllPendingUploads(userId)
                .associateBy { pendingUpload -> pendingUpload.id }
            val (folders, unexpected) = getPendingUploadFolder(userId).toPath().listDirectoryEntries()
                .partition { entry -> entry.name.isPendingUploadId && entry.isDirectory(NOFOLLOW_LINKS) }
            if (unexpected.isNotEmpty()) {
                CoreLogger.w(PENDING_UPLOAD, "Pending upload clean-up: ignored ${unexpected.size} unexpected entries")
            }
            val foldersById = folders.associateBy { folder -> folder.name }
            (foldersById.keys + pendingUploads.keys).forEach { id ->
                val pendingUpload = pendingUploads[id]
                coRunCatchingException {
                    val folder = foldersById[id]
                    if (folder == null) {
                        reconcileRowWithoutFile(pendingUpload, now)
                    } else {
                        reconcileFolder(userId, id, folder, pendingUpload, now)
                    }
                }.onFailure { error ->
                    if (error is NoSuchFileException) {
                        CoreLogger.i(
                            PENDING_UPLOAD,
                            "Pending upload clean-up: ${id.logId()} changed meanwhile, skipped",
                        )
                    } else {
                        report(Reason.FAILED, pendingUpload?.origin, error)
                    }
                }
            }
        }

    private suspend fun reconcileFolder(
        userId: UserId,
        id: String,
        folder: Path,
        pendingUpload: PendingUpload?,
        now: TimestampMs,
    ) {
        val unfinished = folder.resolve(PendingFileName.INCOMING).takeIf { file -> file.exists(NOFOLLOW_LINKS) }
        val expired = unfinished?.isExpired(now) == true
        val others = folder.listDirectoryEntries().filterNot { entry -> entry.name == PendingFileName.INCOMING }
        val committed = committedFile(pendingUpload, others)
        when {
            unfinished != null && !expired && committed == null -> Unit
            unfinished != null && expired && committed == null && others.isEmpty() -> {
                unfinished.deleteWithoutFollowingLinks()
                report(Reason.UNFINISHED_FILE_EXPIRED, pendingUpload?.origin)
                if (folder.deleteIfEmpty()) {
                    pendingUpload?.let { repository.delete(userId, listOf(id)) }
                } else {
                    CoreLogger.i(PENDING_UPLOAD, "Pending upload clean-up: ${id.logId()} changed meanwhile, kept")
                }
            }
            else -> {
                if (unfinished != null && expired) {
                    unfinished.deleteWithoutFollowingLinks()
                    report(Reason.UNFINISHED_FILE_EXPIRED, pendingUpload?.origin)
                }
                if (committed != null) {
                    reconcileCommittedFile(userId, id, committed, pendingUpload)
                } else {
                    reconcileFolderWithoutFile(id, folder, others, pendingUpload, now)
                }
            }
        }
    }

    private fun committedFile(pendingUpload: PendingUpload?, others: List<Path>): Path? {
        val file = if (pendingUpload == null) {
            others.singleOrNull()
        } else {
            val fileName = PendingFileName.encode(pendingUpload.name)
            others.firstOrNull { entry -> entry.name == fileName }
        }
        return file?.takeIf { entry -> entry.isRegularFile(NOFOLLOW_LINKS) }
    }

    private suspend fun reconcileCommittedFile(
        userId: UserId,
        id: String,
        file: Path,
        pendingUpload: PendingUpload?,
    ) {
        if (pendingUpload == null) {
            recreate(userId, id, file)
        } else if (!pendingUpload.isComplete) {
            file.parent.toFile().syncFolder(pendingFileSystem)
            repository.complete(userId, id, file.fileSize().bytes)
            CoreLogger.i(PENDING_UPLOAD, "Pending upload clean-up: completed ${id.logId()}")
        }
    }

    private suspend fun recreate(
        userId: UserId,
        id: String,
        file: Path,
    ) {
        val decodedName = PendingFileName.decode(file.name).getOrNull()
        val name = decodedName ?: file.name
        val committed = if (decodedName == null) {
            report(Reason.NAME_NOT_DECODED, null)
            file.resolveSibling(PendingFileName.encode(name)).also { target -> pendingFileSystem.move(file, target) }
        } else {
            file
        }
        committed.parent.toFile().syncFolder(pendingFileSystem)
        val inserted = repository.insertOrIgnore(
            PendingUpload(
                userId = userId,
                id = id,
                name = name,
                mimeType = getMimeType(name),
                size = committed.fileSize().bytes,
                origin = PendingUpload.Origin.UNKNOWN,
                destination = null,
                createdAt = TimestampMs(),
                isComplete = true,
                lastOutcome = null,
                lastReason = null,
            )
        )
        if (inserted) {
            CoreLogger.i(PENDING_UPLOAD, "Pending upload clean-up: recreated ${id.logId()}")
        }
    }

    private suspend fun reconcileFolderWithoutFile(
        id: String,
        folder: Path,
        others: List<Path>,
        pendingUpload: PendingUpload?,
        now: TimestampMs,
    ) {
        val remaining = reconcileRowWithoutFile(pendingUpload, now)
        if (remaining == null && others.isEmpty() && folder.isExpired(now)) {
            folder.deleteWithoutFollowingLinks()
            CoreLogger.i(PENDING_UPLOAD, "Pending upload clean-up: deleted old empty folder ${id.logId()}")
        }
    }

    private suspend fun reconcileRowWithoutFile(pendingUpload: PendingUpload?, now: TimestampMs): PendingUpload? =
        when {
            pendingUpload == null -> null
            pendingUpload.isComplete && pendingUpload.hasUpload() -> {
                CoreLogger.i(PENDING_UPLOAD, "Pending upload clean-up: ${pendingUpload.id.logId()} is uploading, kept")
                pendingUpload
            }
            pendingUpload.isComplete -> {
                if (repository.getPendingUpload(pendingUpload.userId, pendingUpload.id) != null) {
                    repository.delete(pendingUpload.userId, listOf(pendingUpload.id))
                    report(Reason.FILE_MISSING, pendingUpload.origin)
                }
                null
            }
            pendingUpload.createdAt.isExpired(now) -> {
                repository.delete(pendingUpload.userId, listOf(pendingUpload.id))
                CoreLogger.i(
                    PENDING_UPLOAD,
                    "Pending upload clean-up: deleted old incomplete ${pendingUpload.id.logId()}",
                )
                null
            }
            else -> pendingUpload
        }

    private suspend fun PendingUpload.hasUpload(): Boolean {
        val uriString = getPendingFileUri(this)
        return getUploadFileLinks(userId).first().any { uploadFileLink -> uploadFileLink.uriString == uriString }
    }

    private fun Path.isExpired(now: TimestampMs): Boolean =
        TimestampMs(getLastModifiedTime(NOFOLLOW_LINKS).toMillis()).isExpired(now)

    private fun TimestampMs.isExpired(now: TimestampMs): Boolean =
        now.value - value >= configurationProvider.pendingUploadIncomingMaxAge.inWholeMilliseconds

    @Suppress("SwallowedException")
    private fun Path.deleteIfEmpty(): Boolean = try {
        pendingFileSystem.delete(this)
        true
    } catch (e: DirectoryNotEmptyException) {
        false
    }

    private fun Path.deleteWithoutFollowingLinks() {
        Files.walkFileTree(this, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                pendingFileSystem.delete(file)
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) throw exc
                pendingFileSystem.delete(dir)
                return FileVisitResult.CONTINUE
            }
        })
    }

    private fun report(
        reason: Reason,
        origin: PendingUpload.Origin?,
        error: Throwable? = null,
    ) {
        val errorClass = error?.let { ", error: ${error.javaClass.simpleName}" }.orEmpty()
        CoreLogger.e(PENDING_UPLOAD, "Pending upload clean-up: $reason, origin: ${origin ?: "none"}$errorClass")
    }

    private enum class Reason {
        UNFINISHED_FILE_EXPIRED,
        FILE_MISSING,
        NAME_NOT_DECODED,
        FAILED,
    }
}
