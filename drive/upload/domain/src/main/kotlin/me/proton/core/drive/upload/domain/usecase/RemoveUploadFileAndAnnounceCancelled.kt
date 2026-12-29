/*
 * Copyright (c) 2023 Proton AG.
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

import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.extension.userId
import me.proton.core.drive.upload.domain.entity.UploadSourceResult
import me.proton.core.drive.upload.domain.manager.UploadSdkManager
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject

class RemoveUploadFileAndAnnounceCancelled @Inject constructor(
    private val removeUploadFile: RemoveUploadFile,
    private val announceUploadEvent: AnnounceUploadEvent,
    private val uploadSdkManager: UploadSdkManager,
    private val releaseUploadUri: ReleaseUploadUri,
    private val reportUploadFinished: ReportUploadFinished,
) {
    suspend operator fun invoke(uploadFileLink: UploadFileLink) = coRunCatchingException {
        uploadSdkManager.cancel(uploadFileLink.id)
        uploadFileLink.uriString?.let { uriString ->
            reportUploadFinished(uploadFileLink.userId, uriString, UploadSourceResult.Cancelled(uploadFileLink))
                .onFailure { error ->
                    CoreLogger.w(
                        with(LogTag.UploadTag) { uploadFileLink.id.logTag() },
                        error,
                        "Upload source handler failed",
                    )
                }
        }
        removeUploadFile(uploadFileLink).getOrThrow()
        uploadFileLink.uriString?.let { uriString ->
            releaseUploadUri(uriString).getOrNull(LogTag.UPLOAD, "Cannot release uri")
        }
        announceUploadEvent(
            uploadFileLink = uploadFileLink,
            uploadEvent = Event.Upload(
                state = Event.Upload.UploadState.UPLOAD_CANCELLED,
                uploadFileLinkId = uploadFileLink.id,
                percentage = Percentage(0),
                shouldShow = uploadFileLink.shouldAnnounceEvent,
            )
        )
    }
}
