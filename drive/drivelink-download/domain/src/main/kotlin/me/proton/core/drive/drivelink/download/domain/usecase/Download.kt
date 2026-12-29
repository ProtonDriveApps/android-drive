/*
 * Copyright (c) 2021-2023 Proton AG.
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
package me.proton.core.drive.drivelink.download.domain.usecase

import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.download.domain.entity.DownloadFileLink
import me.proton.core.drive.drivelink.download.domain.entity.NetworkType
import me.proton.core.drive.drivelink.download.domain.manager.DownloadManager
import me.proton.core.drive.link.domain.entity.NodeContext
import javax.inject.Inject

class Download @Inject constructor(
    private val downloadManager: DownloadManager,
) {

    suspend operator fun invoke(
        nodeContext: NodeContext,
        retryable: Boolean = true,
        networkType: NetworkType = NetworkType.ANY,
    ) = invoke(listOf(nodeContext), retryable, networkType)

    suspend operator fun invoke(
        nodeContexts: List<NodeContext>,
        retryable: Boolean = true,
        networkType: NetworkType = NetworkType.ANY,
    ) = coRunCatchingException {
        val priority = if (retryable) {
            DownloadFileLink.AVAILABLE_OFFLINE_PRIORITY
        } else {
            DownloadFileLink.USER_PRIORITY
        }
        nodeContexts.forEach { nodeContext ->
            downloadManager.download(nodeContext, priority, retryable, networkType)
        }
    }
}
