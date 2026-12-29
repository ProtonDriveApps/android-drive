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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.proton.android.drive.extension.log
import me.proton.android.drive.ui.effect.ConfirmDeleteSelectionEffect
import me.proton.android.drive.ui.navigation.Screen
import me.proton.android.drive.ui.viewevent.ConfirmDeleteSelectionViewEvent
import me.proton.android.drive.ui.viewstate.ConfirmDeleteSelectionViewState
import me.proton.core.drive.base.domain.coroutines.ApplicationScope
import me.proton.core.drive.base.domain.log.LogTag.VIEW_MODEL
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.presentation.extension.require
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.selection.domain.usecase.GetSelectedTrashedDriveLinks
import me.proton.core.drive.link.selection.domain.entity.SelectionId
import me.proton.core.drive.link.selection.domain.usecase.DeselectLinks
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.trash.domain.usecase.DeleteFromTrash
import javax.inject.Inject
import me.proton.core.drive.i18n.R as I18N

@HiltViewModel
@ExperimentalCoroutinesApi
class ConfirmDeleteSelectionDialogViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    getSelectedTrashedDriveLinks: GetSelectedTrashedDriveLinks,
    private val deleteFromTrash: DeleteFromTrash,
    private val deselectLinks: DeselectLinks,
    private val broadcastMessages: BroadcastMessages,
    private val configurationProvider: ConfigurationProvider,
    savedStateHandle: SavedStateHandle,
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {
    private val selectionId = SelectionId(
        savedStateHandle.require(Screen.Files.Dialogs.ConfirmDeleteSelection.SELECTION_ID)
    )
    private val selectedDriveLinks: Flow<List<DriveLink>> = getSelectedTrashedDriveLinks(selectionId)

    val initialViewState = ConfirmDeleteSelectionViewState(count = null)
    val viewState: Flow<ConfirmDeleteSelectionViewState> = selectedDriveLinks
        .map { driveLinks ->
            ConfirmDeleteSelectionViewState(count = driveLinks.size.takeIf { count -> count > 0 })
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialViewState)

    // Buffered, so that a dismissal sent before the dialog collects, as after a restart, is not lost.
    private val _effect = Channel<ConfirmDeleteSelectionEffect>(Channel.BUFFERED)
    val effect: Flow<ConfirmDeleteSelectionEffect> = _effect.receiveAsFlow()

    init {
        viewModelScope.launch {
            // Every selected item left the trash, or the selection was cleared after a restart.
            selectedDriveLinks.first { driveLinks -> driveLinks.isEmpty() }
            _effect.send(ConfirmDeleteSelectionEffect.Dismiss)
        }
    }

    fun viewEvent(onDismiss: () -> Unit) = object : ConfirmDeleteSelectionViewEvent {
        override val onConfirm = {
            // In the application scope, so that dismissing the dialog does not cancel the deletion.
            applicationScope.launch {
                val driveLinks = selectedDriveLinks.first()
                if (driveLinks.isNotEmpty()) {
                    deleteFromTrash(driveLinks)
                }
            }
            onDismiss()
        }
    }

    private suspend fun deleteFromTrash(driveLinks: List<DriveLink>) {
        if (driveLinks.size > configurationProvider.trashBatchSize) {
            broadcastMessages(
                userId = userId,
                message = appContext.getString(I18N.string.trash_many_items_take_a_while),
                type = BroadcastMessage.Type.INFO,
            )
        }
        driveLinks.groupBy { driveLink -> driveLink.volumeId }.forEach { (volumeId, volumeDriveLinks) ->
            deleteFromTrash(userId, volumeId, volumeDriveLinks.map { driveLink -> driveLink.id })
                .onFailure { error ->
                    error.log(VIEW_MODEL, "Failed to delete ${volumeDriveLinks.size} items from trash")
                }
        }
        deselectLinks(selectionId).onFailure { error ->
            error.log(VIEW_MODEL, "Failed to deselect links")
        }
    }
}
