/*
 * Copyright (c) 2021-2024 Proton AG.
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
package me.proton.core.drive.linkupload.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.db.DatabaseLimits.MAX_VARIABLE_NUMBER
import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.base.domain.entity.CameraExifTags
import me.proton.core.drive.base.domain.entity.Location
import me.proton.core.drive.base.domain.entity.MediaResolution
import me.proton.core.drive.base.domain.entity.TimestampS
import me.proton.core.drive.base.domain.extension.bytes
import me.proton.core.drive.base.domain.extension.iterator
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.ParentId
import me.proton.core.drive.link.domain.entity.PhotoTag
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.linkupload.data.db.LinkUploadDatabase
import me.proton.core.drive.linkupload.data.db.entity.UploadTagEntity
import me.proton.core.drive.linkupload.data.extension.toLinkUploadEntity
import me.proton.core.drive.linkupload.data.extension.toPhotoTag
import me.proton.core.drive.linkupload.data.extension.toUploadBulk
import me.proton.core.drive.linkupload.data.extension.toUploadBulkEntity
import me.proton.core.drive.linkupload.data.extension.toUploadBulkUriStringEntity
import me.proton.core.drive.linkupload.data.extension.toUploadCount
import me.proton.core.drive.linkupload.data.extension.toUploadFileLink
import me.proton.core.drive.linkupload.domain.entity.UploadBulk
import me.proton.core.drive.linkupload.domain.entity.UploadCount
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.entity.UploadState
import me.proton.core.drive.linkupload.domain.repository.LinkUploadRepository
import me.proton.core.drive.volume.data.extension.toLong
import me.proton.core.drive.volume.domain.entity.Volume
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.core.drive.volume.domain.extension.volumeId
import me.proton.drive.sdk.entity.NodeUid
import javax.inject.Inject
import kotlin.time.Duration

class LinkUploadRepositoryImpl @Inject constructor(
    private val db: LinkUploadDatabase,
) : LinkUploadRepository {

    override suspend fun insertUploadFileLink(uploadFileLink: UploadFileLink): UploadFileLink =
        uploadFileLink.copy(
            id = db.linkUploadDao.insert(uploadFileLink.toLinkUploadEntity())
        )

    override suspend fun insertUploadFileLinks(uploadFileLinks: List<UploadFileLink>): List<UploadFileLink> =
        Pair(
            uploadFileLinks,
            db.linkUploadDao.insertAll(uploadFileLinks.map { uploadFileLink -> uploadFileLink.toLinkUploadEntity() })
        ).iterator().asSequence().map { (uploadFileLink, id) ->
            uploadFileLink.copy(id = id)
        }.toList()

    override suspend fun getUploadFileLink(userId: UserId, nodeUid: NodeUid): UploadFileLink? =
        db.linkUploadDao.get(userId, nodeUid.volumeId.id, nodeUid.linkId)?.toUploadFileLink()

    override suspend fun updateUploadFileLinkLinkId(
        uploadFileLinkId: Long,
        linkId: String,
        revisionId: String,
    ) = db.linkUploadDao.updateLinkId(uploadFileLinkId, linkId, revisionId)

    override suspend fun getUploadFileLink(uploadFileLinkId: Long): UploadFileLink? =
        db.linkUploadDao.get(uploadFileLinkId)?.toUploadFileLink()

    override fun getUploadFileLinkFlow(uploadFileLinkId: Long): Flow<UploadFileLink?> =
        db.linkUploadDao.getDistinctFlow(uploadFileLinkId).map { linkUploadEntity -> linkUploadEntity?.toUploadFileLink() }

    override fun getUploadFileLinks(userId: UserId): Flow<List<UploadFileLink>> =
        db.linkUploadDao.getAllFlow(userId)
            .map { linkUploadEntities ->
                linkUploadEntities.map { linkUploadEntity ->
                    linkUploadEntity.toUploadFileLink()
                }
            }

    // A bulk holds uris whose LinkUploadEntity does not exist yet.
    override suspend fun hasPendingUploadWithPermissionUri(permissionUri: String): Boolean =
        db.linkUploadDao.hasPermissionUri(permissionUri) ||
                db.uploadBulkDao.hasPermissionUri(permissionUri)

    override fun getUploadFileLinks(userId: UserId, parentId: FolderId): Flow<List<UploadFileLink>> =
        db.linkUploadDao.getAllFlow(userId, parentId.id)
            .map { linkUploadEntities ->
                linkUploadEntities.map { linkUploadEntity ->
                    linkUploadEntity.toUploadFileLink()
                }
            }

    override suspend fun getUploadFileLinks(
        userId: UserId,
        fromIndex: Int,
        count: Int,
    ): List<UploadFileLink> =
        db.linkUploadDao.getAll(userId, count, fromIndex)
            .map { linkUploadEntity ->
                linkUploadEntity.toUploadFileLink()
            }

    override suspend fun getUploadFileLinks(
        userId: UserId,
        volumeId: VolumeId,
        count: Int,
        fromIndex: Int,
    ): List<UploadFileLink> =
        db.linkUploadDao.getAllByVolumeId(userId, volumeId.id, count, fromIndex)
            .map { linkUploadEntity ->
                linkUploadEntity.toUploadFileLink()
            }

    override suspend fun getUploadFileLinks(
        userId: UserId,
        parentId: FolderId,
        count: Int,
        fromIndex: Int
    ): List<UploadFileLink> =
        db.linkUploadDao.getAllByParentId(userId, parentId.id, count, fromIndex)
            .map { linkUploadEntity ->
                linkUploadEntity.toUploadFileLink()
            }

    override suspend fun getUploadFileLinks(
        parentId: FolderId,
        uriStrings: List<String>,
        count: Int,
        fromIndex: Int,
    ): List<UploadFileLink> = db.linkUploadDao.getAllWithUris(
        parentId.userId,
        parentId.shareId.id,
        parentId.id,
        uriStrings,
        count,
        fromIndex
    ).map { linkUploadEntity ->
        linkUploadEntity.toUploadFileLink()
    }

    override suspend fun getUploadFileLinksWithUriByPriority(
        userId: UserId,
        states: Set<UploadState>,
        count: Int,
    ): Flow<List<UploadFileLink>> =
        db.linkUploadDao.getAllWithUriByPriority(userId, states, count)
            .map { linkUploadEntities ->
                linkUploadEntities
                    .map { linkUploadEntity ->
                        linkUploadEntity.toUploadFileLink()
                    }
            }

    override suspend fun getUploadFileLinksWithUriByPriority(
        userId: UserId,
        volumeType: Volume.Type,
        states: Set<UploadState>,
        count: Int,
    ): Flow<List<UploadFileLink>> = db.linkUploadDao.getAllWithUriByPriorityWithVolumeType(
        userId = userId,
        states = states,
        type = volumeType.toLong(),
        count = count,
    ).map { linkUploadEntities -> linkUploadEntities.map { it.toUploadFileLink() } }

    override fun getUploadFileLinksCount(userId: UserId): Flow<UploadCount> =
        db.linkUploadDao.getUploadCount(userId, UploadFileLink.USER_PRIORITY).map { linkUploadCountEntity ->
            linkUploadCountEntity.toUploadCount()
        }

    override fun getUploadFileLinksCount(
        userId: UserId,
        volumeType: Volume.Type,
    ): Flow<UploadCount> = db.linkUploadDao.getUploadCountWithVolumeType(
        userId = userId,
        type = volumeType.toLong(),
        userPriority = UploadFileLink.USER_PRIORITY
    ).map { it.toUploadCount() }

    override fun getUploadFileLinksCount(
        parentId: ParentId,
    ): Flow<UploadCount> = db.linkUploadDao.getUploadCountWithParentId(
        userId = parentId.userId,
        shareId = parentId.shareId.id,
        parentId = parentId.id,
        userPriority = UploadFileLink.USER_PRIORITY
    ).map { it.toUploadCount() }

    override suspend fun getUploadFileLinksSize(
        userId: UserId, uploadStates: Set<UploadState>
    ): Bytes = db.linkUploadDao.getUploadSumSize(userId, uploadStates)?.bytes ?: 0.bytes

    override suspend fun getUploadFileLinkPhotoTags(uploadFileLinkId: Long): Set<PhotoTag> =
        db.uploadTagDao.get(uploadFileLinkId).mapNotNull { entity ->
            entity.toPhotoTag()
        }.toSet()

    override suspend fun updateUploadFileLink(uploadFileLink: UploadFileLink) =
        db.linkUploadDao.insertOrUpdate(uploadFileLink.toLinkUploadEntity())

    override suspend fun updateUploadFileLinkUploadState(uploadFileLinkId: Long, uploadState: UploadState) =
        db.linkUploadDao.updateUploadState(uploadFileLinkId, uploadState)

    override suspend fun updateUploadFileLinkCreationTime(uploadFileLinkId: Long, creationTime: TimestampS?) =
        db.linkUploadDao.updateUploadCreationTime(uploadFileLinkId, creationTime?.value)

    override suspend fun updateUploadFileLinkUploadState(uploadFileLinkIds: Set<Long>, uploadState: UploadState) =
        db.inTransaction {
            uploadFileLinkIds.forEach { uploadFileLinkId ->
                updateUploadFileLinkUploadState(uploadFileLinkId, uploadState)
            }
        }

    override suspend fun updateUploadFileLinkName(uploadFileLinkId: Long, name: String) =
        db.linkUploadDao.updateName(uploadFileLinkId, name)

    override suspend fun updateUploadFileLinkSize(uploadFileLinkId: Long, size: Bytes) =
        db.linkUploadDao.updateSize(uploadFileLinkId, size.value)

    override suspend fun updateUploadFileLinkMediaResolution(uploadFileLinkId: Long, mediaResolution: MediaResolution) =
        db.linkUploadDao.updateMediaResolution(
            id = uploadFileLinkId,
            mediaResolutionWidth = mediaResolution.width,
            mediaResolutionHeight = mediaResolution.height,
        )
    override suspend fun updateUploadFileLinkDuration(uploadFileLinkId: Long, duration: Duration) =
        db.linkUploadDao.updateDuration(
            id = uploadFileLinkId,
            duration = duration.inWholeSeconds,
        )

    override suspend fun updateUploadFileLinkDateTime(uploadFileLinkId: Long, dateTime: TimestampS) =
        db.linkUploadDao.updateCreationTime(
            id = uploadFileLinkId,
            creationTime = dateTime.value,
        )

    override suspend fun updateUploadFileLinkLocation(uploadFileLinkId: Long, location: Location) =
        db.linkUploadDao.updateLocation(
            id = uploadFileLinkId,
            latitude = location.latitude,
            longitude = location.longitude,
        )

    override suspend fun updateUploadFileLinkCameraExifTags(uploadFileLinkId: Long, cameraExifTags: CameraExifTags) =
        db.linkUploadDao.updateCameraAttributes(
            id = uploadFileLinkId,
            model = cameraExifTags.model,
            orientation = cameraExifTags.orientation,
            subjectArea = cameraExifTags.subjectArea,
        )

    override suspend fun updateUploadFileLinkPhotoTags(
        uploadFileLinkId: Long,
        tags: Set<PhotoTag>,
    ) = db.inTransaction {
        db.uploadTagDao.deleteAll(uploadFileLinkId)
        db.uploadTagDao.insertOrUpdate(*tags.map { tag ->
            UploadTagEntity(uploadFileLinkId, tag.value)
        }.toTypedArray())
    }

    override suspend fun incrementUploadFileLinkAttempts(uploadFileLinkId: Long) =
        db.linkUploadDao.incrementAttempts(uploadFileLinkId)

    override suspend fun removeUploadFileLink(uploadFileLinkId: Long) =
        db.linkUploadDao.delete(uploadFileLinkId)

    override suspend fun removeUploadFileLinks(uploadFileLinkIds: List<Long>) = db.inTransaction {
        uploadFileLinkIds.chunked(MAX_VARIABLE_NUMBER).forEach { ids -> db.linkUploadDao.deleteAll(ids) }
    }

    override suspend fun removeAllUploadFileLinks(userId: UserId, uploadState: UploadState) =
        db.linkUploadDao.deleteAll(userId, uploadState)

    override suspend fun removeAllUploadFileLinks(userId: UserId, volumeId: VolumeId, uploadState: UploadState) =
        db.linkUploadDao.deleteAllByVolumeId(userId, volumeId.id, uploadState)

    override suspend fun removeAllUploadFileLinks(userId: UserId, folderId: FolderId, uploadState: UploadState) =
        db.linkUploadDao.deleteAllByFolderId(userId, folderId.id, uploadState)
    override suspend fun removeAllUploadFileLinks(
        folderId: FolderId,
        uriStrings: List<String>,
        uploadState: UploadState,
    ): Unit = db.inTransaction {
        uriStrings.chunked(MAX_VARIABLE_NUMBER).onEach { uris ->
            db.linkUploadDao.deleteAllWithUris(
                userId = folderId.userId,
                shareId = folderId.shareId.id,
                parentId = folderId.id,
                uriStrings = uris,
                uploadState = uploadState,
            )
        }
    }

    override suspend fun removeAllUploadFileLinksWithoutUri(userId: UserId): Int =
        db.linkUploadDao.deleteAllWithoutUri(userId)

    override suspend fun insertUploadBulk(uploadBulk: UploadBulk): UploadBulk = db.inTransaction {
        val uploadBulkId = db.uploadBulkDao.insert(uploadBulk.toUploadBulkEntity())
        db.uploadBulkDao.insert(
            uploadBulk.uploadFileDescriptions.map { description ->
                description.toUploadBulkUriStringEntity(uploadBulkId)
            }
        )
        uploadBulk.copy(id = uploadBulkId)
    }

    override suspend fun getUploadBulk(uploadBulkId: Long): UploadBulk? =
        db.uploadBulkDao.get(uploadBulkId)?.toUploadBulk()

    override suspend fun removeUploadBulk(uploadBulkId: Long): UploadBulk? = db.inTransaction {
        db.uploadBulkDao.get(uploadBulkId)?.let { uploadBulkWithUri ->
            db.uploadBulkDao.delete(uploadBulkWithUri.uploadBulkEntity)
            uploadBulkWithUri.toUploadBulk()
        }
    }

    override suspend fun removeUploadBulkUriStrings(uploadBulkId: Long, uriStrings: List<String>) =
        db.uploadBulkDao.delete(uploadBulkId, uriStrings)

    override suspend fun removeUploadBulkUriStrings(userId: UserId, uriStrings: List<String>) = db.inTransaction {
        uriStrings.chunked(MAX_VARIABLE_NUMBER).forEach { chunk ->
            val uploadBulkIds = db.uploadBulkDao.getIds(userId, chunk)
            db.uploadBulkDao.delete(userId, chunk)
            db.uploadBulkDao.deleteEmpty(uploadBulkIds)
        }
    }

    override suspend fun removeUploadBulks(userId: UserId): List<UploadBulk> = db.inTransaction {
        db.uploadBulkDao.getAll(userId)
            .map { uploadBulkWithUri -> uploadBulkWithUri.toUploadBulk() }
            .also { db.uploadBulkDao.deleteAll(userId) }
    }

    override suspend fun removeUploadBulks(userId: UserId, folderId: FolderId): List<UploadBulk> = db.inTransaction {
        db.uploadBulkDao.getAll(userId, folderId.id)
            .map { uploadBulkWithUri -> uploadBulkWithUri.toUploadBulk() }
            .also { db.uploadBulkDao.deleteAll(userId, folderId.id) }
    }

    override fun getUploadBulkUriStrings(userId: UserId): Flow<List<String>> =
        db.uploadBulkDao.getUriStringsFlow(userId)
            .distinctUntilChanged()
}

