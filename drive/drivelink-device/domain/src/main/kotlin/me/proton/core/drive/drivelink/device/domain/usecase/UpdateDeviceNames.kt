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

package me.proton.core.drive.drivelink.device.domain.usecase

import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.device.domain.repository.DeviceRepository
import me.proton.core.drive.drivelink.domain.usecase.GetNodeContext
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.link.domain.usecase.FetchNode
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject

/** Stores the SDK name of each device whose root folder is given; other folders are skipped. */
class UpdateDeviceNames @Inject constructor(
    private val deviceRepository: DeviceRepository,
    private val getNodeContext: GetNodeContext,
    private val fetchNode: FetchNode,
) {
    suspend operator fun invoke(folderIds: List<FolderId>) {
        folderIds.forEach { folderId ->
            coRunCatchingException { updateName(folderId) }
                .onFailure { error ->
                    CoreLogger.w(LogTag.EVENTS, error, "Cannot update the device name of root folder ${folderId.id}")
                }
        }
    }

    private suspend fun updateName(folderId: FolderId) {
        val device = deviceRepository.getDeviceByRootLinkId(folderId) ?: return
        val node = fetchNode(getNodeContext(folderId).getOrThrow()).getOrThrow() ?: return
        deviceRepository.updateName(folderId.userId, device.id, node.name.getOrNull().orEmpty())
    }
}
