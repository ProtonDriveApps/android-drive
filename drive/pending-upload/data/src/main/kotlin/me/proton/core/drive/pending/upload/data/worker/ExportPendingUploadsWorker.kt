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

package me.proton.core.drive.pending.upload.data.worker

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.manager.ExportDestinationPermissions
import me.proton.core.drive.base.data.workmanager.addTags
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.extension.copyCancellableTo
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.pending.upload.domain.usecase.GetPendingFile
import me.proton.core.util.kotlin.CoreLogger
import java.io.FileNotFoundException
import java.io.IOException
import me.proton.core.drive.i18n.R as I18N

@HiltWorker
class ExportPendingUploadsWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val repository: PendingUploadRepository,
    private val getPendingFile: GetPendingFile,
    private val broadcastMessages: BroadcastMessages,
    private val exportDestinationPermissions: ExportDestinationPermissions,
) : CoroutineWorker(appContext, workerParams) {

    private val userId = UserId(requireNotNull(inputData.getString(KEY_USER_ID)) { "User id is required" })
    private val pendingUploadId = requireNotNull(inputData.getString(KEY_ID)) { "Pending upload id is required" }
    private val name = inputData.getString(KEY_NAME)
    private val destinationUri = Uri.parse(
        requireNotNull(inputData.getString(KEY_DESTINATION_URI)) { "Destination is required" }
    )
    private val isFolder = inputData.getBoolean(KEY_IS_FOLDER, false)
    private val isLast = inputData.getBoolean(KEY_IS_LAST, true)

    override suspend fun doWork(): Result {
        val isExported = export()
        val exportedCount = inputData.getInt(KEY_EXPORTED_COUNT, 0) + if (isExported) 1 else 0
        val failedCount = inputData.getInt(KEY_FAILED_COUNT, 0) + if (isExported) 0 else 1
        val failedName = inputData.getString(KEY_FAILED_NAME) ?: name.takeUnless { isExported }
        if (isLast) {
            broadcastOutcome(exportedCount = exportedCount, failedCount = failedCount, failedName = failedName)
        }
        exportDestinationPermissions.releaseUnused(excludeWorkId = id)
        return Result.success(
            Data.Builder()
                .putInt(KEY_EXPORTED_COUNT, exportedCount)
                .putInt(KEY_FAILED_COUNT, failedCount)
                .putString(KEY_FAILED_NAME, failedName)
                .build()
        )
    }

    private suspend fun export(): Boolean {
        var createdUri: Uri? = null
        var isOpenedForWriting = false
        return try {
            val pendingUpload = requireNotNull(
                repository.getPendingUpload(userId, pendingUploadId)?.takeIf { it.isComplete }
            ) { "Pending file to export is missing" }
            val writtenSize = withContext(Dispatchers.IO) {
                getPendingFile(pendingUpload).inputStream().use { inputStream ->
                    val documentUri = if (isFolder) {
                        createDocument(pendingUpload).also { uri -> createdUri = uri }
                    } else {
                        destinationUri
                    }
                    ensureActive()
                    val outputStream = applicationContext.contentResolver.openOutputStream(documentUri, "wt")
                        ?: throw FileNotFoundException("Cannot open the document")
                    isOpenedForWriting = true
                    outputStream.use { inputStream.copyCancellableTo(outputStream) }
                }
            }
            if (writtenSize != pendingUpload.size.value) {
                throw IOException("Written size differs from the file size")
            }
            true
        } catch (e: CancellationException) {
            createdUri?.let { uri -> withContext(NonCancellable) { deleteDocument(uri) } }
            throw e
        } catch (e: Exception) {
            CoreLogger.w(
                LogTag.PENDING_UPLOAD,
                "Cannot export pending file ${pendingUploadId.logId()} (${e.javaClass.simpleName})",
            )
            when {
                isFolder -> createdUri?.let { uri -> deleteDocument(uri) }
                isOpenedForWriting -> deleteDocument(destinationUri)
                else -> deleteDocumentIfEmpty(destinationUri)
            }
            false
        }
    }

    private suspend fun broadcastOutcome(
        exportedCount: Int,
        failedCount: Int,
        failedName: String?,
    ) {
        val resources = applicationContext.resources
        when {
            failedCount == 0 -> broadcastMessages(
                userId = userId,
                message = resources.getQuantityString(
                    I18N.plurals.pending_uploads_export_complete,
                    exportedCount,
                    exportedCount,
                ),
            )
            failedName == null -> broadcastMessages(
                userId = userId,
                message = resources.getQuantityString(
                    I18N.plurals.pending_uploads_export_failed_unnamed,
                    failedCount,
                    failedCount,
                ),
                type = BroadcastMessage.Type.ERROR,
            )
            failedCount == 1 -> broadcastMessages(
                userId = userId,
                message = resources.getString(I18N.string.pending_uploads_export_failed, failedName),
                type = BroadcastMessage.Type.ERROR,
            )
            else -> broadcastMessages(
                userId = userId,
                message = resources.getQuantityString(
                    I18N.plurals.pending_uploads_export_failed_several,
                    failedCount - 1,
                    failedCount - 1,
                    failedName,
                ),
                type = BroadcastMessage.Type.ERROR,
            )
        }
    }

    private suspend fun createDocument(pendingUpload: PendingUpload): Uri =
        withContext(NonCancellable + Dispatchers.IO) {
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(
                destinationUri,
                DocumentsContract.getTreeDocumentId(destinationUri),
            )
            DocumentsContract.createDocument(
                applicationContext.contentResolver,
                parentUri,
                pendingUpload.mimeType,
                pendingUpload.name,
            ) ?: throw FileNotFoundException("Cannot create the document")
        }

    private suspend fun deleteDocumentIfEmpty(uri: Uri) = withContext(Dispatchers.IO) {
        runCatching {
            applicationContext.contentResolver
                .query(uri, arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null)
                ?.use { cursor -> cursor.takeIf { it.moveToFirst() && !it.isNull(0) }?.getLong(0) }
        }.onFailure { error ->
            CoreLogger.d(
                LogTag.PENDING_UPLOAD,
                "Cannot read the export of ${pendingUploadId.logId()} (${error.javaClass.simpleName})",
            )
        }.getOrNull()?.takeIf { size -> size == 0L }?.let { deleteDocument(uri) }
    }

    private suspend fun deleteDocument(uri: Uri) = withContext(Dispatchers.IO) {
        runCatching {
            DocumentsContract.deleteDocument(applicationContext.contentResolver, uri)
        }.onFailure { error ->
            CoreLogger.d(
                LogTag.PENDING_UPLOAD,
                "Cannot delete the export of ${pendingUploadId.logId()} (${error.javaClass.simpleName})",
            )
        }
    }

    companion object {
        const val KEY_USER_ID = "key.userId"
        const val KEY_ID = "key.id"
        const val KEY_NAME = "key.name"
        const val KEY_DESTINATION_URI = "key.destinationUri"
        const val KEY_IS_FOLDER = "key.isFolder"
        const val KEY_IS_LAST = "key.isLast"
        const val KEY_EXPORTED_COUNT = "key.exportedCount"
        const val KEY_FAILED_COUNT = "key.failedCount"
        const val KEY_FAILED_NAME = "key.failedName"

        fun getWorkRequest(
            userId: UserId,
            id: String,
            name: String?,
            destinationUri: String,
            isFolder: Boolean,
            isLast: Boolean,
            tags: List<String> = emptyList(),
        ): OneTimeWorkRequest = OneTimeWorkRequest.Builder(ExportPendingUploadsWorker::class.java)
            .setInputData(
                Data.Builder()
                    .putString(KEY_USER_ID, userId.id)
                    .putString(KEY_ID, id)
                    .putString(KEY_NAME, name)
                    .putString(KEY_DESTINATION_URI, destinationUri)
                    .putBoolean(KEY_IS_FOLDER, isFolder)
                    .putBoolean(KEY_IS_LAST, isLast)
                    .build()
            )
            .addTags(listOf(userId.id, ExportDestinationPermissions.TAG) + tags)
            .build()
    }
}
