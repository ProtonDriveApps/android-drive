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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import me.proton.android.drive.ui.component.OpenWithLauncher
import me.proton.android.drive.ui.handler.OpenWithHandler
import me.proton.android.drive.ui.navigation.Screen
import me.proton.android.drive.ui.viewevent.OpenWithDialogViewEvent
import me.proton.android.drive.ui.viewstate.OpenWithDialogViewState
import me.proton.android.drive.ui.viewstate.OpenWithLaunchResult
import me.proton.android.drive.ui.viewstate.OpenWithViewState
import me.proton.android.drive.ui.viewstate.isRunning
import me.proton.core.domain.arch.DataResult
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.presentation.extension.require
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.drivelink.crypto.domain.usecase.GetDecryptedDriveLink
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidOpenWith
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlag
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject
import me.proton.core.drive.i18n.R as I18N

/**
 * Opens a file chosen in the file options sheet with another app. The file is available offline,
 * so it normally opens straight away; a newer version that arrived in the meantime is downloaded
 * first. The dialog closes once the run ended ([OpenWithDialogViewState.isDone]).
 *
 * A pending Open with is not kept across process death: the navigation state restores this dialog,
 * and it then closes without starting, so nothing is handed over without a new tap. It also closes
 * without starting when `DriveAndroidOpenWith` is off.
 *
 * It closes, ending the run, when the app locks: the dialog is a window of its own above app lock,
 * where it would show the file's name and take the taps meant for the lock screen. The user opens
 * the file again after unlocking.
 */
@HiltViewModel
class OpenWithViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val getDriveLink: GetDecryptedDriveLink,
    private val broadcastMessages: BroadcastMessages,
    private val openWithHandler: OpenWithHandler,
    private val getFeatureFlag: GetFeatureFlag,
    savedStateHandle: SavedStateHandle,
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {

    private val fileId = FileId(
        ShareId(userId, savedStateHandle.require(Screen.OpenWith.SHARE_ID)),
        savedStateHandle.require(Screen.OpenWith.FILE_ID),
    )

    /** Whether navigation restored this dialog after process death; the dialog is marked as created. */
    private val restored: Boolean = (savedStateHandle.get<Boolean>(KEY_CREATED) == true)
        .also { savedStateHandle[KEY_CREATED] = true }

    /** Starts the run once, unless it must not start, and tells how the start ended. */
    private val start: StateFlow<Start> = flow { emit(start()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Start.Pending)

    /** What [OpenWithLauncher] launches; collected with the screen's lifecycle. */
    val launchState: StateFlow<OpenWithViewState> = openWithHandler.state
    val locked: StateFlow<Boolean> = openWithHandler.locked

    val viewState: StateFlow<OpenWithDialogViewState> = combine(
        openWithHandler.state,
        start,
        openWithHandler.locked,
    ) { state, start, locked ->
        val isDone = locked || when (start) {
            Start.Pending -> false
            Start.NotStarted -> true
            is Start.Started -> !state.isRunning
        }
        if (isDone) {
            // Nothing of the file while the dialog closes: on app lock it would otherwise show
            // the file's name over the lock screen until the route is popped.
            CLOSING
        } else {
            OpenWithDialogViewState(
                title = (start as? Start.Started)?.driveLink?.name.orEmpty(),
                openWith = state,
                isDone = false,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, INITIAL)

    /** A function rather than a property: Cancel closes the route, which only navigation can do. */
    fun viewEvent(onCancel: () -> Unit): OpenWithDialogViewEvent = object : OpenWithDialogViewEvent {
        override val onCancel = onCancel
        override val onLaunchResult = { result: OpenWithLaunchResult -> openWithHandler.onLaunchResult(result) }
    }

    suspend fun isLocked(): Boolean = openWithHandler.isLocked()

    private suspend fun start(): Start {
        notStartedReason()?.let { reason ->
            CoreLogger.i(LogTag.DEFAULT, "Open with: not started ($reason)")
            return Start.NotStarted
        }
        val driveLink = getDriveLink(fileId, failOnDecryptionError = false)
            .firstOrNull { result -> result is DataResult.Success || result is DataResult.Error }
            .let { result -> (result as? DataResult.Success)?.value }
        return when {
            driveLink == null -> {
                CoreLogger.w(LogTag.DEFAULT, "Open with: file ${fileId.id.logId()} is not available")
                broadcastMessages(
                    userId = userId,
                    message = appContext.getString(I18N.string.open_with_error_could_not_open),
                    type = BroadcastMessage.Type.ERROR,
                )
                Start.NotStarted
            }
            // The app locked while the file was loading.
            openWithHandler.locked.value -> {
                CoreLogger.i(LogTag.DEFAULT, "Open with: not started (locked)")
                Start.NotStarted
            }
            else -> {
                openWithHandler.start(viewModelScope, driveLink)
                Start.Started(driveLink)
            }
        }
    }

    private suspend fun notStartedReason(): String? = when {
        restored -> "restored"
        openWithHandler.locked.value -> "locked"
        !isOpenWithEnabled() -> "disabled"
        else -> null
    }

    /** The cached flag: the options sheet that offered Open with has just refreshed it. */
    private suspend fun isOpenWithEnabled(): Boolean =
        getFeatureFlag(driveAndroidOpenWith(userId), refresh = { false }).on

    private sealed interface Start {
        /** Still deciding, or loading the file. */
        data object Pending : Start

        /** Restored, disabled, locked, or the file could not be found: the dialog closes. */
        data object NotStarted : Start

        data class Started(val driveLink: DriveLink.File) : Start
    }

    private companion object {
        const val KEY_CREATED = "open_with_created"
        val INITIAL = OpenWithDialogViewState(title = "", openWith = OpenWithViewState.Idle, isDone = false)
        val CLOSING = OpenWithDialogViewState(title = "", openWith = OpenWithViewState.Idle, isDone = true)
    }
}
