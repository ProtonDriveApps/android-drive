/*
 * Copyright (c) 2025 Proton AG.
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

package me.proton.core.drive.upload.domain.usecase

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.base.domain.entity.FileTypeCategory
import me.proton.core.drive.base.domain.entity.toFileTypeCategory
import me.proton.core.drive.base.domain.extension.bytes
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.util.closeOnFailure
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.eventmanager.base.domain.usecase.UpdateEventAction
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveUploadVerificationDisabled
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlag
import me.proton.core.drive.file.base.domain.entity.ThumbnailType
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.entity.UploadState
import me.proton.core.drive.linkupload.domain.extension.userId
import me.proton.core.drive.linkupload.domain.extension.volumeId
import me.proton.core.drive.linkupload.domain.extension.volumeType
import me.proton.core.drive.linkupload.domain.manager.UploadSpeedManager
import me.proton.core.drive.linkupload.domain.usecase.UpdateLinkId
import me.proton.core.drive.linkupload.domain.usecase.UpdateUploadState
import me.proton.core.drive.volume.domain.entity.Volume
import me.proton.core.drive.thumbnail.domain.usecase.CreateThumbnail
import me.proton.core.drive.upload.domain.extension.injectMessageDigests
import me.proton.core.drive.base.domain.extension.memorizedDigest
import me.proton.core.drive.base.domain.extension.toHex
import me.proton.core.drive.upload.domain.entity.UploadFileResult
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.link.domain.extension.revisionId
import me.proton.core.drive.upload.domain.manager.UploadSdkManager
import me.proton.core.drive.upload.domain.resolver.UriResolver
import okio.FileNotFoundException
import java.io.InputStream
import java.nio.channels.Channels
import java.security.MessageDigest
import javax.inject.Inject
import me.proton.drive.sdk.ProgressUpdate
import me.proton.drive.sdk.entity.ThumbnailType as SdkThumbnailType

class UploadFile @Inject constructor(
    private val uploadSdkManager: UploadSdkManager,
    private val uriResolver: UriResolver,
    private val updateEventAction: UpdateEventAction,
    private val createThumbnail: CreateThumbnail,
    private val updateLinkId: UpdateLinkId,
    private val updateUploadState: UpdateUploadState,
    private val configurationProvider: ConfigurationProvider,
    private val getFeatureFlag: GetFeatureFlag,
    private val uploadSpeedManager: UploadSpeedManager,
) {
    @OptIn(ExperimentalStdlibApi::class)
    suspend operator fun invoke(
        uploadFileLink: UploadFileLink,
        uriString: String,
        block: suspend (Bytes) -> Unit,
    ) = coRunCatchingException {
        coroutineScope {
            try {
                val controller = uploadSdkManager.controller(uploadFileLink.id) { uploader ->
                    val (inputStream, messageDigests) = uploadFileLink.getInputStream(uriString)
                    inputStream.closeOnFailure { stream ->
                        val sha1Provider = messageDigests.firstOrNull {
                            it.algorithm == configurationProvider.contentDigestAlgorithm
                        }?.memorizedDigest()
                        uploadSdkManager.rememberContentDigest(uploadFileLink.id, sha1Provider)
                        uploader.uploadFromStream(
                            coroutineScope = this,
                            channel = Channels.newChannel(stream),
                            thumbnails = uploadFileLink.createThumbnails(uriString),
                            sha1Provider = sha1Provider,
                        )
                    }
                }
                var lastBytesCompleted: Long? = null
                suspend fun onProgress(progress: ProgressUpdate) {
                    val previous = lastBytesCompleted
                    if (progress.bytesCompleted == previous) return
                    block(progress.bytesCompleted.bytes)
                    lastBytesCompleted = progress.bytesCompleted
                    uploadSpeedManager.add(uploadFileLink.userId, progress.bytesCompleted - (previous ?: 0L))
                }
                val job = controller.progressFlow
                    .filterNotNull()
                    .onEach { progress -> onProgress(progress) }
                    .launchIn(this)
                controller.tryResume(this)
                updateUploadState(uploadFileLink.id, UploadState.UPLOADING_BLOCKS).getOrThrow()
                val result = try {
                    controller.awaitCompletion()
                } finally {
                    job.cancel()
                }
                job.join()
                // The collector may miss the final value; the SDK controller exposes a StateFlow, others are skipped
                (controller.progressFlow as? StateFlow<ProgressUpdate?>)?.value
                    ?.let { progress -> onProgress(progress) }
                val contentDigest = uploadSdkManager.contentDigest(uploadFileLink.id)?.toHex()
                updateLinkId(uploadFileLink.id, result.nodeUid.linkId, result.revisionUid.revisionId).getOrThrow()
                updateEventAction(uploadFileLink.userId, uploadFileLink.volumeId) {
                    uploadSdkManager.close(uploadFileLink.id)
                    UploadFileResult(uploadResult = result, contentDigest = contentDigest)
                }
            } finally {
                if (!isActive) {
                    withContext(NonCancellable) {
                        updateUploadState(uploadFileLink.id, UploadState.IDLE)
                    }
                }
            }
        }
    }

    private suspend fun UploadFileLink.getInputStream(
        uriString: String,
    ): Pair<InputStream, List<MessageDigest>> {
        val killSwitch = getFeatureFlag(driveUploadVerificationDisabled(userId)).on
        val uriInputStream = uriResolver.inputStream(uriString)
            ?: throw FileNotFoundException("Cannot open stream for upload")
        return if (killSwitch) {
            uriInputStream to emptyList()
        } else {
            uriInputStream.injectMessageDigests(configurationProvider.digestAlgorithms)
        }
    }

    private suspend fun UploadFileLink.createThumbnails(
        uriString: String,
    ): Map<SdkThumbnailType, ByteArray> {
        val defaultThumbnail = this@UploadFile.createThumbnail(
            uri = uriString,
            mimeType = mimeType,
            type = ThumbnailType.DEFAULT,
        ).getOrThrow()
        val photoThumbnail = if (isBiggerThenPhotoThumbnail && isImagePhoto) {
            this@UploadFile.createThumbnail(
                uri = uriString,
                mimeType = mimeType,
                type = ThumbnailType.PHOTO,
            ).getOrThrow()
        } else {
            null
        }
        return buildMap {
            defaultThumbnail?.let { put(SdkThumbnailType.THUMBNAIL, defaultThumbnail) }
            photoThumbnail?.let { put(SdkThumbnailType.PREVIEW, photoThumbnail) }
        }
    }

    private val UploadFileLink.isBiggerThenPhotoThumbnail: Boolean
        get() = mediaResolution?.let { resolution ->
            resolution.width > configurationProvider.thumbnailPhoto.maxWidth ||
                    resolution.height > configurationProvider.thumbnailPhoto.maxHeight
        } ?: false

    private val UploadFileLink.isPhoto: Boolean get() = volumeType == Volume.Type.PHOTO

    private val UploadFileLink.isImage: Boolean get() = mimeType.toFileTypeCategory() == FileTypeCategory.Image

    private val UploadFileLink.isImagePhoto: Boolean get() = isPhoto && isImage
}
