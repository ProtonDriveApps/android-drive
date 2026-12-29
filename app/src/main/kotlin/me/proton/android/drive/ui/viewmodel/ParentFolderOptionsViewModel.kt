/*
 * Copyright (c) 2023-2024 Proton AG.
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
import android.net.Uri
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted.Companion.Eagerly
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.proton.android.drive.document.scanner.domain.usecase.CollectDocumentScannerResult
import me.proton.android.drive.document.scanner.domain.usecase.IsScannerAvailable
import me.proton.android.drive.extension.getDefaultMessage
import me.proton.android.drive.extension.log
import me.proton.android.drive.ui.options.Option
import me.proton.android.drive.ui.options.filter
import me.proton.android.drive.ui.options.filterProtonSheets
import me.proton.android.drive.usecase.CreateNewDocument
import me.proton.android.drive.usecase.GetUriForFile
import me.proton.android.drive.usecase.NotifyActivityNotFound
import me.proton.core.domain.arch.mapSuccessValueOrNull
import me.proton.core.drive.audio.recording.domain.usecase.IsAudioRecordingAvailable
import me.proton.core.drive.base.data.datastore.GetUserDataStore
import me.proton.core.drive.base.domain.coroutines.ApplicationScope
import me.proton.core.drive.base.domain.entity.Permissions
import me.proton.core.drive.base.domain.extension.combine
import me.proton.core.drive.base.domain.extension.mapWithPrevious
import me.proton.core.drive.base.domain.log.LogTag.VIEW_MODEL
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.presentation.component.RunAction
import me.proton.core.drive.base.presentation.extension.require
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.document.base.domain.entity.DocumentType
import me.proton.core.drive.drivelink.crypto.domain.usecase.GetDecryptedDriveLink
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.upload.domain.usecase.UploadFiles
import me.proton.core.drive.drivelink.upload.domain.usecase.UploadFolder
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlag
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlag.State.NOT_FOUND
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId
import me.proton.core.drive.feature.flag.domain.extension.off
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlagFlow
import me.proton.core.drive.files.presentation.entry.FileOptionEntry
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.linkupload.domain.entity.UploadFileDescription
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.usecase.AbandonPendingFile
import me.proton.core.drive.pending.upload.domain.usecase.AdoptLegacyCopy
import me.proton.core.drive.pending.upload.domain.usecase.CompletePendingFile
import me.proton.core.drive.pending.upload.domain.usecase.CreatePendingFile
import me.proton.core.drive.pending.upload.domain.usecase.DeleteLegacyCopy
import me.proton.core.drive.pending.upload.domain.usecase.GetIncomingPendingFile
import me.proton.core.drive.pending.upload.domain.usecase.UploadPendingFiles
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.drive.upload.domain.exception.NotEnoughSpaceException
import me.proton.core.util.kotlin.CoreLogger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import me.proton.core.drive.i18n.R as I18N

@HiltViewModel
class ParentFolderOptionsViewModel @Inject constructor(
    @ApplicationScope private val applicationScope: CoroutineScope,
    getDriveLink: GetDecryptedDriveLink,
    getFeatureFlagFlow: GetFeatureFlagFlow,
    private val savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val appContext: Context,
    private val uploadFiles: UploadFiles,
    private val uploadFolder: UploadFolder,
    private val createPendingFile: CreatePendingFile,
    private val getIncomingPendingFile: GetIncomingPendingFile,
    private val completePendingFile: CompletePendingFile,
    private val abandonPendingFile: AbandonPendingFile,
    private val uploadPendingFiles: UploadPendingFiles,
    private val adoptLegacyCopy: AdoptLegacyCopy,
    private val deleteLegacyCopy: DeleteLegacyCopy,
    private val getUriForFile: GetUriForFile,
    private val notifyActivityNotFound: NotifyActivityNotFound,
    private val createNewDocument: CreateNewDocument,
    private val broadcastMessages: BroadcastMessages,
    private val configurationProvider: ConfigurationProvider,
    private val getUserDataStore: GetUserDataStore,
    private val collectDocumentScannerResult: CollectDocumentScannerResult,
    private val isScannerAvailable: IsScannerAvailable,
    private val isAudioRecordingAvailable: IsAudioRecordingAvailable
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {
    private val simpleDateFormat: SimpleDateFormat by lazy { SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US) }
    private val now: String get() = simpleDateFormat.format(Date())
    private var pendingPhotoId: String? = savedStateHandle.get<String>(KEY_PENDING_PHOTO_ID)
    private val folderId = FolderId(
        shareId = ShareId(userId, savedStateHandle.require(KEY_SHARE_ID)),
        id = savedStateHandle.require(KEY_FOLDER_ID)
    )
    private var dismiss: (() -> Unit)? = null
    val driveLink: StateFlow<DriveLink.Folder?> = getDriveLink(userId, folderId = folderId)
        .mapSuccessValueOrNull()
        .mapWithPrevious { previous, new ->
            if (previous != null && new == null) {
                dismiss?.invoke()
            }
            new
        }
        .stateIn(viewModelScope, Eagerly, null)
    private val sheetsKillSwitch = getFeatureFlagFlow(FeatureFlagId.docsSheetsDisabled(userId))
        .stateIn(viewModelScope, Eagerly, FeatureFlag(FeatureFlagId.docsSheetsDisabled(userId), NOT_FOUND))
    private val sheetsFeatureFlag = getFeatureFlagFlow(FeatureFlagId.docsSheetsEnabled(userId))
        .stateIn(viewModelScope, Eagerly, FeatureFlag(FeatureFlagId.docsSheetsEnabled(userId), NOT_FOUND))
    private val createSheetOnMobileFeatureFlag = getFeatureFlagFlow(FeatureFlagId.docsCreateNewSheetOnMobileEnabled(userId))
        .stateIn(viewModelScope, Eagerly, FeatureFlag(FeatureFlagId.docsCreateNewSheetOnMobileEnabled(userId), NOT_FOUND))
    private val audioRecordingFeatureFlag = getFeatureFlagFlow(FeatureFlagId.driveAndroidAudioRecording(userId))
        .stateIn(viewModelScope, Eagerly, FeatureFlag(FeatureFlagId.driveAndroidAudioRecording(userId), NOT_FOUND))
    private val scanDocumentNotificationDotViewModel = ScanDocumentNotificationDotViewModel(
        userId = userId,
        getUserDataStore = getUserDataStore,
        isScannerAvailable = isScannerAvailable,
    )

    fun entries(
        runAction: RunAction,
        navigateToCreateFolder: (folderId: FolderId) -> Unit,
        navigateToPreview: (FileId) -> Unit,
        showFilePicker: (() -> Unit) -> Unit,
        takeAPhoto: (Uri, () -> Unit) -> Unit,
        showFolderPicker: (() -> Unit) -> Unit,
        scanDocument: (() -> Unit) -> Unit,
        recordAudio: () -> Unit,
        dismiss: () -> Unit,
    ): Flow<List<FileOptionEntry<DriveLink.Folder>>> = combine(
        driveLink.filterNotNull(),
        sheetsKillSwitch,
        sheetsFeatureFlag,
        createSheetOnMobileFeatureFlag,
        scanDocumentNotificationDotViewModel.notificationDotRequested,
        isScannerAvailable(userId),
        audioRecordingFeatureFlag
    ) { folder, _, _, _, scanDocumentNotificationDotRequested, isScannerAvailable, audioRecordingFlag ->
        options
            .filter(folder)
            .filterProtonSheets(isProtonSheetsEnabled)
            .filterScanDocument(isScannerAvailable)
            .filterRecordAudio(
                isRecordAudioEnabled = audioRecordingFlag.on &&
                    isAudioRecordingAvailable() &&
                    (folder.sharePermissions ?: Permissions.owner).canWrite
            )
            .map { option ->
                when (option) {
                    is Option.CreateDocument -> option.build(
                        runAction = runAction,
                    ) { folderId ->
                        onCreateDocument(folderId, DocumentType.Document, navigateToPreview)
                    }
                    is Option.CreateFolder -> option.build(runAction, navigateToCreateFolder)
                    is Option.CreateSpreadsheet -> option.build(
                        runAction = runAction,
                    ) { folderId ->
                        onCreateDocument(folderId, DocumentType.Spreadsheet, navigateToPreview)
                    }
                    is Option.TakeAPhoto -> option.build { onTakeAPhoto(takeAPhoto) }
                    is Option.UploadFile -> option.build {
                        showFilePicker { handleActivityNotFound(I18N.string.operation_open_document) }
                    }
                    is Option.UploadFolder -> option.build {
                        showFolderPicker { handleActivityNotFound(I18N.string.operation_open_document) }
                    }
                    is Option.ScanDocument -> option.build(
                        notificationDotVisible = scanDocumentNotificationDotRequested
                    ) {
                        scanDocument { handleActivityNotFound(I18N.string.operation_scan_document) }.also {
                            viewModelScope.launch {
                                getUserDataStore(folderId.userId)
                                    .edit { preferences ->
                                        preferences[GetUserDataStore.Keys.scanDocumentActionInvoked] =
                                            true
                                    }
                            }
                        }
                    }
                    is Option.RecordAudio -> option.build { recordAudio() }
                    else -> throw IllegalStateException(
                        "Option ${option.javaClass.simpleName} is not found. Did you forget to add it?"
                    )
                }
            }.also {
                this.dismiss = dismiss
            }
    }

    fun onAddFileResult(uriStrings: List<String>, navigateToStorageFull: () -> Unit, dismiss: () -> Unit) {
        viewModelScope.launch {
            driveLink.value?.let { folder ->
                uploadFiles(
                    folder = folder,
                    uploadFileDescriptions = uriStrings.map { uri -> UploadFileDescription(uri) },
                    priority = UploadFileLink.USER_PRIORITY,
                ).onFailure { error ->
                    error.log(VIEW_MODEL, "Upload files failed in ${folder.id.id}")
                    if (error is NotEnoughSpaceException) {
                        navigateToStorageFull()
                        return@launch
                    }
                }
            }
            dismiss()
        }
    }

    fun onAddFolderResult(uriString: String, dismiss: () -> Unit) {
        viewModelScope.launch {
            driveLink.value?.let { folder ->
                uploadFolder(
                    folderId = folder.id,
                    uriString = uriString,
                    shouldBroadcastMessage = true,
                ).onFailure { error ->
                    error.log(VIEW_MODEL, "Upload folder failed in ${folder.id.id}")
                }
            }
            dismiss()
        }
    }

    fun onCameraResult(isTaken: Boolean, navigateToStorageFull: () -> Unit, dismiss: () -> Unit) {
        viewModelScope.launch {
            val id = pendingPhotoId
            updatePendingPhotoId(null)
            when {
                id == null -> if (!onLegacyCameraResult(isTaken, navigateToStorageFull)) return@launch
                isTaken -> if (!uploadPhoto(id, navigateToStorageFull)) return@launch
                else -> abandonPhoto(id)
            }
            dismiss()
        }
    }

    private suspend fun uploadPhoto(id: String, navigateToStorageFull: () -> Unit): Boolean {
        completePendingFile(userId, id).onFailure { error ->
            CoreLogger.w(VIEW_MODEL, "Failed to complete the photo: ${error.javaClass.simpleName}")
            broadcastMessages(
                userId = userId,
                message = error.getDefaultMessage(appContext, configurationProvider.useExceptionMessage),
                type = BroadcastMessage.Type.ERROR
            )
            return true
        }
        return uploadPendingPhoto(id, navigateToStorageFull)
    }

    private suspend fun onLegacyCameraResult(isTaken: Boolean, navigateToStorageFull: () -> Unit): Boolean {
        val uriString = savedStateHandle.remove<String>(KEY_URI)
        when {
            uriString == null -> CoreLogger.w(VIEW_MODEL, "Camera result without a pending photo")
            isTaken -> return uploadLegacyPhoto(uriString, navigateToStorageFull)
            else -> deleteLegacyCopy(userId, uriString).onFailure { error ->
                CoreLogger.w(VIEW_MODEL, "Failed to delete the photo: ${error.javaClass.simpleName}")
            }
        }
        return true
    }

    private suspend fun uploadLegacyPhoto(uriString: String, navigateToStorageFull: () -> Unit): Boolean {
        val pendingUpload = adoptLegacyCopy(
            userId = userId,
            uriString = uriString,
            name = null,
            destination = folderId,
            origin = PendingUpload.Origin.CAMERA
        ).getOrElse { error ->
            CoreLogger.w(VIEW_MODEL, "Failed to keep the photo: ${error.javaClass.simpleName}")
            broadcastMessages(
                userId = userId,
                message = error.getDefaultMessage(appContext, configurationProvider.useExceptionMessage),
                type = BroadcastMessage.Type.ERROR
            )
            return true
        }
        if (pendingUpload == null) {
            CoreLogger.w(VIEW_MODEL, "Camera result without a photo file")
            return true
        }
        return uploadPendingPhoto(pendingUpload.id, navigateToStorageFull)
    }

    private suspend fun uploadPendingPhoto(id: String, navigateToStorageFull: () -> Unit): Boolean {
        uploadPendingFiles(
            folder = driveLink.filterNotNull().first(),
            ids = listOf(id),
            priority = UploadFileLink.USER_PRIORITY
        ).onFailure { error ->
            CoreLogger.w(VIEW_MODEL, "Failed to upload the photo: ${error.javaClass.simpleName}")
            if (error is NotEnoughSpaceException) {
                navigateToStorageFull()
                return false
            }
        }
        return true
    }

    private suspend fun abandonPhoto(id: String) {
        abandonPendingFile(userId, id).onFailure { error ->
            CoreLogger.w(VIEW_MODEL, "Failed to abandon the photo: ${error.javaClass.simpleName}")
        }
    }

    fun onScanDocumentResult(
        result: GmsDocumentScanningResult?,
        navigateToScanDocumentName: (FolderId, Long, String) -> Unit,
        dismiss: () -> Unit,
    ) = viewModelScope.launch {
        if (result == null) return@launch
        collectDocumentScannerResult(
            userId = userId,
            pdfUri = result.pdf?.uri,
            pageUris = result.pages?.map { page -> page.imageUri } ?: emptyList(),
        )
            .onFailure { error ->
                error.log(VIEW_MODEL, "Collection of document scanner result failed")
                broadcastMessages(
                    userId = userId,
                    message = error.getDefaultMessage(
                        context = appContext,
                        useExceptionMessage = configurationProvider.useExceptionMessage,
                    ),
                    type = BroadcastMessage.Type.ERROR,
                )
            }
            .onSuccess { scanResult ->
                navigateToScanDocumentName(folderId, scanResult.id, scanResult.basename)
            }
        dismiss()
    }

    fun onScanDocumentError(error: Throwable) {
        error.log(VIEW_MODEL, "Scan document error occurred")
        broadcastMessages(
            userId = userId,
            message = error.getDefaultMessage(
                context = appContext,
                useExceptionMessage = configurationProvider.useExceptionMessage,
            ),
            type = BroadcastMessage.Type.ERROR,
        )
    }

    fun onRecordAudio(
        isMicrophonePermissionGranted: Boolean,
        requestMicrophonePermission: () -> Unit,
        navigateToRecordAudio: (FolderId) -> Unit
    ) {
        if (isMicrophonePermissionGranted) {
            navigateToRecordAudio(folderId)
        } else {
            requestMicrophonePermission()
        }
    }

    fun onMicrophonePermissionResult(isGranted: Boolean, navigateToRecordAudio: (FolderId) -> Unit) {
        if (isGranted) {
            navigateToRecordAudio(folderId)
        } else {
            broadcastMessages(
                userId = userId,
                message = appContext.getString(I18N.string.error_microphone_permission),
                type = BroadcastMessage.Type.ERROR
            )
        }
    }

    fun onCameraPermissionResult(isGranted: Boolean) {
        viewModelScope.launch {
            pendingPhotoId?.let { id ->
                updatePendingPhotoId(null)
                abandonPhoto(id)
            }
        }
        if (!isGranted) {
            broadcastMessages(
                userId = userId,
                message = appContext.getString(I18N.string.error_camera_permission),
                type = BroadcastMessage.Type.ERROR
            )
        }
    }

    private fun onTakeAPhoto(takeAPhoto: (Uri, () -> Unit) -> Unit) {
        viewModelScope.launch {
            val pendingUpload = createPendingFile(
                userId = userId,
                name = "IMG_$now.jpg",
                mimeType = PHOTO_MIME_TYPE,
                origin = PendingUpload.Origin.CAMERA,
                destination = folderId
            ).getOrElse { error ->
                CoreLogger.w(VIEW_MODEL, "Failed to create the photo: ${error.javaClass.simpleName}")
                broadcastMessages(
                    userId = userId,
                    message = error.getDefaultMessage(appContext, configurationProvider.useExceptionMessage),
                    type = BroadcastMessage.Type.ERROR
                )
                return@launch
            }
            updatePendingPhotoId(pendingUpload.id)
            val incoming = getIncomingPendingFile(pendingUpload)
            withContext(Dispatchers.IO) { getUriForFile(incoming) }
                .onFailure { error ->
                    CoreLogger.w(VIEW_MODEL, "Failed to get Uri for the photo: ${error.javaClass.simpleName}")
                    updatePendingPhotoId(null)
                    abandonPhoto(pendingUpload.id)
                }
                .onSuccess { uri ->
                    takeAPhoto(uri) {
                        updatePendingPhotoId(null)
                        viewModelScope.launch { abandonPhoto(pendingUpload.id) }
                        handleActivityNotFound(I18N.string.operation_take_picture)
                    }
                }
        }
    }

    private fun updatePendingPhotoId(id: String?) {
        pendingPhotoId = id
        savedStateHandle[KEY_PENDING_PHOTO_ID] = id
    }

    private fun handleActivityNotFound(@StringRes operation: Int) {
        dismiss?.invoke()
        notifyActivityNotFound(folderId.userId, operation)
    }

    private fun onCreateDocument(
        folderId: FolderId,
        documentType: DocumentType,
        navigateToPreview: (FileId) -> Unit,
    ) = applicationScope.launch {
        createNewDocument(folderId, documentType)
            .onSuccess { fileId ->
                navigateToPreview(fileId)
            }
            .onFailure { error ->
                error.log(VIEW_MODEL, "Failed to create new document $documentType in ${folderId.id}")
                broadcastMessages(
                    userId = userId,
                    message = error.getDefaultMessage(appContext, configurationProvider.useExceptionMessage),
                    type = BroadcastMessage.Type.ERROR,
                )
            }
    }

    private val isProtonSheetsEnabled: Boolean get() =
        sheetsFeatureFlag.value.on && createSheetOnMobileFeatureFlag.value.on && sheetsKillSwitch.value.off

    private fun Iterable<Option>.filterScanDocument(isScanDocumentEnabled: Boolean): List<Option> =
        filter { option ->
            when (option) {
                is Option.ScanDocument -> isScanDocumentEnabled
                else -> true
            }
        }

    private fun Iterable<Option>.filterRecordAudio(isRecordAudioEnabled: Boolean): List<Option> = filter { option ->
        when (option) {
            is Option.RecordAudio -> isRecordAudioEnabled
            else -> true
        }
    }

    companion object {
        const val KEY_SHARE_ID = "shareId"
        const val KEY_FOLDER_ID = "folderId"
        const val KEY_URI = "key.uri"
        const val KEY_PENDING_PHOTO_ID = "key.pendingPhotoId"
        private const val PHOTO_MIME_TYPE = "image/jpeg"

        private val options = setOf(
            Option.UploadFile,
            Option.UploadFolder,
            Option.TakeAPhoto,
            Option.CreateFolder,
            Option.CreateDocument,
            Option.CreateSpreadsheet,
            Option.ScanDocument,
            Option.RecordAudio
        )
    }
}
