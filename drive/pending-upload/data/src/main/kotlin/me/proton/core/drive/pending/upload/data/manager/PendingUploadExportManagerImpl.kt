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

package me.proton.core.drive.pending.upload.data.manager

import android.net.Uri
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import androidx.work.await
import kotlinx.coroutines.flow.first
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.manager.ExportDestinationPermissions
import me.proton.core.drive.base.domain.usecase.Sha256
import me.proton.core.drive.pending.upload.data.worker.ExportPendingUploadsWorker
import me.proton.core.drive.pending.upload.domain.entity.PendingUploadExportDestination
import me.proton.core.drive.pending.upload.domain.exception.ExportStillRunningException
import me.proton.core.drive.pending.upload.domain.manager.PendingUploadExportManager
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import javax.inject.Inject

class PendingUploadExportManagerImpl @Inject constructor(
    private val workManager: WorkManager,
    private val exportDestinationPermissions: ExportDestinationPermissions,
    private val sha256: Sha256,
    private val repository: PendingUploadRepository,
) : PendingUploadExportManager {

    override suspend fun export(
        userId: UserId,
        ids: List<String>,
        destination: PendingUploadExportDestination,
    ) {
        require(ids.isNotEmpty()) { "Nothing to export" }
        val uniqueWorkName = uniqueWorkName(userId, destination)
        val names = repository.getPendingUploads(userId, ids).associate { pendingUpload ->
            pendingUpload.id to pendingUpload.name
        }
        val requests = ids.mapIndexed { index, id ->
            ExportPendingUploadsWorker.getWorkRequest(
                userId = userId,
                id = id,
                name = names[id],
                destinationUri = destination.uriString,
                isFolder = destination is PendingUploadExportDestination.Folder,
                isLast = index == ids.lastIndex,
                tags = listOf(uniqueWorkName),
            )
        }
        requests
            .drop(1)
            .fold(
                workManager.beginUniqueWork(uniqueWorkName, ExistingWorkPolicy.KEEP, requests.first())
            ) { continuation, request -> continuation.then(request) }
            .enqueue()
            .await()
        exportDestinationPermissions.take(Uri.parse(destination.uriString))
        exportDestinationPermissions.releaseUnused()
        if (workManager.getWorkInfoByIdFlow(requests.first().id).first() == null) {
            throw ExportStillRunningException()
        }
    }

    private fun uniqueWorkName(userId: UserId, destination: PendingUploadExportDestination): String =
        "pending_upload_export=${userId.id}=${sha256(destination.uriString, Sha256.OutputFormat.HEX).getOrThrow()}"
}
