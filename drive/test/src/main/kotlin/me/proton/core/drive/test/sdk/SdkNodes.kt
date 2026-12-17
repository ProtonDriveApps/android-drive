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

import me.proton.core.drive.base.domain.api.ProtonApiCode.NOT_EXISTS
import me.proton.core.drive.db.test.deviceRootId
import me.proton.core.drive.db.test.mainRootId
import me.proton.core.drive.db.test.photoRootId
import me.proton.core.drive.db.test.photoVolumeId
import me.proton.core.drive.db.test.volumeId
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.drive.sdk.ProtonDriveSdkException
import me.proton.drive.sdk.ProtonSdkError
import me.proton.drive.sdk.entity.AdditionalMetadataProperty
import me.proton.drive.sdk.entity.AlbumNode
import me.proton.drive.sdk.entity.Author
import me.proton.drive.sdk.entity.Device
import me.proton.drive.sdk.entity.DeviceType
import me.proton.drive.sdk.entity.DeviceUid
import me.proton.drive.sdk.entity.DriveError
import me.proton.drive.sdk.entity.FileContentDigests
import me.proton.drive.sdk.entity.FileNode
import me.proton.drive.sdk.entity.FileRevision
import me.proton.drive.sdk.entity.FolderNode
import me.proton.drive.sdk.entity.MemberRole
import me.proton.drive.sdk.entity.Membership
import me.proton.drive.sdk.entity.Node
import me.proton.drive.sdk.entity.NodeUid
import me.proton.drive.sdk.entity.OwnedBy
import me.proton.drive.sdk.entity.ParentNodeUid
import me.proton.drive.sdk.entity.PhotoNode
import me.proton.drive.sdk.entity.PhotoTag
import me.proton.drive.sdk.entity.RevisionState
import me.proton.drive.sdk.entity.RevisionUid
import me.proton.drive.sdk.entity.ScopeId
import me.proton.drive.sdk.entity.ThumbnailHeader
import java.time.Instant
import java.time.OffsetDateTime

private val VOLUME_ID = volumeId.id
private val ROOT_UID = ParentNodeUid(mainRootId.nodeUid(volumeId).value)
private val AUTHOR = Result.success(Author("author@proton.test"))
private const val NODE_NOT_FOUND_MESSAGE = "This file or folder is no longer available"

fun folderNode(
    uid: NodeUid = NodeUid("$VOLUME_ID~folder-id"),
    parentUid: ParentNodeUid? = ROOT_UID,
    treeEventScopeId: ScopeId = ScopeId(VOLUME_ID),
    name: Result<String> = Result.success("folder"),
    creationTime: Instant = Instant.EPOCH,
    trashTime: Instant? = null,
    nameAuthor: Result<Author> = AUTHOR,
    keyAuthor: Result<Author> = AUTHOR,
    ownedBy: OwnedBy = OwnedBy(email = null, organization = null),
    isShared: Boolean = false,
    isSharedByUrl: Boolean = false,
    directRole: MemberRole = MemberRole.ADMIN,
    membership: Membership? = null,
    errors: List<DriveError> = emptyList(),
    deprecatedShareId: String? = null
) = FolderNode(
    uid = uid,
    parentUid = parentUid,
    treeEventScopeId = treeEventScopeId,
    name = name,
    creationTime = creationTime,
    trashTime = trashTime,
    nameAuthor = nameAuthor,
    keyAuthor = keyAuthor,
    ownedBy = ownedBy,
    isShared = isShared,
    isSharedByUrl = isSharedByUrl,
    directRole = directRole,
    membership = membership,
    errors = errors,
    deprecatedShareId = deprecatedShareId
)

fun fileNode(
    uid: NodeUid = NodeUid("$VOLUME_ID~file-id"),
    parentUid: ParentNodeUid? = ROOT_UID,
    treeEventScopeId: ScopeId = ScopeId(VOLUME_ID),
    name: Result<String> = Result.success("file.txt"),
    mediaType: String = "text/plain",
    creationTime: Instant = Instant.EPOCH,
    trashTime: Instant? = null,
    nameAuthor: Result<Author> = AUTHOR,
    keyAuthor: Result<Author> = AUTHOR,
    ownedBy: OwnedBy = OwnedBy(email = null, organization = null),
    directRole: MemberRole = MemberRole.ADMIN,
    membership: Membership? = null,
    activeRevision: FileRevision = fileRevision(),
    totalStorageSize: Long = 0,
    isShared: Boolean = false,
    isSharedByUrl: Boolean = false,
    errors: List<DriveError> = emptyList(),
    deprecatedShareId: String? = null
) = FileNode(
    uid = uid,
    parentUid = parentUid,
    treeEventScopeId = treeEventScopeId,
    name = name,
    mediaType = mediaType,
    creationTime = creationTime,
    trashTime = trashTime,
    nameAuthor = nameAuthor,
    keyAuthor = keyAuthor,
    ownedBy = ownedBy,
    directRole = directRole,
    membership = membership,
    activeRevision = activeRevision,
    totalStorageSize = totalStorageSize,
    isShared = isShared,
    isSharedByUrl = isSharedByUrl,
    errors = errors,
    deprecatedShareId = deprecatedShareId
)

fun photoNode(
    uid: NodeUid = NodeUid("${photoVolumeId.id}~photo-id"),
    parentUid: ParentNodeUid? = ParentNodeUid(photoRootId.nodeUid(photoVolumeId).value),
    treeEventScopeId: ScopeId = ScopeId(photoVolumeId.id),
    name: Result<String> = Result.success("photo.jpg"),
    mediaType: String = "image/jpeg",
    creationTime: Instant = Instant.EPOCH,
    trashTime: Instant? = null,
    nameAuthor: Result<Author> = AUTHOR,
    keyAuthor: Result<Author> = AUTHOR,
    ownedBy: OwnedBy = OwnedBy(email = null, organization = null),
    activeRevision: FileRevision = fileRevision(),
    totalStorageSize: Long = 0,
    isShared: Boolean = false,
    isSharedByUrl: Boolean = false,
    directRole: MemberRole = MemberRole.ADMIN,
    membership: Membership? = null,
    errors: List<DriveError> = emptyList(),
    captureTime: Instant = Instant.EPOCH,
    albumUids: List<NodeUid> = emptyList(),
    deprecatedShareId: String? = null,
    tags: List<PhotoTag> = emptyList(),
    relatedPhotoUids: List<NodeUid> = emptyList(),
    contentHash: ByteArray? = null
) = PhotoNode(
    uid = uid,
    parentUid = parentUid,
    treeEventScopeId = treeEventScopeId,
    name = name,
    mediaType = mediaType,
    creationTime = creationTime,
    trashTime = trashTime,
    nameAuthor = nameAuthor,
    keyAuthor = keyAuthor,
    ownedBy = ownedBy,
    activeRevision = activeRevision,
    totalStorageSize = totalStorageSize,
    isShared = isShared,
    isSharedByUrl = isSharedByUrl,
    directRole = directRole,
    membership = membership,
    errors = errors,
    captureTime = captureTime,
    albumUids = albumUids,
    deprecatedShareId = deprecatedShareId,
    tags = tags,
    relatedPhotoUids = relatedPhotoUids,
    contentHash = contentHash
)

fun albumNode(
    uid: NodeUid = NodeUid("$VOLUME_ID~album-id"),
    parentUid: ParentNodeUid? = ROOT_UID,
    treeEventScopeId: ScopeId = ScopeId(VOLUME_ID),
    name: Result<String> = Result.success("album"),
    creationTime: Instant = Instant.EPOCH,
    trashTime: Instant? = null,
    nameAuthor: Result<Author> = AUTHOR,
    keyAuthor: Result<Author> = AUTHOR,
    ownedBy: OwnedBy = OwnedBy(email = null, organization = null),
    isShared: Boolean = false,
    isSharedByUrl: Boolean = false,
    directRole: MemberRole = MemberRole.ADMIN,
    membership: Membership? = null,
    errors: List<DriveError> = emptyList(),
    photoCount: Long = 0,
    coverPhotoNodeUid: NodeUid? = null,
    lastActivityTime: Instant? = null,
    deprecatedShareId: String? = null
) = AlbumNode(
    uid = uid,
    parentUid = parentUid,
    treeEventScopeId = treeEventScopeId,
    name = name,
    creationTime = creationTime,
    trashTime = trashTime,
    nameAuthor = nameAuthor,
    keyAuthor = keyAuthor,
    ownedBy = ownedBy,
    isShared = isShared,
    isSharedByUrl = isSharedByUrl,
    directRole = directRole,
    membership = membership,
    errors = errors,
    photoCount = photoCount,
    coverPhotoNodeUid = coverPhotoNodeUid,
    lastActivityTime = lastActivityTime,
    deprecatedShareId = deprecatedShareId
)

fun fileRevision(
    uid: RevisionUid = RevisionUid("$VOLUME_ID~file-id~revision-file-id"),
    state: RevisionState = RevisionState.ACTIVE,
    creationTime: Instant = Instant.EPOCH,
    storageSize: Long = 0,
    claimedSize: Long? = null,
    claimedDigests: FileContentDigests? = null,
    claimedModificationTime: OffsetDateTime? = null,
    thumbnails: List<ThumbnailHeader> = emptyList(),
    claimedAdditionalMetadata: List<AdditionalMetadataProperty>? = null,
    contentAuthor: Result<Author>? = null
) = FileRevision(
    uid = uid,
    state = state,
    creationTime = creationTime,
    storageSize = storageSize,
    claimedSize = claimedSize,
    claimedDigests = claimedDigests,
    claimedModificationTime = claimedModificationTime,
    thumbnails = thumbnails,
    claimedAdditionalMetadata = claimedAdditionalMetadata,
    contentAuthor = contentAuthor
)

fun device(
    uid: DeviceUid = DeviceUid("device-id"),
    type: DeviceType = DeviceType.WINDOWS,
    name: Result<String> = Result.success("device"),
    rootFolderUid: NodeUid = deviceRootId(1).nodeUid(volumeId),
    creationTime: Instant = Instant.EPOCH,
    lastSyncTime: Instant? = null,
    shareId: String = "share-id"
) = Device(
    uid = uid,
    type = type,
    name = name,
    rootFolderUid = rootFolderUid,
    creationTime = creationTime,
    lastSyncTime = lastSyncTime,
    shareId = shareId
)

/** The error the SDK reports for a node it cannot find, as the fakes return it for an unknown uid. */
fun nodeNotFound(nodeUid: NodeUid?) = ProtonDriveSdkException(
    message = NODE_NOT_FOUND_MESSAGE,
    error = ProtonSdkError(
        message = NODE_NOT_FOUND_MESSAGE,
        type = "NodeNotFoundException",
        domain = ProtonSdkError.ErrorDomain.BusinessLogic,
        primaryCode = NOT_EXISTS.toLong(),
        additionalData = ProtonSdkError.Data.NodeNotFound(nodeUid)
    )
)

internal fun Node.withChanges(
    parentUid: ParentNodeUid? = this.parentUid,
    name: Result<String> = this.name,
    trashTime: Instant? = this.trashTime
): Node = when (this) {
    is FileNode -> copy(parentUid = parentUid, name = name, trashTime = trashTime)
    is FolderNode -> copy(parentUid = parentUid, name = name, trashTime = trashTime)
    is PhotoNode -> copy(parentUid = parentUid, name = name, trashTime = trashTime)
    is AlbumNode -> copy(parentUid = parentUid, name = name, trashTime = trashTime)
}
