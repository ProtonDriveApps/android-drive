/*
 * Copyright (c) 2026 Proton AG.
 * This file is part of Proton Drive.
 *
 * Proton Drive is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Drive is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Drive.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.core.drive.drivelink.shared.data.usecase

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import me.proton.core.drive.base.data.extension.getDefaultMessage
import me.proton.core.drive.base.data.extension.log
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag.SHARING
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.provider.ProtonDriveClientProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.eventmanager.base.domain.usecase.UpdateEventAction
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.share.domain.usecase.DeleteShare
import me.proton.core.drive.share.user.domain.usecase.DeleteLocalSharedWithMe
import me.proton.core.drive.volume.domain.extension.volumeId
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject

class LeaveShare @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val protonDriveClientProvider: ProtonDriveClientProvider,
    private val updateEventAction: UpdateEventAction,
    private val broadcastMessages: BroadcastMessages,
    private val configurationProvider: ConfigurationProvider,
    private val deleteShare: DeleteShare,
    private val deleteLocalSharedWithMe: DeleteLocalSharedWithMe,
) {

    suspend operator fun invoke(driveLink: DriveLink): Result<Boolean> = coRunCatchingException {
        val userId = driveLink.userId
        val nodeUid = driveLink.id.nodeUid(driveLink.volumeId)
        val client = protonDriveClientProvider
            .getOrCreate(userId)
            .getOrThrow()
        val node = client.getNode(nodeUid)
        if (node != null && node.isShared) {
            coRunCatchingException {
                updateEventAction(
                    userId = userId,
                    nodeUid = nodeUid,
                ) {
                    client.leaveSharedNode(nodeUid)
                }
            }.onFailure { error ->
                error.log(SHARING, "Cannot leave share")
                broadcastMessages(
                    userId = userId,
                    message = error.getDefaultMessage(
                        appContext,
                        configurationProvider.useExceptionMessage
                    ),
                    type = BroadcastMessage.Type.ERROR
                )
            }.getOrThrow()
            deleteShare(
                shareId = driveLink.id.shareId,
                locallyOnly = true
            ).getOrNull(SHARING, "Cannot remove local share")
            deleteLocalSharedWithMe(
                volumeId = driveLink.volumeId,
                linkId = driveLink.id,
            ).getOrNull(SHARING, "Cannot remove local shared with me listing")
            true
        } else {
            CoreLogger.w(
                tag = SHARING,
                message = """
                    Skipping leave share (isShared:${node?.isShared}, isSharedByUrl:${node?.isSharedByUrl})
                """.trimIndent(),
            )
            false
        }
    }
}
