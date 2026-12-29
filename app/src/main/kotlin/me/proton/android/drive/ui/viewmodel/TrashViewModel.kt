/*
 * Copyright (c) 2023 Proton AG.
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
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted.Companion.Eagerly
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import me.proton.android.drive.extension.log
import me.proton.android.drive.ui.effect.TrashEffect
import me.proton.android.drive.ui.navigation.Screen
import me.proton.android.drive.ui.screen.EmptyTrashIconState
import me.proton.core.domain.arch.mapSuccessValueOrNull
import me.proton.core.drive.base.domain.coroutines.ApplicationScope
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.base.domain.extension.flowOf
import me.proton.core.drive.base.domain.log.LogTag.VIEW_MODEL
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.presentation.common.Action
import me.proton.core.drive.base.presentation.common.getThemeDrawableId
import me.proton.core.drive.base.presentation.effect.ListEffect
import me.proton.core.drive.base.presentation.extension.quantityString
import me.proton.core.drive.base.presentation.state.ListContentAppendingState
import me.proton.core.drive.base.presentation.state.ListContentState
import me.proton.core.drive.base.presentation.viewmodel.onLoadState
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.selection.domain.usecase.GetSelectedLinkIds
import me.proton.core.drive.drivelink.selection.domain.usecase.GetSelectedTrashedLinkIds
import me.proton.core.drive.drivelink.selection.domain.usecase.SelectAll
import me.proton.core.drive.drivelink.selection.domain.usecase.SelectAllTrashed
import me.proton.core.drive.drivelink.trash.domain.usecase.GetPagedTrashedDriveLinks
import me.proton.core.drive.files.domain.usecase.ToFirstItemMetricsNotifier
import me.proton.core.drive.files.presentation.event.FilesViewEvent
import me.proton.core.drive.files.presentation.state.FilesViewState
import me.proton.core.drive.files.presentation.state.VolumeEntry
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.link.selection.domain.entity.SelectionId
import me.proton.core.drive.link.selection.domain.usecase.DeselectLinks
import me.proton.core.drive.link.selection.domain.usecase.SelectLinks
import me.proton.core.drive.observability.domain.metrics.common.mobile.performance.PageType
import me.proton.core.drive.sorting.domain.entity.Sorting
import me.proton.core.drive.sorting.domain.usecase.GetSorting
import me.proton.core.drive.trash.domain.TrashManager
import me.proton.core.drive.trash.domain.usecase.GetEmptyTrashState
import me.proton.core.drive.volume.domain.entity.Volume
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.core.drive.volume.domain.usecase.GetActiveVolumes
import me.proton.drive.android.settings.domain.entity.LayoutType
import me.proton.drive.android.settings.domain.usecase.GetLayoutType
import me.proton.drive.android.settings.domain.usecase.ToggleLayoutType
import javax.inject.Inject
import me.proton.core.drive.base.domain.extension.combine as baseCombine
import me.proton.core.drive.base.presentation.R as BasePresentation
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@HiltViewModel
@ExperimentalCoroutinesApi
@Suppress("StaticFieldLeak", "LongParameterList")
class TrashViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    getTrashedDriveLinks: GetPagedTrashedDriveLinks,
    getSorting: GetSorting,
    getLayoutType: GetLayoutType,
    getEmptyTrashState: GetEmptyTrashState,
    savedStateHandle: SavedStateHandle,
    private val toggleLayoutType: ToggleLayoutType,
    private val configurationProvider: ConfigurationProvider,
    private val toFirstItemMetricsNotifier: ToFirstItemMetricsNotifier,
    getActiveVolumes: GetActiveVolumes,
    private val getSelectedTrashedLinkIds: GetSelectedTrashedLinkIds,
    private val selectAllTrashed: SelectAllTrashed,
    selectLinks: SelectLinks,
    deselectLinks: DeselectLinks,
    selectAll: SelectAll,
    getSelectedLinkIds: GetSelectedLinkIds,
    @ApplicationScope applicationScope: CoroutineScope,
) : SelectionViewModel(
    savedStateHandle = savedStateHandle,
    selectLinks = selectLinks,
    deselectLinks = deselectLinks,
    selectAll = selectAll,
    getSelectedLinkIds = getSelectedLinkIds,
    applicationScope = applicationScope,
) {

    // Declared first: the selection reads it (selectedLinkIds) as soon as it is first read.
    private val volumeIdFlow = MutableStateFlow<VolumeId?>(null)

    private val listContentState = MutableStateFlow<ListContentState>(ListContentState.Loading)
    private val listContentAppendingState = MutableStateFlow<ListContentAppendingState>(ListContentAppendingState.Idle)
    private val _listEffect = MutableSharedFlow<ListEffect>()
    private val _trashEffect = MutableSharedFlow<TrashEffect>()
    private val _unused = flowOf {
        toFirstItemMetricsNotifier.toFirstItemStart(
            userId = userId,
            pageType = PageType.trash,
            startTime = TimestampMs(SystemClock.elapsedRealtime()),
        )
    }.stateIn(viewModelScope, Eagerly, Unit)
    private var viewEvent: FilesViewEvent? = null
    private val selectedOptionsAction = selectedOptionsAction {
        viewEvent?.onSelectedOptions?.invoke()
    }
    private val topBarActions: Flow<Set<Action>> = selected.map { selected ->
        if (selected.isEmpty()) emptySet() else setOf(selectAllAction, selectedOptionsAction)
    }
    val initialViewState = FilesViewState(
        title = savedStateHandle.get(Screen.Files.FOLDER_NAME),
        titleResId = I18N.string.common_trash,
        sorting = Sorting.DEFAULT,
        navigationIconResId = CorePresentation.drawable.ic_arrow_back,
        navigationContentDescription = appContext.getString(I18N.string.common_back_action),
        drawerGesturesEnabled = true,
        listContentState = listContentState.value,
        listContentAppendingState = listContentAppendingState.value,
        isClickEnabled = { driveLink -> !driveLink.isProcessing },
        selected = selected,
        topBarActions = topBarActions,
    )
    private val layoutType = getLayoutType(userId).stateIn(viewModelScope, Eagerly, LayoutType.DEFAULT)
    val viewState: Flow<FilesViewState> = baseCombine(
        getSorting(userId),
        listContentState,
        listContentAppendingState,
        layoutType,
        getActiveVolumes(userId).mapSuccessValueOrNull(),
        selected,
    ) { sorting, contentState, appendingState, layoutType, volumes, selected ->
        val listContentState = when (contentState) {
            is ListContentState.Empty -> contentState.copy(
                imageResId = emptyStateImageResId,
            ).also { toFirstItemMetricsNotifier.reset() }
            else -> contentState
        }
        if (volumeIdFlow.value == null) {
            volumeIdFlow.emit(
                volumes?.firstOrNull { volume -> volume.type == Volume.Type.REGULAR }?.id
                    ?: volumes?.firstOrNull { volume -> volume.type == Volume.Type.PHOTO }?.id
            )
        }
        val inMultiselect = selected.isNotEmpty()
        initialViewState.copy(
            title = if (inMultiselect) {
                appContext.quantityString(I18N.plurals.common_selected, selected.size)
            } else {
                initialViewState.title
            },
            navigationIconResId = if (inMultiselect) {
                CorePresentation.drawable.ic_proton_cross
            } else {
                initialViewState.navigationIconResId
            },
            navigationContentDescription = if (inMultiselect) {
                appContext.getString(I18N.string.common_close_action)
            } else {
                initialViewState.navigationContentDescription
            },
            sorting = sorting,
            listContentState = listContentState,
            listContentAppendingState = appendingState,
            isGrid = layoutType == LayoutType.GRID,
            isRefreshEnabled = !inMultiselect,
            volumesEntries = volumes?.takeIf { it.size > 1 }
                .orEmpty()
                .sortedBy { volume -> volume.type }
                .map { volume ->
                    VolumeEntry(
                        id = volume.id,
                        title = when (volume.type) {
                            Volume.Type.UNKNOWN -> I18N.string.common_unknown
                            Volume.Type.REGULAR -> I18N.string.title_files
                            Volume.Type.PHOTO -> I18N.string.photos_title
                        },
                        isSelected = volume.id == volumeIdFlow.value,
                        isEnabled = !inMultiselect,
                    )
                },
        )
    }.shareIn(viewModelScope, Eagerly, replay = 1)
    val driveLinks: Flow<PagingData<DriveLink>> = volumeIdFlow.filterNotNull().transformLatest { volumeId ->
        emitAll(getTrashedDriveLinks(userId, volumeId))
    }.cachedIn(viewModelScope)
    val listEffect: Flow<ListEffect> = _listEffect.asSharedFlow()
    val trashEffect: Flow<TrashEffect> = _trashEffect.asSharedFlow()
    val emptyTrashState = combine(listContentState, volumeIdFlow.filterNotNull().transformLatest { volumeId ->
        emitAll(getEmptyTrashState(userId, volumeId))
    }) { content, state ->
        if (content !is ListContentState.Content) {
            EmptyTrashIconState.HIDDEN
        } else when (state) {
            TrashManager.EmptyTrashState.INACTIVE -> EmptyTrashIconState.VISIBLE
            TrashManager.EmptyTrashState.NO_FILES_TO_TRASH -> EmptyTrashIconState.HIDDEN
            TrashManager.EmptyTrashState.TRASHING -> EmptyTrashIconState.LOADING
        }
    }.shareIn(viewModelScope, Eagerly, replay = 1)

    private val emptyState = ListContentState.Empty(
        imageResId = emptyStateImageResId,
        titleId = I18N.string.title_empty_trash,
        descriptionResId = I18N.string.description_empty_trash,
    )
    private val emptyStateImageResId: Int get() = getThemeDrawableId(
        light = BasePresentation.drawable.empty_trash_light,
        dark = BasePresentation.drawable.empty_trash_dark,
        dayNight = BasePresentation.drawable.empty_trash_daynight,
    )

    /** The selected items of the current tab that are trashed and not being restored or deleted. */
    override fun selectedLinkIds(selectionId: SelectionId): Flow<Set<LinkId>> =
        volumeIdFlow.filterNotNull().flatMapLatest { volumeId ->
            getSelectedTrashedLinkIds(selectionId, volumeId)
        }

    /** Selects the items of the current tab that are trashed and not being restored or deleted. */
    override suspend fun onSelectAll(selectionId: SelectionId?) {
        selectAllTrashed(userId, volumeIdFlow.filterNotNull().first(), selectionId)
    }

    fun viewEvent(
        navigateBack: () -> Unit,
        navigateToSortingDialog: (Sorting) -> Unit,
        navigateToFileOrFolderOptions: (linkId: LinkId, selectionId: SelectionId?) -> Unit,
        navigateToMultipleFileOrFolderOptions: (selectionId: SelectionId) -> Unit,
    ): FilesViewEvent = object : FilesViewEvent {
        override val onTopAppBarNavigation = onTopAppBarNavigation(navigateBack)
        override val onSorting = navigateToSortingDialog
        // Set, so the items accept a long press; a tap only toggles items while some are selected.
        override val onDriveLink = { driveLink: DriveLink -> onDriveLink(driveLink) {} }
        override val onLoadState = onLoadState(
            appContext = appContext,
            useExceptionMessage = configurationProvider.useExceptionMessage,
            listContentState = listContentState,
            listAppendContentState = listContentAppendingState,
            coroutineScope = viewModelScope,
            emptyState = MutableStateFlow(emptyState),
        ) { message ->
            viewModelScope.launch {
                _trashEffect.emit(TrashEffect.ShowSnackbar(message))
            }
        }
        override val onErrorAction = { retry() }
        override val onAppendErrorAction = { retry() }
        override val onMoreOptions = { driveLink: DriveLink -> navigateToFileOrFolderOptions(driveLink.id, null) }
        override val onSelectedOptions = {
            onSelectedOptions(
                { linkId: LinkId, _, selectionId -> navigateToFileOrFolderOptions(linkId, selectionId) },
                { selectionId: SelectionId, _ -> navigateToMultipleFileOrFolderOptions(selectionId) },
            )
        }
        override val onToggleLayout = this@TrashViewModel::onToggleLayout
        override val onSelectDriveLink = { driveLink: DriveLink -> onSelectDriveLink(driveLink) }
        override val onDeselectDriveLink = { driveLink: DriveLink -> onDeselectDriveLink(driveLink) }
        override val onBack = { onBack() }
        override val onTab = { volumeEntry: VolumeEntry ->
            // The selection stays within one tab.
            if (selected.value.isEmpty()) {
                volumeIdFlow.tryEmit(volumeEntry.id)
            }
            Unit
        }
        override val onRenderThumbnail = { driveLink: DriveLink ->
            val stopTime = TimestampMs(SystemClock.elapsedRealtime())
            viewModelScope.launch {
                toFirstItemMetricsNotifier.itemThumbnailRendered(
                    userId = driveLink.userId,
                    pageType = PageType.trash,
                    stopTime = stopTime,
                )
            }
            Unit
        }
    }.also { viewEvent ->
        this.viewEvent = viewEvent
    }

    fun releaseViewEvent(viewEvent: FilesViewEvent) {
        if (this.viewEvent === viewEvent) {
            this.viewEvent = null
        }
    }

    private fun retry() {
        viewModelScope.launch {
            _listEffect.emit(ListEffect.RETRY)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _listEffect.emit(ListEffect.REFRESH)
        }
    }

    fun onMoreOptionsClicked() {
        viewModelScope.launch {
            volumeIdFlow.firstOrNull()?.let { volumeId ->
                _trashEffect.emit(TrashEffect.MoreOptions(volumeId))
            }
        }
    }

    private fun onToggleLayout() {
        viewModelScope.launch {
            toggleLayoutType(
                userId = userId,
                currentLayoutType = layoutType.value,
            ).onFailure { error ->
                error.log(VIEW_MODEL, "Failed to toggle layout $layoutType")
            }
        }
    }
}
