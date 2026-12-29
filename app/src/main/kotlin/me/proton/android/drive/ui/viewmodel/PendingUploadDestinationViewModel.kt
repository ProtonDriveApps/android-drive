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
import androidx.lifecycle.viewModelScope
import androidx.paging.CombinedLoadStates
import androidx.paging.PagingData
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import me.proton.android.drive.extension.log
import me.proton.android.drive.ui.handler.FolderCreatedHandler
import me.proton.android.drive.ui.handler.FolderCreatedHandlerDelegate
import me.proton.android.drive.ui.viewevent.UploadToViewEvent
import me.proton.android.drive.ui.viewstate.UploadToViewState
import me.proton.core.domain.arch.DataResult
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.log.LogTag.VIEW_MODEL
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.presentation.entity.ObscuredTouch
import me.proton.core.drive.drivelink.crypto.domain.usecase.GetDecryptedDriveLink
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.extension.isNameEncrypted
import me.proton.core.drive.drivelink.list.domain.usecase.GetPagedDriveLinksList
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.ParentId
import me.proton.core.drive.pending.upload.domain.entity.PendingUploadWithState
import me.proton.core.drive.pending.upload.domain.usecase.GetPendingUploads
import me.proton.core.drive.sorting.domain.entity.Sorting
import javax.inject.Inject
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("StaticFieldLeak")
class PendingUploadDestinationViewModel(
    appContext: Context,
    savedStateHandle: SavedStateHandle,
    getDriveLink: (UserId, ParentId?) -> Flow<DataResult<DriveLink>>,
    getPagedDriveLinks: (FolderId) -> Flow<PagingData<DriveLink>>,
    configurationProvider: ConfigurationProvider,
    getPendingUploads: (UserId) -> Flow<List<PendingUploadWithState>>,
    private val folderCreatedHandlerDelegate: FolderCreatedHandlerDelegate
) : HostFilesViewModel(appContext, getDriveLink, getPagedDriveLinks, savedStateHandle, configurationProvider),
    FolderCreatedHandler by folderCreatedHandlerDelegate {

    @Inject constructor(
        @ApplicationContext appContext: Context,
        savedStateHandle: SavedStateHandle,
        getDriveLink: GetDecryptedDriveLink,
        getPagedDriveLinks: GetPagedDriveLinksList,
        configurationProvider: ConfigurationProvider,
        getPendingUploads: GetPendingUploads,
        folderCreatedHandlerDelegate: FolderCreatedHandlerDelegate,
    ) : this(
        appContext = appContext,
        savedStateHandle = savedStateHandle,
        getDriveLink = { userId, parentId -> getDriveLink(userId = userId, parentId = parentId) },
        getPagedDriveLinks = { folderId -> getPagedDriveLinks(folderId = folderId) },
        configurationProvider = configurationProvider,
        getPendingUploads = { userId -> getPendingUploads(userId) },
        folderCreatedHandlerDelegate = folderCreatedHandlerDelegate,
    )

    override val parentId: FolderId? get() = null
    val folderCreatedFlow: Flow<FolderId> = folderCreatedHandlerDelegate.folderCreatedFlow
    private var obscuredUploadMessageJob: Job? = null

    private val ids: Set<String> = savedStateHandle.get<String>(IDS).orEmpty()
        .split(IDS_SEPARATOR)
        .filter { id -> id.isNotBlank() }
        .toSet()

    private val fileNames: Flow<List<String>> = getPendingUploads(userId)
        .map { pendingUploads ->
            pendingUploads
                .map { pendingUpload -> pendingUpload.pendingUpload }
                .filter { pendingUpload -> pendingUpload.id in ids }
                .map { pendingUpload -> pendingUpload.name }
        }
        .distinctUntilChanged()
        .catch { error ->
            error.log(VIEW_MODEL, "Cannot get pending uploads")
            emit(emptyList())
        }
        .onStart { emit(emptyList()) }

    val initialViewState = UploadToViewState(
        filesViewState = initialFilesViewState,
        title = "",
        navigationIconResId = CorePresentation.drawable.ic_proton_cross,
        navigationContentDescription = appContext.getString(I18N.string.common_close_action)
    )

    val viewState: Flow<UploadToViewState> = combine(
        parentLink,
        listContentState,
        listContentAppendingState,
        fileNames
    ) { parentLink, contentState, appendingState, fileNames ->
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
            fileNames = fileNames
        )
    }.shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    fun consumeFolderCreated() = folderCreatedHandlerDelegate.consume()

    fun viewEvent(
        navigateToCreateFolder: (parentId: FolderId) -> Unit,
        onDestinationPicked: (folderId: FolderId, ids: Set<String>) -> Unit,
        navigateBack: () -> Unit
    ): UploadToViewEvent = object : UploadToViewEvent {
        override val onDriveLink: (DriveLink) -> Unit = { driveLink ->
            if (driveLink is DriveLink.Folder) {
                viewModelScope.launch { trigger.emit(driveLink.id) }
            }
        }
        override val onLoadState: (CombinedLoadStates, Int) -> Unit = this@PendingUploadDestinationViewModel.onLoadState
        override val onSorting: (Sorting) -> Unit = this@PendingUploadDestinationViewModel.onSorting
        override val onTopAppBarNavigation: () -> Unit =
            this@PendingUploadDestinationViewModel.onTopAppBarNavigation(navigateBack)
        override val onErrorAction: () -> Unit = this@PendingUploadDestinationViewModel.onRetry
        override val onAppendErrorAction: () -> Unit = this@PendingUploadDestinationViewModel.onRetry
        override val upload: () -> Unit = {
            (parentLink.value as? DriveLink.Folder)?.let { folder -> onDestinationPicked(folder.id, ids) }
        }
        override val onCreateFolder: () -> Unit = {
            this@PendingUploadDestinationViewModel.onCreateFolder(navigateToCreateFolder)
        }
        override val onUploadObscured: (ObscuredTouch) -> Unit = { onUploadObscured() }
        override val onRenderThumbnail: (DriveLink) -> Unit = {}
    }

    private fun onUploadObscured() {
        if (obscuredUploadMessageJob?.isActive == true) return
        obscuredUploadMessageJob = viewModelScope.launch {
            showError(
                appContext.getString(
                    I18N.string.upload_to_obscured_touch_blocked,
                    appContext.getString(I18N.string.app_name)
                )
            )
            delay(UploadToViewModel.OBSCURED_UPLOAD_MESSAGE_DURATION)
        }
    }

    companion object {
        const val IDS = "ids"
        const val IDS_SEPARATOR = ","
    }
}
