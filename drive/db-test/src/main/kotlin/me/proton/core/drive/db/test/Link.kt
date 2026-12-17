/*
 * Copyright (c) 2023-2024 Proton AG.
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

package me.proton.core.drive.db.test

import me.proton.core.account.data.entity.AccountEntity
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.link.data.api.entity.LinkDto
import me.proton.core.drive.link.data.db.entity.LinkAlbumPropertiesEntity
import me.proton.core.drive.link.data.db.entity.LinkEntity
import me.proton.core.drive.link.data.db.entity.LinkFilePropertiesEntity
import me.proton.core.drive.link.data.db.entity.LinkFolderPropertiesEntity
import me.proton.core.drive.link.data.db.entity.LinkTagEntity
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.photo.data.db.entity.PhotoListingEntity
import me.proton.core.drive.share.data.api.ShareDto
import me.proton.core.drive.share.data.db.ShareEntity
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.drive.volume.data.db.VolumeEntity
import me.proton.core.user.data.entity.UserEntity

data class FolderContext(
    val db: TestDatabase,
    val user: UserEntity,
    val account: AccountEntity,
    val volume: VolumeEntity,
    val share: ShareEntity,
    val link: LinkEntity,
    val parent: LinkEntity? = null,
) : BaseContext()

data class FileContext(
    val db: TestDatabase,
    val user: UserEntity,
    val account: AccountEntity,
    val volume: VolumeEntity,
    val share: ShareEntity,
    val link: LinkEntity,
    val parent: LinkEntity,
    val revisionId: String,
) : BaseContext()

data class AlbumContext(
    val db: TestDatabase,
    val user: UserEntity,
    val account: AccountEntity,
    val volume: VolumeEntity,
    val share: ShareEntity,
    val link: LinkEntity,
    val parent: LinkEntity,
) : BaseContext()

suspend fun ShareContext.folder(
    id: String,
    block: suspend FolderContext.() -> Unit,
): FolderId {
    folder(
        link = NullableLinkEntity(id = id, type = 1L),
        properties = LinkFolderPropertiesEntity(
            userId = user.userId,
            shareId = share.id,
            linkId = id,
            nodeHashKey = "node-hash-key-$id"
        ),
        block = block,
    )
    return FolderId(ShareId(user.userId, share.id), id)
}

suspend fun ShareContext.folder(
    link: LinkEntity,
    properties: LinkFolderPropertiesEntity,
    block: suspend FolderContext.() -> Unit,
) {
    db.driveDatabase.driveLinkDao.insertOrUpdate(link)
    db.driveDatabase.driveLinkDao.insertOrUpdate(properties)
    FolderContext(db, user, account, volume, share, link).block()
}


suspend fun FolderContext.folder(
    id: String,
    sharingDetailsShareId: String? = null,
    block: suspend FolderContext.() -> Unit = {},
): FolderId = folder(
    link = NullableLinkEntity(
        id = id,
        parentId = link.id,
        type = 1L,
        sharingDetailsShareId = sharingDetailsShareId,
    ),
    block = block
)

suspend fun FolderContext.folder(
    link: LinkEntity,
    properties: LinkFolderPropertiesEntity = LinkFolderPropertiesEntity(
        userId = user.userId,
        shareId = share.id,
        linkId = link.id,
        nodeHashKey = "node-hash-key-${link.id}"
    ),
    block: suspend FolderContext.() -> Unit,
): FolderId {
    db.driveDatabase.driveLinkDao.insertOrUpdate(link)
    db.driveDatabase.driveLinkDao.insertOrUpdate(properties)
    FolderContext(db, user, account, volume, share, link, this.link).block()
    return FolderId(ShareId(user.userId, share.id), link.id)
}

suspend fun FolderContext.file(
    id: String,
    sharingDetailsShareId: String? = null,
    tags: List<Long> = emptyList(),
    block: suspend FileContext.() -> Unit = {},
): FileId = file(
    link = NullableLinkEntity(
        id = id,
        parentId = this.link.id,
        type = 2L,
        sharingDetailsShareId = sharingDetailsShareId,
    ),
    tags = tags,
    block = block,
)

suspend fun FolderContext.file(
    link: LinkEntity,
    photoCaptureTime: Long? = null,
    properties: LinkFilePropertiesEntity = linkFilePropertiesEntity(link, photoCaptureTime),
    tags: List<Long> = emptyList(),
    block: suspend FileContext.() -> Unit = {},
): FileId {
    db.driveDatabase.driveLinkDao.insertOrUpdate(link)
    db.driveDatabase.driveLinkDao.insertOrUpdate(properties)
    if (share.type == ShareDto.TYPE_PHOTO) {
        db.driveDatabase.photoListingDao.insertOrUpdate(
            PhotoListingEntity(
                userId = user.userId,
                volumeId = volume.id,
                shareId = share.id,
                linkId = link.id,
                captureTime = photoCaptureTime ?: 0,
                hash = null,
                contentHash = null,
            )
        )
    }
    db.driveDatabase.driveLinkDao.insertTags(*tags.map { tag ->
        LinkTagEntity(userId, share.id, link.id, tag)
    }.toTypedArray())
    FileContext(
        db = db,
        user = user,
        account = account,
        volume = volume,
        share = share,
        link = link,
        parent = this.link,
        revisionId = properties.activeRevisionId,
    ).block()
    return FileId(ShareId(user.userId, share.id), link.id)
}

fun FolderContext.linkFilePropertiesEntity(
    link: LinkEntity,
    photoCaptureTime: Long? = null,
    photoContentHash: String? = null,
    defaultThumbnailId: String? = null,
) =
    LinkFilePropertiesEntity(
        userId = user.userId,
        shareId = share.id,
        linkId = link.id,
        activeRevisionId = "revision-${link.id}",
        hasThumbnail = false,
        contentKeyPacket = "",
        contentKeyPacketSignature = null,
        activeRevisionSignatureAddress = null,
        photoCaptureTime = photoCaptureTime,
        photoContentHash = photoContentHash,
        defaultThumbnailId = defaultThumbnailId,
    )

suspend fun FolderContext.album(
    id: String,
    block: suspend AlbumContext.() -> Unit,
): AlbumId = album(
    link = NullableLinkEntity(id = id, parentId = this.link.id, type = 3L),
    properties = LinkAlbumPropertiesEntity(
        userId = user.userId,
        shareId = share.id,
        linkId = id,
        nodeHashKey = "node-hash-key-$id",
        locked = false,
        lastActivityTime = 0L,
        photoCount = 0L,
        coverLinkId = null,
    ),
    block = block,
)

suspend fun FolderContext.album(
    link: LinkEntity,
    properties: LinkAlbumPropertiesEntity = LinkAlbumPropertiesEntity(
        userId = user.userId,
        shareId = share.id,
        linkId = link.id,
        nodeHashKey = "node-hash-key-${link.id}",
        locked = false,
        lastActivityTime = 0L,
        photoCount = 0L,
        coverLinkId = null,
    ),
    block: suspend AlbumContext.() -> Unit,
): AlbumId {
    db.driveDatabase.driveLinkDao.insertOrUpdate(link)
    db.driveDatabase.driveLinkDao.insertOrUpdate(properties)
    AlbumContext(db, user, account, volume, share, link, this.link).block()
    return AlbumId(ShareId(user.userId, share.id), link.id)
}

@Suppress("FunctionName")
private fun ShareContext.NullableLinkEntity(
    id: String,
    type: Long,
    parentId: String? = null,
) = NullableLinkEntity(
    userId = user.userId,
    shareId = share.id,
    id = id,
    parentId = parentId,
    type = type,
    signatureAddress = account.email ?: "",
)

@Suppress("FunctionName")
fun FolderContext.NullableLinkEntity(
    id: String,
    parentId: String?,
    type: Long,
    sharingDetailsShareId: String? = null,
    name: String = id,
) = NullableLinkEntity(
    userId = user.userId,
    shareId = share.id,
    id = id,
    parentId = parentId,
    type = type,
    sharingDetailsShareId = sharingDetailsShareId,
    signatureAddress = account.email ?: "",
    name = name,
)

@Suppress("FunctionName")
fun NullableLinkEntity(
    userId: UserId,
    shareId: String,
    id: String,
    parentId: String?,
    type: Long,
    signatureAddress: String,
    name: String = id,
    state: Long = LinkDto.STATE_ACTIVE,
    sharingDetailsShareId: String? = null,
) = LinkEntity(
    id = id,
    shareId = shareId,
    userId = userId,
    parentId = parentId,
    type = type,
    name = name,
    nameSignatureEmail = "",
    hash = "",
    state = state,
    expirationTime = null,
    size = type,
    mimeType = "",
    attributes = type,
    permissions = type,
    nodeKey = "node-key-$id",
    nodePassphrase = "l".repeat(32),
    nodePassphraseSignature = "",
    signatureAddress = signatureAddress,
    creationTime = type,
    lastModified = type,
    trashedTime = null,
    shared = type,
    numberOfAccesses = type,
    shareUrlExpirationTime = null,
    xAttr = null,
    sharingDetailsShareId = sharingDetailsShareId,
    shareUrlId = null,
)
