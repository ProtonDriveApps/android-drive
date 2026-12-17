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
package me.proton.core.drive.drivelink.upload.domain.usecase

import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.util.coRunCatching
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.extension.folderContext
import me.proton.core.drive.drivelink.domain.usecase.GetNodeContext
import me.proton.core.drive.drivelink.upload.domain.entity.Notifications
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.linkupload.domain.entity.NetworkTypeProviderType
import me.proton.core.drive.linkupload.domain.entity.UploadFileDescription
import me.proton.core.drive.linkupload.domain.usecase.CreateUploadBulk
import me.proton.core.drive.upload.domain.exception.NotEnoughSpaceException
import me.proton.core.drive.upload.domain.manager.UploadWorkManager
import me.proton.core.drive.upload.domain.provider.FileProvider
import me.proton.core.drive.upload.domain.resolver.UriResolver
import me.proton.core.drive.upload.domain.usecase.AcquireUploadUri
import me.proton.core.drive.upload.domain.usecase.HasEnoughAvailableSpace
import javax.inject.Inject

class UploadFiles @Inject constructor(
    private val hasEnoughAvailableSpace: HasEnoughAvailableSpace,
    private val uploadWorkManager: UploadWorkManager,
    private val getNodeContext: GetNodeContext,
    private val createUploadBulk: CreateUploadBulk,
    private val configurationProvider: ConfigurationProvider,
    private val validateUploadLimit: ValidateUploadLimit,
    private val fileProvider: FileProvider,
    private val uriResolver: UriResolver,
    private val acquireUploadUri: AcquireUploadUri,
) {
    suspend operator fun invoke(
        folder: DriveLink.Folder,
        uploadFileDescriptions: List<UploadFileDescription>,
        notifications: Notifications = Notifications.TurnedOn,
        shouldDeleteSource: Boolean = false,
        background: Boolean = false,
        networkTypeProviderType: NetworkTypeProviderType = NetworkTypeProviderType.DEFAULT,
        shouldBroadcastErrorMessage: Boolean = true,
        priority: Long,
    ): Result<Unit> = coRunCatching {
        if (uploadFileDescriptions.isEmpty()) return@coRunCatching

        validateUploadLimit(folder.userId, uploadFileDescriptions.size)
            .onFailure {
                if (shouldDeleteSource) {
                    uploadFileDescriptions.forEach { uriString ->
                        fileProvider.getFile(uriString.uri).delete()
                    }
                }
            }
            .getOrThrow()
        if (background || uploadFileDescriptions.size > configurationProvider.bulkUploadThreshold) {
            processInBackground(
                folder = folder,
                uploadFileDescriptions = uploadFileDescriptions,
                notifications = notifications,
                networkTypeProviderType = networkTypeProviderType,
                priority = priority,
                shouldBroadcastErrorMessage = shouldBroadcastErrorMessage,
                shouldDeleteSource = shouldDeleteSource,
            )
        } else {
            processInForeground(
                folder = folder,
                uploadFileDescriptions = uploadFileDescriptions,
                notifications = notifications,
                networkTypeProviderType = networkTypeProviderType,
                priority = priority,
                shouldBroadcastErrorMessage = shouldBroadcastErrorMessage,
                shouldDeleteSource = shouldDeleteSource,
            )
        }
    }

    private suspend fun processInForeground(
        folder: DriveLink.Folder,
        uploadFileDescriptions: List<UploadFileDescription>,
        notifications: Notifications,
        networkTypeProviderType: NetworkTypeProviderType,
        priority: Long,
        shouldBroadcastErrorMessage: Boolean,
        shouldDeleteSource: Boolean = false,
    ) = uploadFileDescriptions.map { description -> description.uri }.let { uriStrings ->
        if (!hasEnoughAvailableSpace(folder.userId, uriStrings)) {
            if (shouldDeleteSource) {
                uriStrings.forEach { uriString ->
                    if (shouldDeleteSource) fileProvider.getFile(uriString).delete()
                }
            }
            throw NotEnoughSpaceException()
        } else {
            acquireUploadUri(uriStrings).getOrNull(LogTag.UPLOAD, "Cannot acquire uris")
            with(uploadWorkManager) {
                val uploadFileLinks = upload(
                    parentFolderContext = folder.folderContext,
                    shareId = folder.id.shareId,
                    uploadFileDescriptions = uploadFileDescriptions,
                    shouldDeleteSource = shouldDeleteSource,
                    networkTypeProviderType = networkTypeProviderType,
                    shouldAnnounceEvent = notifications.system.announceUpload,
                    priority = priority,
                    shouldBroadcastErrorMessage = shouldBroadcastErrorMessage,
                )
                if (notifications.inApp.showFilesBeingUploaded) {
                    broadcastFilesBeingUploaded(
                        folder = folder,
                        uriStrings = uriStrings,
                        uploadFileLinks = uploadFileLinks,
                    )
                }
            }
        }
    }

    private suspend fun processInBackground(
        folder: DriveLink.Folder,
        uploadFileDescriptions: List<UploadFileDescription>,
        notifications: Notifications,
        networkTypeProviderType: NetworkTypeProviderType,
        priority: Long,
        shouldDeleteSource: Boolean = false,
        shouldBroadcastErrorMessage: Boolean,
    ) {
        acquireUploadUri(uploadFileDescriptions.map { description -> description.uri })
            .getOrNull(LogTag.UPLOAD, "Cannot acquire uris")
        uploadWorkManager.upload(
            createUploadBulk(
                parentFolderContext = folder.folderContext,
                shareId = folder.id.shareId,
                uploadFileDescriptions = uploadFileDescriptions.withPermissionUri(),
                shouldDeleteSource = shouldDeleteSource,
                networkTypeProviderType = networkTypeProviderType,
                shouldAnnounceEvent = notifications.system.announceUpload,
                priority = priority,
                shouldBroadcastErrorMessage = shouldBroadcastErrorMessage,
            ).getOrThrow(),
            folder,
            showPreparingUpload = notifications.inApp.showPreparingUpload,
            showFilesBeingUploaded = notifications.inApp.showFilesBeingUploaded,
        )
    }

    private suspend fun List<UploadFileDescription>.withPermissionUri() = map { description ->
        description.copy(permissionUriString = uriResolver.permissionUriString(description.uri))
    }
}
