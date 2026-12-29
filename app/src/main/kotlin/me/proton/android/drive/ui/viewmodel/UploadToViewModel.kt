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
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.paging.CombinedLoadStates
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.proton.android.drive.extension.getDefaultMessage
import me.proton.android.drive.ui.handler.FolderCreatedHandler
import me.proton.android.drive.ui.handler.FolderCreatedHandlerDelegate
import me.proton.android.drive.ui.navigation.UploadParameters
import me.proton.android.drive.ui.navigation.UriWithFileName
import me.proton.android.drive.ui.viewevent.UploadToViewEvent
import me.proton.android.drive.ui.viewstate.UploadToViewState
import me.proton.android.drive.usecase.ValidateExternalUri
import me.proton.core.domain.arch.mapSuccessValueOrNull
import me.proton.core.drive.base.domain.log.LogTag.VIEW_MODEL
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.CreateUuid
import me.proton.core.drive.base.presentation.entity.ObscuredTouch
import me.proton.core.drive.drivelink.crypto.domain.usecase.GetDecryptedDriveLink
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.extension.isNameEncrypted
import me.proton.core.drive.drivelink.list.domain.usecase.GetPagedDriveLinksList
import me.proton.core.drive.drivelink.upload.domain.entity.Notifications
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.exception.MissingPendingUploadsException
import me.proton.core.drive.pending.upload.domain.usecase.AddPendingFileFromUri
import me.proton.core.drive.pending.upload.domain.usecase.DeletePendingUploads
import me.proton.core.drive.pending.upload.domain.usecase.UploadPendingFiles
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.drive.sorting.domain.entity.Sorting
import me.proton.core.drive.upload.domain.exception.NotEnoughSpaceException
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@ExperimentalCoroutinesApi
@HiltViewModel
class UploadToViewModel @Inject constructor(
    @ApplicationContext appContext: Context,
    private val savedStateHandle: SavedStateHandle,
    private val addPendingFileFromUri: AddPendingFileFromUri,
    private val uploadPendingFiles: UploadPendingFiles,
    private val deletePendingUploads: DeletePendingUploads,
    private val createUuid: CreateUuid,
    getDriveLink: GetDecryptedDriveLink,
    getPagedDriveLinks: GetPagedDriveLinksList,
    configurationProvider: ConfigurationProvider,
    private val folderCreatedHandlerDelegate: FolderCreatedHandlerDelegate,
    private val validateExternalUri: ValidateExternalUri,
) : HostFilesViewModel(appContext, getDriveLink, getPagedDriveLinks, savedStateHandle, configurationProvider),
    FolderCreatedHandler by folderCreatedHandlerDelegate {

    val folderCreatedFlow: Flow<FolderId> = folderCreatedHandlerDelegate.folderCreatedFlow
    private var obscuredUploadMessageJob: Job? = null
    private var uploadJob: Job? = null
    private val pendingUploadIds: MutableMap<Int, String> = savedStateHandle.get<Array<String?>>(PENDING_UPLOAD_IDS)
        .orEmpty()
        .withIndex()
        .mapNotNull { (index, id) -> id?.let { index to id } }
        .toMap(mutableMapOf())
    private val createdUploadIds = mutableSetOf<String>()
    private val startedUploadIds = mutableSetOf<String>()

    fun consumeFolderCreated() = folderCreatedHandlerDelegate.consume()
    private val parentShareId: ShareId? = savedStateHandle.get<String?>(PARENT_SHARE_ID)?.let { id ->
        ShareId(userId, id)
    }
    override val parentId = savedStateHandle.get<String>(PARENT_ID)?.let { parentId ->
        parentShareId?.let {
            FolderId(parentShareId, parentId).also { folderId ->
                trigger.tryEmit(folderId)
            }
        }
    }
    private val uploadParameters = savedStateHandle.get<UploadParameters>(URIS)?.let { untrustedUploadParameters ->
        with (validateExternalUri) {
            UploadParameters(
                uris = untrustedUploadParameters.uris.validate()
            )
        }
    }

    val initialViewState = UploadToViewState(
        filesViewState = initialFilesViewState,
        title = "",
        navigationIconResId = CorePresentation.drawable.ic_proton_cross,
        navigationContentDescription = appContext.getString(I18N.string.common_close_action),
        fileNames = uploadParameters?.uris?.map { uri -> uri.fileName } ?: emptyList(),
    )
    val driveLink: StateFlow<DriveLink.Folder?> = getDriveLink(userId, folderId = null)
        .mapSuccessValueOrNull()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val viewState: Flow<UploadToViewState> = combine(
        parentLink,
        listContentState,
        listContentAppendingState
    ) { parentLink, contentState, appendingState ->
        val isRoot = parentLink != null && parentLink.parentId == null
        initialViewState.copy(
            filesViewState = initialViewState.filesViewState.copy(
                listContentState = contentState,
                listContentAppendingState = appendingState
            ),
            isBackHandlerEnabled = !(parentLink == null || isRoot),
            title = parentLink?.name.orEmpty(),
            isTitleEncrypted = isRoot.not() && parentLink.isNameEncrypted,
            navigationIconResId = if (parentLink == null || isRoot) {
                CorePresentation.drawable.ic_proton_cross
            } else {
                CorePresentation.drawable.ic_arrow_back
            },
            navigationContentDescription = if (parentLink == null || isRoot) {
                appContext.getString(I18N.string.common_close_action)
            } else {
                appContext.getString(I18N.string.common_back_action)
            },
        )
    }.shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    fun viewEvent(
        navigateToStorageFull: () -> Unit,
        navigateToCreateFolder: (parentId: FolderId) -> Unit,
        exitApp: () -> Unit,
    ): UploadToViewEvent = object : UploadToViewEvent {
        override val onDriveLink: ((DriveLink) -> Unit) = { driveLink ->
            if (driveLink is DriveLink.Folder) {
                viewModelScope.launch {
                    trigger.emit(driveLink.id)
                }
            }
        }
        override val onLoadState: (CombinedLoadStates, Int) -> Unit = this@UploadToViewModel.onLoadState
        override val onSorting: (Sorting) -> Unit = this@UploadToViewModel.onSorting
        override val onTopAppBarNavigation: () -> Unit = this@UploadToViewModel.onTopAppBarNavigation(exitApp)
        override val onErrorAction: () -> Unit = this@UploadToViewModel.onRetry
        override val onAppendErrorAction: () -> Unit = this@UploadToViewModel.onRetry
        override val upload: () -> Unit = { upload(navigateToStorageFull, exitApp) }
        override val onCreateFolder: () -> Unit = { this@UploadToViewModel.onCreateFolder(navigateToCreateFolder) }
        override val onUploadObscured: (ObscuredTouch) -> Unit = this@UploadToViewModel::onUploadObscured
        override val onRenderThumbnail: (DriveLink) -> Unit = {}
    }

    private fun upload(navigateToStorageFull: () -> Unit, exitApp: () -> Unit) {
        if (uploadJob?.isActive == true) return
        uploadJob = viewModelScope.launch {
            val folder = parentLink.value as? DriveLink.Folder ?: return@launch
            val uris = uploadParameters?.uris ?: return@launch
            try {
                addAndUpload(folder, uris, navigateToStorageFull, exitApp)
            } finally {
                withContext(NonCancellable) { deleteUnstartedPendingFiles() }
            }
        }
    }

    private suspend fun addAndUpload(
        folder: DriveLink.Folder,
        uris: List<UriWithFileName>,
        navigateToStorageFull: () -> Unit,
        exitApp: () -> Unit,
        copyMissingFilesAgain: Boolean = true
    ) {
        coroutineScope {
            val preparing = launch {
                delay(1.seconds)
                showInfo(I18N.string.files_upload_preparing)
            }
            val failures = addPendingFiles(folder, uris)
            preparing.cancel()
            val ids = uris.indices.mapNotNull { index -> pendingUploadIds[index] }
            if (ids.isEmpty() && failures.isNotEmpty()) {
                showUploadFailures(failures)
                return@coroutineScope
            }
            startedUploadIds += ids
            uploadPendingFiles(
                folder = folder,
                ids = ids,
                notifications = Notifications.TurnedOnExceptPreparingUpload,
                priority = UploadFileLink.USER_PRIORITY
            ).onSuccess {
                pendingUploadIds.clear()
                createdUploadIds.clear()
                startedUploadIds.clear()
                savePendingUploadIds()
                showUploadFailures(failures)
                delay(2.seconds)
                exitApp()
            }.onFailure { error ->
                CoreLogger.w(VIEW_MODEL, "Failed to upload ${ids.size} pending files: ${error.javaClass.simpleName}")
                if (error is MissingPendingUploadsException) {
                    forgetPendingUploadIds(error.ids)
                    if (copyMissingFilesAgain) {
                        return@coroutineScope addAndUpload(
                            folder = folder,
                            uris = uris,
                            navigateToStorageFull = navigateToStorageFull,
                            exitApp = exitApp,
                            copyMissingFilesAgain = false
                        )
                    }
                }
                when (error) {
                    is NotEnoughSpaceException -> navigateToStorageFull()
                    else -> showError(error.getDefaultMessage(appContext, configurationProvider.useExceptionMessage))
                }
                showUploadFailures(failures)
            }
        }
    }

    private suspend fun addPendingFiles(
        folder: DriveLink.Folder,
        uris: List<UriWithFileName>
    ): List<Pair<UriWithFileName, Throwable>> = uris.mapIndexedNotNull { index, uriWithFileName ->
        if (index in pendingUploadIds) return@mapIndexedNotNull null
        val id = createUuid().toString()
        createdUploadIds += id
        addPendingFileFromUri(
            userId = userId,
            uriString = uriWithFileName.uri,
            name = uriWithFileName.fileName,
            origin = PendingUpload.Origin.SHARE,
            destination = folder.id,
            id = id
        ).fold(
            onSuccess = {
                pendingUploadIds[index] = id
                savePendingUploadIds()
                null
            },
            onFailure = { error ->
                CoreLogger.w(VIEW_MODEL, "Failed to add a shared file: ${error.javaClass.simpleName}")
                createdUploadIds -= id
                uriWithFileName to error
            }
        )
    }

    private fun forgetPendingUploadIds(ids: Set<String>) {
        pendingUploadIds.values.removeAll(ids)
        createdUploadIds -= ids
        startedUploadIds -= ids
        savePendingUploadIds()
    }

    private suspend fun deleteUnstartedPendingFiles() {
        val unstartedIds = createdUploadIds - startedUploadIds
        if (unstartedIds.isEmpty()) return
        createdUploadIds -= unstartedIds
        pendingUploadIds.values.removeAll(unstartedIds)
        savePendingUploadIds()
        deletePendingUploads(userId, unstartedIds).onFailure { error ->
            CoreLogger.w(
                VIEW_MODEL,
                "Failed to delete ${unstartedIds.size} pending files: ${error.javaClass.simpleName}"
            )
        }
    }

    private fun savePendingUploadIds() {
        savedStateHandle[PENDING_UPLOAD_IDS] = Array(uploadParameters?.uris?.size ?: 0) { index ->
            pendingUploadIds[index]
        }
    }

    private suspend fun showUploadFailures(failures: List<Pair<UriWithFileName, Throwable>>) =
        failures.forEach { (uriWithFileName, error) ->
            showError(
                appContext.getString(
                    I18N.string.files_upload_failure_with_description,
                    uriWithFileName.fileName,
                    error.getDefaultMessage(appContext, configurationProvider.useExceptionMessage)
                )
            )
        }

    private fun onUploadObscured(obscuredTouch: ObscuredTouch) {
        if (obscuredUploadMessageJob?.isActive == true) return
        CoreLogger.i(VIEW_MODEL, "Upload tap rejected, window obscured: ${obscuredTouch.name}")
        obscuredUploadMessageJob = viewModelScope.launch {
            showError(
                appContext.getString(
                    I18N.string.upload_to_obscured_touch_blocked,
                    appContext.getString(I18N.string.app_name),
                )
            )
            // Emitting completes once the message is taken from the queue, waiting here covers the
            // time it is shown, so repeated taps don't pile up copies of it
            delay(OBSCURED_UPLOAD_MESSAGE_DURATION)
        }
    }

    companion object {
        const val URIS = "uris"
        const val PARENT_SHARE_ID = "parentShareId"
        const val PARENT_ID = "parentId"
        const val PENDING_UPLOAD_IDS = "pendingUploadIds"
        // Same as SnackbarDuration.Short
        val OBSCURED_UPLOAD_MESSAGE_DURATION = 4.seconds
    }
}
