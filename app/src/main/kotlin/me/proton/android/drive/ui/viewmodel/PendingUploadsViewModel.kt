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
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.proton.android.drive.extension.getDefaultMessage
import me.proton.android.drive.extension.log
import me.proton.android.drive.lock.domain.manager.AppLockManager
import me.proton.android.drive.ui.effect.PendingUploadsEffect
import me.proton.android.drive.usecase.NotifyActivityNotFound
import me.proton.core.domain.arch.mapSuccessValueOrNull
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.base.domain.entity.toFileTypeCategory
import me.proton.core.drive.base.domain.extension.combine
import me.proton.core.drive.base.domain.log.LogTag.VIEW_MODEL
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.presentation.extension.asHumanReadableString
import me.proton.core.drive.base.presentation.extension.iconResId
import me.proton.core.drive.base.presentation.extension.quantityString
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.drivelink.crypto.domain.usecase.GetDecryptedDriveLink
import me.proton.core.drive.drivelink.domain.extension.isNameEncrypted
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.pending.upload.domain.entity.PendingUploadExportDestination
import me.proton.core.drive.pending.upload.domain.entity.PendingUploadState
import me.proton.core.drive.pending.upload.domain.entity.PendingUploadWithState
import me.proton.core.drive.pending.upload.domain.exception.ExportStillRunningException
import me.proton.core.drive.pending.upload.domain.usecase.DeletePendingUploads
import me.proton.core.drive.pending.upload.domain.usecase.ExportPendingUploads
import me.proton.core.drive.pending.upload.domain.usecase.GetPendingUploads
import me.proton.core.drive.pending.upload.domain.usecase.UploadPendingFilesAgain
import me.proton.core.drive.pending.upload.presentation.viewevent.PendingUploadsViewEvent
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadItem
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadItemOptions
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadItemState
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadsAction
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadsError
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadsViewState
import me.proton.core.drive.upload.domain.exception.NotEnoughSpaceException
import javax.inject.Inject
import me.proton.core.drive.i18n.R as I18N

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("StaticFieldLeak")
class PendingUploadsViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val savedStateHandle: SavedStateHandle,
    getPendingUploads: GetPendingUploads,
    private val getDecryptedDriveLink: GetDecryptedDriveLink,
    private val deletePendingUploads: DeletePendingUploads,
    private val uploadPendingFilesAgain: UploadPendingFilesAgain,
    private val exportPendingUploads: ExportPendingUploads,
    private val notifyActivityNotFound: NotifyActivityNotFound,
    private val configurationProvider: ConfigurationProvider,
    private val appLockManager: AppLockManager
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {

    private val selected = MutableStateFlow<Set<String>>(emptySet())
    private val pendingDeletion = MutableStateFlow<Set<String>?>(null)
    private val isUploading = MutableStateFlow(false)
    private val optionsId = MutableStateFlow<String?>(null)
    private var uploadFailureAfterPicker: Throwable? = null
    private var isDestinationPickerOpened = false
    private val _effect = Channel<PendingUploadsEffect>(Channel.BUFFERED, onUndeliveredElement = ::onUndelivered)
    val effect: Flow<PendingUploadsEffect> = _effect.receiveAsFlow()

    private val retry = MutableStateFlow(0)
    private val pendingUploads: StateFlow<Result<List<PendingUploadWithState>>?> = retry
        .flatMapLatest {
            getPendingUploads(userId)
                .map { pendingUploads -> Result.success(pendingUploads) }
                .catch { error ->
                    error.log(VIEW_MODEL, "Cannot get pending uploads")
                    emit(Result.failure(error))
                }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val currentIds: Set<String>
        get() = pendingUploads.value?.getOrNull().orEmpty().ids

    private val List<PendingUploadWithState>.ids: Set<String>
        get() = map { pendingUpload -> pendingUpload.pendingUpload.id }.toSet()

    init {
        pendingUploads
            .filterNotNull()
            .onEach { result ->
                val ids = result.getOrNull().orEmpty().ids
                optionsId.update { id -> id?.takeIf { id in ids } }
            }
            .launchIn(viewModelScope)
    }

    private val destinationNames: Flow<Map<FolderId, String>> = pendingUploads
        .mapNotNull { result -> result?.getOrNull() }
        .map { pendingUploads ->
            pendingUploads.mapNotNull { pendingUpload -> pendingUpload.pendingUpload.destination }.toSet()
        }
        .distinctUntilChanged()
        .flatMapLatest { folderIds -> folderIds.names() }

    private val title = appContext.getString(I18N.string.pending_uploads_title)

    val initialViewState = PendingUploadsViewState(
        title = title,
        isInSelectionMode = false,
        isLoading = true,
        items = emptyList(),
        actions = emptyList(),
        deleteConfirmationCount = null
    )

    val viewState: Flow<PendingUploadsViewState> = combine(
        pendingUploads.filterNotNull(),
        destinationNames.onStart { emit(emptyMap()) },
        selected,
        pendingDeletion,
        isUploading,
        optionsId,
        appLockManager.locked
    ) { result, destinationNames, selected, pendingDeletion, isUploading, optionsId, isLocked ->
        val pendingUploads = result.getOrNull().orEmpty()
        val selectedIds = selected intersect pendingUploads.ids
        val items = pendingUploads.map { pendingUpload ->
            pendingUpload.toItem(
                destinationNames = destinationNames,
                isSelected = pendingUpload.pendingUpload.id in selectedIds
            )
        }
        PendingUploadsViewState(
            title = if (selectedIds.isEmpty()) {
                title
            } else {
                appContext.quantityString(I18N.plurals.common_selected, selectedIds.size)
            },
            isInSelectionMode = selectedIds.isNotEmpty(),
            isLoading = false,
            items = items,
            actions = if (selectedIds.isEmpty()) {
                emptyList()
            } else {
                pendingUploads.withIds(selectedIds).actions(isUploading)
            },
            deleteConfirmationCount = pendingDeletion?.size?.takeIf { !isLocked },
            error = result.exceptionOrNull()?.let { error ->
                PendingUploadsError(
                    message = error.getDefaultMessage(appContext, configurationProvider.useExceptionMessage),
                    actionResId = I18N.string.common_retry_action
                )
            },
            options = pendingUploads.indexOfFirst { pendingUpload -> pendingUpload.pendingUpload.id == optionsId }
                .takeIf { index -> index >= 0 && !isLocked }
                ?.let { index ->
                    PendingUploadItemOptions(
                        item = items[index],
                        actions = listOf(pendingUploads[index]).actions(isUploading)
                    )
                }
        )
    }

    fun viewEvent(navigateBack: () -> Unit): PendingUploadsViewEvent = object : PendingUploadsViewEvent {
        override val onTopAppBarNavigation = { onTopAppBarNavigation(navigateBack) }
        override val onItem = this@PendingUploadsViewModel::onItem
        override val onSelectAll = this@PendingUploadsViewModel::onSelectAll
        override val onAction = { action: PendingUploadsAction -> onAction(action, selected.value) }
        override val onConfirmDelete = this@PendingUploadsViewModel::onConfirmDelete
        override val onDismissDelete = this@PendingUploadsViewModel::onDismissDelete
        override val onRetry = this@PendingUploadsViewModel::onRetry
        override val onMoreOptions = { id: String -> optionsId.value = id }
        override val onOptionsAction = this@PendingUploadsViewModel::onOptionsAction
        override val onDismissOptions = { optionsId.value = null }
    }

    private fun onTopAppBarNavigation(navigateBack: () -> Unit) {
        if ((selected.value intersect currentIds).isNotEmpty()) {
            selected.value = emptySet()
        } else {
            navigateBack()
        }
    }

    private fun onItem(id: String) {
        selected.update { ids -> if (id in ids) ids - id else ids + id }
    }

    private fun onSelectAll() {
        selected.value = currentIds
    }

    private fun onOptionsAction(action: PendingUploadsAction) {
        if (appLockManager.locked.value) return
        val id = optionsId.value ?: return
        optionsId.value = null
        onAction(action, setOf(id))
    }

    private fun onAction(action: PendingUploadsAction, ids: Set<String>) {
        when (action) {
            PendingUploadsAction.UPLOAD -> onUpload(ids)
            PendingUploadsAction.EXPORT -> onExport(ids)
            PendingUploadsAction.DELETE -> {
                val existingIds = ids intersect currentIds
                if (existingIds.isNotEmpty()) {
                    pendingDeletion.value = existingIds
                }
            }
        }
    }

    private fun onUpload(ids: Set<String>) {
        val pendingUploads = pendingUploads.value?.getOrNull().orEmpty().withIds(ids)
        val isLive = pendingUploads.any { pendingUpload -> pendingUpload.isLive }
        if (isUploading.value || pendingUploads.isEmpty() || isLive) return
        upload {
            uploadPendingFilesAgain(userId, pendingUploads.ids)
                .onSuccess { result ->
                    selected.update { selectedIds -> selectedIds - result.started }
                    result.error?.log(VIEW_MODEL, UPLOAD_FAILED)
                    if (result.withoutDestination.isEmpty()) {
                        result.error?.let { error -> showUploadFailure(error) }
                    } else {
                        uploadFailureAfterPicker = result.error
                        isDestinationPickerOpened = false
                        _effect.send(PendingUploadsEffect.NavigateToDestinationPicker(result.withoutDestination))
                    }
                }
                .onFailure { error -> onUploadFailed(error) }
        }
    }

    fun onDestinationPickerOpened() {
        isDestinationPickerOpened = true
    }

    private fun onUndelivered(effect: PendingUploadsEffect) {
        if (effect is PendingUploadsEffect.NavigateToDestinationPicker) {
            _effect.trySend(effect)
        }
    }

    fun onDestinationPicked(folderId: FolderId, ids: Set<String>) {
        if (isUploading.value) return
        val failureBeforePicker = uploadFailureAfterPicker
        uploadFailureAfterPicker = null
        upload {
            uploadPendingFilesAgain(folderId, ids)
                .onSuccess {
                    selected.update { selectedIds -> selectedIds - ids }
                    failureBeforePicker?.let { error -> showUploadFailure(error) }
                }
                .onFailure { error -> onUploadFailed(error, failureBeforePicker) }
        }
    }

    private fun upload(block: suspend () -> Unit) {
        isUploading.value = true
        viewModelScope.launch {
            try {
                block()
            } finally {
                isUploading.value = false
            }
        }
    }

    fun onShown() {
        if (!isDestinationPickerOpened) return
        isDestinationPickerOpened = false
        val error = uploadFailureAfterPicker ?: return
        uploadFailureAfterPicker = null
        viewModelScope.launch { showUploadFailure(error) }
    }

    private suspend fun onUploadFailed(error: Throwable, failureBeforePicker: Throwable? = null) {
        error.log(VIEW_MODEL, UPLOAD_FAILED)
        showUploadFailure(failureBeforePicker.takeIf { failure -> failure is NotEnoughSpaceException } ?: error)
    }

    private suspend fun showUploadFailure(error: Throwable) {
        if (error is NotEnoughSpaceException) {
            _effect.send(PendingUploadsEffect.NavigateToStorageFull)
        } else {
            showError(error)
        }
    }

    private fun onExport(ids: Set<String>) {
        val pendingUploads = pendingUploads.value?.getOrNull().orEmpty().withIds(ids)
            .map { pendingUpload -> pendingUpload.pendingUpload }
        if (pendingUploads.isEmpty()) return
        savedStateHandle[EXPORT_IDS] = ArrayList(pendingUploads.map { pendingUpload -> pendingUpload.id })
        viewModelScope.launch {
            _effect.send(
                pendingUploads.singleOrNull()?.let { pendingUpload ->
                    PendingUploadsEffect.ExportFile(name = pendingUpload.name, mimeType = pendingUpload.mimeType)
                } ?: PendingUploadsEffect.ExportFiles
            )
        }
    }

    fun onExportDocument(uri: Uri?) {
        onExportDestination(uri?.let { PendingUploadExportDestination.Document(uri.toString()) })
    }

    fun onExportFolder(uri: Uri?) {
        onExportDestination(uri?.let { PendingUploadExportDestination.Folder(uri.toString()) })
    }

    fun onExportPickerNotFound(@StringRes operation: Int) {
        savedStateHandle.remove<ArrayList<String>>(EXPORT_IDS)
        notifyActivityNotFound(userId, operation)
    }

    private fun onExportDestination(destination: PendingUploadExportDestination?) {
        val ids = savedStateHandle.remove<ArrayList<String>>(EXPORT_IDS)?.toSet()
        if (destination == null || ids.isNullOrEmpty()) return
        viewModelScope.launch {
            exportPendingUploads(userId, ids, destination)
                .onSuccess {
                    selected.update { selectedIds -> selectedIds - ids }
                }
                .onFailure { error ->
                    error.log(VIEW_MODEL, "Cannot export pending files")
                    if (error is ExportStillRunningException) {
                        _effect.send(
                            PendingUploadsEffect.ShowError(
                                appContext.getString(I18N.string.pending_uploads_export_still_running)
                            )
                        )
                    } else {
                        showError(error)
                    }
                }
        }
    }

    private fun onConfirmDelete() {
        if (appLockManager.locked.value) return
        val ids = pendingDeletion.value ?: return
        pendingDeletion.value = null
        viewModelScope.launch {
            deletePendingUploads(userId, ids)
                .onSuccess {
                    selected.update { selectedIds -> selectedIds - ids }
                }
                .onFailure { error ->
                    error.log(VIEW_MODEL, "Cannot delete pending uploads")
                    showError(error)
                }
        }
    }

    private fun onDismissDelete() {
        pendingDeletion.value = null
    }

    private fun onRetry() {
        retry.update { attempt -> attempt + 1 }
    }

    private suspend fun showError(error: Throwable) {
        _effect.send(
            PendingUploadsEffect.ShowError(
                error.getDefaultMessage(appContext, configurationProvider.useExceptionMessage)
            )
        )
    }

    private fun Set<FolderId>.names(): Flow<Map<FolderId, String>> = if (isEmpty()) {
        flowOf(emptyMap())
    } else {
        combine(
            map { folderId ->
                getDecryptedDriveLink(userId, folderId, failOnDecryptionError = false)
                    .mapSuccessValueOrNull()
                    .map { folder -> folder?.takeUnless { it.isNameEncrypted }?.name }
                    .catch { error ->
                        error.log(VIEW_MODEL, "Cannot get pending upload destination")
                        emit(null)
                    }
                    .onStart { emit(null) }
                    .map { name -> folderId to name }
            }
        ) { names ->
            names.mapNotNull { (folderId, name) -> name?.let { folderId to name } }.toMap()
        }
    }

    private fun PendingUploadWithState.toItem(destinationNames: Map<FolderId, String>, isSelected: Boolean) =
        PendingUploadItem(
            id = pendingUpload.id,
            name = pendingUpload.name,
            iconResId = pendingUpload.mimeType.toFileTypeCategory().iconResId,
            size = pendingUpload.size.asHumanReadableString(appContext),
            destination = pendingUpload.destination?.let { destination -> destinationNames[destination] },
            state = state?.toItemState(),
            isSelected = isSelected
        )

    companion object {
        const val EXPORT_IDS = "exportIds"
        private const val UPLOAD_FAILED = "Cannot upload pending files again"
    }
}

private val PendingUploadWithState.isLive: Boolean
    get() = state == PendingUploadState.Waiting || state is PendingUploadState.Uploading

private fun List<PendingUploadWithState>.withIds(ids: Set<String>): List<PendingUploadWithState> =
    filter { pendingUpload -> pendingUpload.pendingUpload.id in ids }

private fun List<PendingUploadWithState>.actions(isUploading: Boolean): List<PendingUploadsAction> {
    val canUpload = !isUploading && none { pendingUpload -> pendingUpload.isLive }
    return PendingUploadsAction.entries.filter { action -> action != PendingUploadsAction.UPLOAD || canUpload }
}

private fun PendingUploadState.toItemState(): PendingUploadItemState = when (this) {
    PendingUploadState.Waiting -> PendingUploadItemState.Waiting
    is PendingUploadState.Uploading -> PendingUploadItemState.Uploading(progress)
    is PendingUploadState.Failed -> PendingUploadItemState.Failed(reason.toReasonResId())
    PendingUploadState.Cancelled -> PendingUploadItemState.Cancelled
}

private fun Event.Upload.Reason?.toReasonResId(): Int = when (this) {
    null,
    Event.Upload.Reason.ERROR_OTHER -> I18N.string.pending_uploads_state_failed
    Event.Upload.Reason.ERROR_PERMISSIONS -> I18N.string.pending_uploads_state_failed_permissions
    Event.Upload.Reason.ERROR_DRIVE_STORAGE -> I18N.string.pending_uploads_state_failed_drive_storage
    Event.Upload.Reason.ERROR_LOCAL_STORAGE -> I18N.string.pending_uploads_state_failed_local_storage
    Event.Upload.Reason.ERROR_NOT_ALLOWED -> I18N.string.pending_uploads_state_failed_not_allowed
    Event.Upload.Reason.ERROR_INTEGRITY -> I18N.string.pending_uploads_state_failed_integrity
}
