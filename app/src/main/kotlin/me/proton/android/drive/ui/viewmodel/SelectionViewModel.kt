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

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import me.proton.android.drive.extension.log
import me.proton.core.drive.base.domain.log.LogTag.VIEW_MODEL
import me.proton.core.drive.base.presentation.common.Action
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.selection.domain.usecase.GetSelectedLinkIds
import me.proton.core.drive.drivelink.selection.domain.usecase.SelectAll
import me.proton.core.drive.i18n.R
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.domain.entity.ParentId
import me.proton.core.drive.link.selection.domain.entity.SelectionId
import me.proton.core.drive.link.selection.domain.usecase.DeselectLinks
import me.proton.core.drive.link.selection.domain.usecase.SelectLinks
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@Suppress("TooManyFunctions")
@OptIn(ExperimentalCoroutinesApi::class)
open class SelectionViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val selectLinks: SelectLinks,
    private val deselectLinks: DeselectLinks,
    private val selectAll: SelectAll,
    private val getSelectedLinkIds: GetSelectedLinkIds,
    private val applicationScope: CoroutineScope,
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {

    protected open val linkIdFilter: (LinkId) -> Boolean = { true }
    protected open val filterByParentId: Boolean = true

    protected val selectionId = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_SELECTION_ID)?.let { SelectionId(it) }
    )
    protected val parentId = MutableStateFlow<ParentId?>(null)
    /**
     * Started on first read rather than while this base class is constructed, so that
     * [selectedLinkIds] overrides can use the subclass's properties initialised before that read.
     */
    protected val selected: StateFlow<Set<LinkId>> by lazy {
        selectionId
            .filterNotNull()
            .transformLatest { id -> emitAll(selectedLinkIds(id)) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    }
    protected val selectAllAction = Action.Icon(
        iconResId = CorePresentation.drawable.ic_proton_check_triple,
        contentDescriptionResId = I18N.string.content_description_select_all,
        onAction = {
            viewModelScope.launch {
                onSelectAll(selectionId.value)
            }
        }
    )

    /** The selected links shown by the screen; by default the selected children of [parentId]. */
    protected open fun selectedLinkIds(selectionId: SelectionId): Flow<Set<LinkId>> = flow {
        val selectedLinkIds = if (filterByParentId) {
            val parentId = parentId.filterNotNull().first()
            getSelectedLinkIds(selectionId, parentId)
        } else {
            getSelectedLinkIds(selectionId)
        }
        emitAll(selectedLinkIds)
    }

    /** What "Select all" selects; by default every child of [parentId] that [linkIdFilter] accepts. */
    protected open suspend fun onSelectAll(selectionId: SelectionId?) {
        selectAll(
            parentId = parentId.filterNotNull().first(),
            selectionId = selectionId,
            linkIdFilter = linkIdFilter,
        )
    }

    override fun onCleared() {
        super.onCleared()
        selectionId.value?.let { selectionId ->
            applicationScope.launch {
                deselectLinks(selectionId).onFailure { error ->
                    error.log(VIEW_MODEL, "Failed to deselect links")
                }
            }
        }
    }

    protected fun selectedOptionsAction(onAction: (() -> Unit)?) = Action.Icon(
        iconResId = CorePresentation.drawable.ic_proton_three_dots_vertical,
        contentDescriptionResId = R.string.content_description_selected_options,
        onAction = { onAction?.invoke() }
    )

    protected open fun onTopAppBarNavigation(nonSelectedBlock: () -> Unit): () -> Unit = {
        Unit.also {
            if (selected.value.isNotEmpty()) {
                selectionId.value?.let { selectionId ->
                    viewModelScope.launch {
                        deselectLinks(selectionId).onFailure { error ->
                            error.log(VIEW_MODEL, "Failed to deselect links")
                        }
                    }
                }
            } else {
                nonSelectedBlock()
            }
        }
    }

    protected open fun onDriveLink(driveLink: DriveLink, nonSelectedBlock: () -> Unit) {
        if (selected.value.isNotEmpty()) {
            if (selected.value.contains(driveLink.id)) {
                removeSelected(listOf(driveLink.id))
            } else {
                addSelected(listOf(driveLink.id))
            }
        } else {
            nonSelectedBlock()
        }
    }

    protected inline fun <reified T : LinkId> onSelectedOptions(
        navigateToFileOrFolderOptions: (linkId: T, albumId: AlbumId?, selectionId: SelectionId?) -> Unit,
        navigateToMultipleFileOrFolderOptions: (selectionId: SelectionId, albumId: AlbumId?) -> Unit,
        albumId: AlbumId? = null,
    ) {
        if (selected.value.size == 1) {
            navigateToFileOrFolderOptions(selected.value.first() as T, albumId, selectionId.value)
        } else {
            selectionId.value?.let { selectionId -> navigateToMultipleFileOrFolderOptions(selectionId, albumId) }
        }
    }

    protected open fun onSelectDriveLink(driveLink: DriveLink) = addSelected(listOf(driveLink.id))

    protected open fun onDeselectDriveLink(driveLink: DriveLink) = removeSelected(listOf(driveLink.id))

    protected fun onBack() { removeAllSelected() }

    protected open fun addSelected(linkIds: List<LinkId>) {
        viewModelScope.launch {
            val id = selectionId.value
            if (id != null) {
                selectLinks(id, linkIds).onFailure { error ->
                    error.log(VIEW_MODEL, "Failed to select links")
                }
            } else {
                setSelectionId(selectLinks(linkIds).onFailure { error ->
                    error.log(VIEW_MODEL, "Failed to select links")
                }.getOrNull())
            }
        }
    }

    protected open fun removeSelected(linkIds: List<LinkId>) {
        viewModelScope.launch {
            selectionId.value?.let { selectionId ->
                deselectLinks(selectionId, linkIds).onFailure { error ->
                    error.log(VIEW_MODEL, "Failed to deselect links")
                }
            }
        }
    }

    protected fun removeAllSelected() {
        if (selected.value.isNotEmpty()) {
            viewModelScope.launch {
                selectionId.value?.let { selectionId ->
                    deselectLinks(selectionId).onFailure { error ->
                        error.log(VIEW_MODEL, "Failed to deselect links")
                    }
                }
            }
        }
    }

    private fun setSelectionId(selectionId: SelectionId?) {
        this.selectionId.value = selectionId
        savedStateHandle[KEY_SELECTION_ID] = selectionId?.id
    }

    companion object {
        private const val KEY_SELECTION_ID = "key.selectionId"
    }
}
