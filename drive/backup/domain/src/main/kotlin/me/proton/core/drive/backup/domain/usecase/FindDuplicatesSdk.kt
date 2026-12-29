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

package me.proton.core.drive.backup.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import me.proton.core.drive.backup.domain.entity.BackupDuplicate
import me.proton.core.drive.backup.domain.entity.BackupFile
import me.proton.core.drive.backup.domain.entity.BackupFileState
import me.proton.core.drive.backup.domain.entity.BackupFolder
import me.proton.core.drive.backup.domain.repository.BackupDuplicateRepository
import me.proton.core.drive.backup.domain.repository.BackupFileRepository
import me.proton.core.drive.base.domain.entity.ClientUid
import me.proton.core.drive.base.domain.extension.getMessageDigest
import me.proton.core.drive.base.domain.log.LogTag.BACKUP
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.provider.ProtonPhotosClientProvider
import me.proton.core.drive.base.domain.usecase.GetOrCreateClientUid
import me.proton.core.drive.base.domain.usecase.ReportError
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.Link
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.share.domain.repository.ShareRepository
import me.proton.core.drive.upload.domain.resolver.UriResolver
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.core.util.kotlin.CoreLogger
import me.proton.drive.sdk.entity.LegacyNodeUid
import me.proton.drive.sdk.entity.PhotoDuplicateMatch
import me.proton.drive.sdk.entity.PhotoDuplicateMatchType
import me.proton.drive.sdk.entity.PhotoDuplicateQuery
import me.proton.drive.sdk.entity.PhotoDuplicateResult
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

class FindDuplicatesSdk @Inject constructor(
    private val protonPhotosClientProvider: ProtonPhotosClientProvider,
    private val shareRepository: ShareRepository,
    private val backupFileRepository: BackupFileRepository,
    private val backupDuplicateRepository: BackupDuplicateRepository,
    private val getOrCreateClientUid: GetOrCreateClientUid,
    private val uriResolver: UriResolver,
    private val deleteFile: DeleteFile,
    private val reportError: ReportError,
    private val configurationProvider: ConfigurationProvider,
) {
    suspend operator fun invoke(backupFolder: BackupFolder): Result<Unit> = coRunCatchingException {
        val folderId = backupFolder.folderId
        var volumeId: VolumeId? = null
        val count = with(configurationProvider) { minOf(apiPageSize, dbPageSize) }
        do {
            val files = backupFileRepository.getAllInFolderWithState(
                folderId = folderId,
                bucketId = backupFolder.bucketId,
                state = BackupFileState.IDLE,
                count = count,
            )
            if (files.isNotEmpty()) {
                // Fetched, not cached: the SDK creates a new photo volume when the backup's one is gone
                val shareVolumeId = volumeId ?: shareRepository.fetchShare(folderId.shareId).volumeId
                volumeId = shareVolumeId
                findDuplicates(backupFolder, shareVolumeId, getOrCreateClientUid().getOrThrow(), files)
            }
        } while (files.isNotEmpty())
    }

    private suspend fun findDuplicates(
        backupFolder: BackupFolder,
        volumeId: VolumeId,
        clientUid: ClientUid,
        files: List<BackupFile>,
    ) {
        val folderId = backupFolder.folderId
        // Indexes as query ids: uris must not reach the SDK
        val filesByQueryId = files.mapIndexed { index, file -> index.toString() to file }.toMap()
        val readErrors = ConcurrentHashMap<String, Exception>()
        CoreLogger.d(BACKUP, "Finding duplicates for ${files.size} photos with the SDK")
        val answeredQueryIds = mutableSetOf<String>()
        var draftCount = 0
        // Written as results arrive, so the photos hashed before the worker stops are not looked up again
        protonPhotosClientProvider.getOrCreate(folderId.userId).getOrThrow()
            .findPhotoDuplicates(
                queries = filesByQueryId.map { (queryId, file) -> PhotoDuplicateQuery(queryId, file.name) },
                matchTypes = setOf(PhotoDuplicateMatchType.Timeline, PhotoDuplicateMatchType.Removed),
                generateSha1 = { queryId -> sha1(queryId, filesByQueryId.getValue(queryId), readErrors) },
            ).collect { result ->
                answeredQueryIds += result.queryId
                val file = filesByQueryId.getValue(result.queryId)
                when (result) {
                    is PhotoDuplicateResult.NotDuplicate -> file.markAs(BackupFileState.READY)
                    is PhotoDuplicateResult.Duplicate -> {
                        val drafts = result.matches.ownDrafts(volumeId, clientUid).map { match ->
                            file.toDraftDuplicate(match)
                        }
                        val state = if (result.matches.any { match -> match.isDuplicate() }) {
                            BackupFileState.DUPLICATED
                        } else {
                            BackupFileState.READY
                        }
                        // Together, so a worker stop in between cannot leave drafts that are recorded again; a process kill still can
                        withContext(NonCancellable) {
                            backupDuplicateRepository.insertDuplicates(drafts)
                            file.markAs(state)
                        }
                        draftCount += drafts.size
                    }
                    is PhotoDuplicateResult.Failure ->
                        file.onFailure(readErrors[result.queryId] ?: result.error)?.let { state -> file.markAs(state) }
                }
            }
        // Left IDLE, it would be looked up again forever
        val unanswered = (filesByQueryId - answeredQueryIds).values.map { file -> file.uriString }
        if (unanswered.isNotEmpty()) {
            backupFileRepository.markAs(
                folderId = folderId,
                uriStrings = unanswered,
                backupFileState = BackupFileState.READY,
            )
        }
        CoreLogger.d(BACKUP, "$draftCount drafts found")
    }

    private suspend fun BackupFile.markAs(state: BackupFileState) =
        backupFileRepository.markAs(folderId = folderId, uriString = uriString, backupFileState = state)

    private suspend fun sha1(
        queryId: String,
        file: BackupFile,
        readErrors: MutableMap<String, Exception>,
    ): ByteArray = try {
        requireNotNull(
            uriResolver.useInputStream(file.uriString) { inputStream ->
                inputStream.getMessageDigest(configurationProvider.contentDigestAlgorithm)
            }
        ) { "Cannot compute the content digest of a photo" }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Kept here, the SDK gets an error without the uri its message may hold
        readErrors[queryId] = e
        throw IllegalStateException("Cannot read the photo content")
    }

    private suspend fun BackupFile.onFailure(error: Throwable): BackupFileState? =
        if (error is FileNotFoundException) {
            CoreLogger.d(BACKUP, "Deleting file not found")
            deleteFile(folderId, uriString).fold(
                onSuccess = { null },
                onFailure = { deleteError ->
                    reportError(tag = BACKUP, error = deleteError, message = "Cannot delete file not found")
                    BackupFileState.READY
                },
            )
        } else {
            reportError(tag = BACKUP, error = error, message = "Cannot find duplicates of a photo")
            BackupFileState.READY
        }

    private fun List<PhotoDuplicateMatch>.ownDrafts(volumeId: VolumeId, clientUid: ClientUid) =
        filterIsInstance<PhotoDuplicateMatch.Timeline>().filter { match ->
            match.isUnfinishedUpload &&
                LegacyNodeUid(match.nodeUid.value).volumeId == volumeId.id &&
                (match.clientUid.isNullOrEmpty() || match.clientUid == clientUid)
        }

    private fun PhotoDuplicateMatch.isDuplicate(): Boolean = when (this) {
        is PhotoDuplicateMatch.Timeline -> !isUnfinishedUpload
        is PhotoDuplicateMatch.Removed -> nodeUid != null || !configurationProvider.allowBackupDeletedFilesEnabled
    }

    private fun BackupFile.toDraftDuplicate(match: PhotoDuplicateMatch.Timeline) = BackupDuplicate(
        parentId = folderId,
        hash = requireNotNull(hash) { "hash should not be null" },
        contentHash = null,
        linkId = FileId(folderId.shareId, LegacyNodeUid(match.nodeUid.value).linkId),
        linkState = Link.State.DRAFT,
        revisionId = null,
        clientUid = match.clientUid,
    )
}
