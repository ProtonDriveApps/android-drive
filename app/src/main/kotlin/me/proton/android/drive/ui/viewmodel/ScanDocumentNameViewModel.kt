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

package me.proton.android.drive.ui.viewmodel

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.proton.android.drive.document.scanner.domain.entity.ScanResult
import me.proton.android.drive.document.scanner.domain.entity.ScannerOptions
import me.proton.android.drive.document.scanner.domain.extension.fileName
import me.proton.android.drive.document.scanner.domain.usecase.ClearScanResult
import me.proton.android.drive.document.scanner.domain.usecase.GetUnsavedScanResult
import me.proton.android.drive.document.scanner.presentation.entity.ScannerOutputFormat
import me.proton.android.drive.document.scanner.presentation.viewevent.ScanDocumentNameViewEvent
import me.proton.android.drive.document.scanner.presentation.viewstate.ScanDocumentNameViewState
import me.proton.android.drive.extension.getDefaultMessage
import me.proton.android.drive.extension.log
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.log.LogTag.VIEW_MODEL
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.domain.usecase.CreateUuid
import me.proton.core.drive.base.presentation.extension.require
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.drivelink.crypto.domain.usecase.GetDecryptedDriveLink
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.usecase.AddPendingFileFromFile
import me.proton.core.drive.pending.upload.domain.usecase.DeletePendingUploads
import me.proton.core.drive.pending.upload.domain.usecase.UploadPendingFiles
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.util.kotlin.CoreLogger
import java.io.File
import javax.inject.Inject
import me.proton.core.drive.i18n.R as I18N

@HiltViewModel
class ScanDocumentNameViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val appContext: Context,
    private val getDriveLink: GetDecryptedDriveLink,
    private val getUnsavedScanResult: GetUnsavedScanResult,
    private val addPendingFileFromFile: AddPendingFileFromFile,
    private val uploadPendingFiles: UploadPendingFiles,
    private val deletePendingUploads: DeletePendingUploads,
    private val createUuid: CreateUuid,
    private val clearScanResult: ClearScanResult,
    private val broadcastMessages: BroadcastMessages,
    private val configurationProvider: ConfigurationProvider,
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {
    private val folderId: FolderId =
        FolderId(
            shareId = ShareId(userId, savedStateHandle.require(KEY_SHARE_ID)),
            id = savedStateHandle.require(KEY_FOLDER_ID),
        )
    private val scanResultId: Long = savedStateHandle.require(KEY_SCAN_RESULT_ID)
    private val basename: String = savedStateHandle.get<String>(KEY_BASENAME) ?: ""
    private val currentDocumentName = MutableStateFlow(savedStateHandle.get<String>(KEY_DOCUMENT_NAME) ?: basename)
    private val pdfOutputFormat = ScannerOutputFormat(
        outputFormat = ScannerOptions.OutputFormat.PDF,
        title = appContext.getString(I18N.string.scan_document_name_output_format_pdf_title),
        description = appContext.getString(I18N.string.scan_document_name_output_format_pdf_description),
    )
    private val jpegOutputFormat = ScannerOutputFormat(
        outputFormat = ScannerOptions.OutputFormat.JPEG,
        title = appContext.getString(I18N.string.scan_document_name_output_format_jpeg_title),
        description = appContext.getString(I18N.string.scan_document_name_output_format_jpeg_description),
    )
    private val outputFormats: List<ScannerOutputFormat> = listOf(
        pdfOutputFormat, jpegOutputFormat
    )
    private val selected: MutableStateFlow<List<ScannerOutputFormat>> = MutableStateFlow(
        savedStateHandle.get<List<String>>(KEY_SELECTED_OUTPUT_FORMATS)
            ?.let { names -> outputFormats.filter { format -> format.outputFormat.name in names } }
            ?: listOf(pdfOutputFormat)
    )
    val initialViewState = ScanDocumentNameViewState(
        isDoneEnabled = false,
        isScheduleUploadInProgress = false,
        doneButtonLabelResId = I18N.string.common_done_action,
        titleResId = I18N.string.scan_document_name_title,
        name = currentDocumentName,
        selectAllName = true,
        outputFormats = outputFormats,
        selectedOutputFormats = selected.value,
    )
    private val isScheduleUploadInProgress = MutableStateFlow(false)
    private var doneJob: Job? = null
    private val isDoneEnabled = currentDocumentName.map {
        it.isNotEmpty()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val viewState: Flow<ScanDocumentNameViewState> = combine(
        isDoneEnabled,
        isScheduleUploadInProgress,
        currentDocumentName,
        selected,
    ) { isEnabled, isInProgress, documentName, selectedOutputFormats ->
        initialViewState.copy(
            selectAllName = documentName.equals(other = basename, ignoreCase = true),
            isDoneEnabled = isEnabled && selectedOutputFormats.isNotEmpty(),
            isScheduleUploadInProgress = isInProgress,
            selectedOutputFormats = selectedOutputFormats,
        )
    }

    fun viewEvent(
        navigateBack: () -> Unit,
    ): ScanDocumentNameViewEvent = object : ScanDocumentNameViewEvent {
        override val onBackPressed = { onCancel(navigateBack) }
        override val onDone = { onDone(navigateBack) }
        override val onNameChanged = ::onChanged
        override val onScannerOutputFormat = { outputFormat: ScannerOutputFormat -> onToggle(outputFormat) }
    }

    private fun onChanged(name: String) {
        viewModelScope.launch {
            currentDocumentName.value = name
            savedStateHandle[KEY_DOCUMENT_NAME] = name
        }
    }

    private fun onToggle(outputFormat: ScannerOutputFormat) {
        if (outputFormat in selected.value) {
            selected.value -= outputFormat
        } else {
            selected.value += outputFormat
        }
        savedStateHandle[KEY_SELECTED_OUTPUT_FORMATS] =
            ArrayList(selected.value.map { format -> format.outputFormat.name })
    }

    private fun onDone(navigateBack: () -> Unit) {
        if (doneJob?.isActive == true) return
        doneJob = viewModelScope.launch {
            val unstartedIds = mutableSetOf<String>()
            try {
                addAndUpload(unstartedIds, navigateBack)
            } finally {
                withContext(NonCancellable) { deleteUnstartedPendingFiles(unstartedIds) }
            }
        }
    }

    private suspend fun addAndUpload(unstartedIds: MutableSet<String>, navigateBack: () -> Unit) {
        isScheduleUploadInProgress.value = true
        val folder = getDriveLink(userId, folderId)
            .toResult()
            .onFailure { error ->
                error.showOnDoneError()
                return
            }
            .getOrThrow()
        val scanResult = getUnsavedScanResult(userId, scanResultId)
            .onFailure { error ->
                error.showOnDoneError()
                return
            }
            .getOrThrow()
        val ids = mutableListOf<String>()
        val failures = scanResult.outputFiles(basename = currentDocumentName.value).mapNotNull { (file, name) ->
            val id = createUuid().toString()
            unstartedIds += id
            addPendingFileFromFile(
                userId = userId,
                file = file,
                name = name,
                origin = PendingUpload.Origin.SCAN,
                destination = folderId,
                id = id
            ).fold(
                onSuccess = {
                    ids += id
                    null
                },
                onFailure = { error ->
                    unstartedIds -= id
                    name to error
                }
            )
        }
        failures.forEach { (name, error) -> error.showAddError(name) }
        if (ids.isNotEmpty()) {
            unstartedIds.clear()
            uploadPendingFiles(
                folder = folder,
                ids = ids,
                priority = UploadFileLink.USER_PRIORITY,
                background = true
            ).onFailure { error ->
                error.showOnDoneError()
            }
        }
        if (failures.isNotEmpty()) {
            isScheduleUploadInProgress.value = false
            return
        }
        clearScanResult(userId, scanResult.id).onFailure { error ->
            error.log(VIEW_MODEL, "Failed to clear scan result")
        }
        navigateBack()
    }

    private fun ScanResult.outputFiles(basename: String): List<Pair<File, String>> {
        val documentFiles = if (pdfOutputFormat in selected.value) {
            listOfNotNull(document?.let { document -> document.file to document.fileName(basename) })
        } else {
            emptyList()
        }
        val pageFiles = if (jpegOutputFormat in selected.value) {
            pages.map { page -> page.file to page.fileName(basename) }
        } else {
            emptyList()
        }
        return documentFiles + pageFiles
    }

    private suspend fun deleteUnstartedPendingFiles(ids: Set<String>) {
        if (ids.isEmpty()) return
        deletePendingUploads(userId, ids).onFailure { error ->
            CoreLogger.w(VIEW_MODEL, "Failed to delete ${ids.size} pending files: ${error.javaClass.simpleName}")
        }
    }

    private fun onCancel(navigateBack: () -> Unit) {
        viewModelScope.launch {
            doneJob?.cancelAndJoin()
            clearScanResult(userId, scanResultId).onFailure { error ->
                error.log(VIEW_MODEL, "Failed clearing scan result $scanResultId")
            }
            navigateBack()
        }
    }

    private fun Throwable.showAddError(name: String) {
        CoreLogger.w(VIEW_MODEL, "Failed to add a scan output: ${javaClass.simpleName}")
        broadcastMessages(
            userId = userId,
            message = appContext.getString(
                I18N.string.files_upload_failure_with_description,
                name,
                getDefaultMessage(
                    context = appContext,
                    useExceptionMessage = configurationProvider.useExceptionMessage
                )
            ),
            type = BroadcastMessage.Type.ERROR
        )
    }

    private fun Throwable.showOnDoneError(
        message: String = getDefaultMessage(
            context = appContext,
            useExceptionMessage = configurationProvider.useExceptionMessage,
        )
    ) {
        log(tag = VIEW_MODEL, message = message)
        isScheduleUploadInProgress.value = false
        broadcastMessages(
            userId = userId,
            message = message,
            type = BroadcastMessage.Type.ERROR,
        )
    }

    companion object {
        const val KEY_SHARE_ID = "shareId"
        const val KEY_FOLDER_ID = "folderId"
        const val KEY_BASENAME = "basename"
        const val KEY_SCAN_RESULT_ID = "scanResultId"
        private const val KEY_DOCUMENT_NAME = "documentName"
        private const val KEY_SELECTED_OUTPUT_FORMATS = "selectedOutputFormats"
    }
}
