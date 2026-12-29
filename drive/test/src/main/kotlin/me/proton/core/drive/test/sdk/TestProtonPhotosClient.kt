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

package me.proton.core.drive.test.sdk

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import me.proton.drive.sdk.Downloader
import me.proton.drive.sdk.ProtonDriveSdkException
import me.proton.drive.sdk.ProtonPhotosClient
import me.proton.drive.sdk.Uploader
import me.proton.drive.sdk.entity.AlbumItem
import me.proton.drive.sdk.entity.AlbumNode
import me.proton.drive.sdk.entity.DriveEvent
import me.proton.drive.sdk.entity.DriveEventId
import me.proton.drive.sdk.entity.NodeResultPair
import me.proton.drive.sdk.entity.NodeUid
import me.proton.drive.sdk.entity.PhotoDuplicateMatch
import me.proton.drive.sdk.entity.PhotoDuplicateMatchType
import me.proton.drive.sdk.entity.PhotoDuplicateQuery
import me.proton.drive.sdk.entity.PhotoDuplicateResult
import me.proton.drive.sdk.entity.PhotoNode
import me.proton.drive.sdk.entity.PhotoTagsUpdate
import me.proton.drive.sdk.entity.PhotosDownloaderRequest
import me.proton.drive.sdk.entity.PhotosTimelineItem
import me.proton.drive.sdk.entity.PhotosUploaderRequest
import me.proton.drive.sdk.entity.ScopeId
import java.util.Collections

/** State-based [ProtonPhotosClient]; see [TestProtonSdkClient] for the shared state. */
open class TestProtonPhotosClient : TestProtonSdkClient(), ProtonPhotosClient {

    val photoUpdates: MutableList<PhotoTagsUpdate> = mutableListOf()

    /** Handed out by [downloader] in order; a new [TestDownloader] when empty. Thread-safe, like the requests. */
    val nextDownloaders: MutableList<TestDownloader> = Collections.synchronizedList(mutableListOf())
    val downloaderRequests: MutableList<PhotosDownloaderRequest> = Collections.synchronizedList(mutableListOf())
    val createdDownloaders: MutableList<TestDownloader> = Collections.synchronizedList(mutableListOf())

    /** Handed out by [uploader] in order; a new [TestUploader] when empty. Thread-safe, like the requests. */
    val nextUploaders: MutableList<TestUploader> = Collections.synchronizedList(mutableListOf())
    val uploaderRequests: MutableList<PhotosUploaderRequest> = Collections.synchronizedList(mutableListOf())
    val createdUploaders: MutableList<TestUploader> = Collections.synchronizedList(mutableListOf())

    override fun updatePhotos(updates: List<PhotoTagsUpdate>): Flow<NodeResultPair> = flow {
        photoUpdates += updates
        updates.forEach { update ->
            val photo = findNode(update.nodeUid) as? PhotoNode
            if (photo == null) {
                emit(NodeResultPair.Failure(update.nodeUid, nodeNotFound(update.nodeUid)))
            } else {
                nodes[nodeKey(update.nodeUid)] = photo.copy(
                    tags = (photo.tags + update.tagsToAdd).distinct() - update.tagsToRemove.toSet()
                )
                emit(NodeResultPair.Success(update.nodeUid))
            }
        }
    }

    override suspend fun downloader(request: PhotosDownloaderRequest): Downloader {
        // One lock so the request, hand-out and record stay in the same order across threads
        return synchronized(nextDownloaders) {
            downloaderRequests += request
            (nextDownloaders.removeFirstOrNull() ?: TestDownloader()).also { createdDownloaders += it }
        }
    }

    override suspend fun uploader(request: PhotosUploaderRequest): Uploader {
        // One lock so the request, hand-out and record stay in the same order across threads
        return synchronized(nextUploaders) {
            uploaderRequests += request
            (nextUploaders.removeFirstOrNull() ?: TestUploader()).also { createdUploaders += it }
        }
    }

    override fun enumerateTimeline(): Flow<PhotosTimelineItem> = notFaked(OWNER, "enumerateTimeline")

    override fun enumerateEvents(scopeId: ScopeId, cursorEventId: DriveEventId?): Flow<DriveEvent> =
        notFaked(OWNER, "enumerateEvents")

    override fun enumerateAlbumNodeUids(): Flow<NodeUid> = notFaked(OWNER, "enumerateAlbumNodeUids")

    override fun enumerateAlbum(albumUid: NodeUid): Flow<AlbumItem> = notFaked(OWNER, "enumerateAlbum")

    override fun enumerateSharedWithMeNodeUids(): Flow<NodeUid> = notFaked(OWNER, "enumerateSharedWithMeNodeUids")

    /** Existing duplicates by photo name, already filtered by match type; a name without entry is not a duplicate. */
    val photoDuplicates: MutableMap<String, List<PhotoDuplicateMatch>> = mutableMapOf()
    val photoDuplicateRequests: MutableList<Pair<List<PhotoDuplicateQuery>, Set<PhotoDuplicateMatchType>>> =
        mutableListOf()
    val generatedSha1s: MutableList<Pair<String, ByteArray>> = mutableListOf()

    override fun findPhotoDuplicates(
        queries: List<PhotoDuplicateQuery>,
        matchTypes: Set<PhotoDuplicateMatchType>,
        generateSha1: suspend (queryId: String) -> ByteArray,
    ): Flow<PhotoDuplicateResult> = flow {
        photoDuplicateRequests += queries to matchTypes
        queries.forEach { query ->
            val matches = photoDuplicates[query.name].orEmpty()
            emit(
                try {
                    // Like the SDK: content is compared unless every match is an unfinished upload
                    if (matches.any { match -> match !is PhotoDuplicateMatch.Timeline || !match.isUnfinishedUpload }) {
                        generatedSha1s += query.queryId to generateSha1(query.queryId)
                    }
                    if (matches.isEmpty()) {
                        PhotoDuplicateResult.NotDuplicate(query.queryId)
                    } else {
                        PhotoDuplicateResult.Duplicate(query.queryId, matches)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PhotoDuplicateResult.Failure(query.queryId, ProtonDriveSdkException("SHA1 failed", e))
                }
            )
        }
    }

    override fun savePhotosToTimeline(photoUids: List<NodeUid>): Flow<NodeResultPair> =
        notFaked(OWNER, "savePhotosToTimeline")

    override fun addPhotosToAlbum(albumUid: NodeUid, photoUids: List<NodeUid>): Flow<NodeResultPair> =
        notFaked(OWNER, "addPhotosToAlbum")

    override suspend fun deleteAlbum(
        albumUid: NodeUid,
        force: Boolean,
        saveToTimeline: Boolean
    ): Unit = notFaked(OWNER, "deleteAlbum")

    override suspend fun createAlbum(name: String): AlbumNode = notFaked(OWNER, "createAlbum")

    override fun removePhotosFromAlbum(albumUid: NodeUid, photoUids: List<NodeUid>): Flow<NodeResultPair> =
        notFaked(OWNER, "removePhotosFromAlbum")

    override suspend fun updateAlbum(
        albumUid: NodeUid,
        name: String?,
        coverPhotoUid: NodeUid?
    ): AlbumNode = notFaked(OWNER, "updateAlbum")

    private companion object {
        const val OWNER = "TestProtonPhotosClient"
    }
}
