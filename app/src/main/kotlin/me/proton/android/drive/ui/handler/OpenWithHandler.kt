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
package me.proton.android.drive.ui.handler

import android.content.Context
import androidx.annotation.StringRes
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import me.proton.android.drive.lock.domain.manager.AppLockManager
import me.proton.android.drive.ui.component.OpenWithLauncher
import me.proton.android.drive.ui.viewstate.OpenWithLaunchResult
import me.proton.android.drive.ui.viewstate.OpenWithRequest
import me.proton.android.drive.ui.viewstate.OpenWithViewState
import me.proton.android.drive.ui.viewstate.isRunning
import me.proton.android.drive.usecase.ReportOpenWithNoApp
import me.proton.core.drive.base.domain.coroutines.ApplicationScope
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.documentsprovider.domain.usecase.GetFileUri
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.usecase.GetAlternativeMimeType
import me.proton.core.drive.drivelink.domain.usecase.GetMimeType
import me.proton.core.drive.drivelink.download.domain.extension.revisionContext
import me.proton.core.drive.drivelink.download.domain.usecase.GetFile
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import me.proton.core.drive.i18n.R as I18N

/**
 * Gets a file ready to be opened with another app: downloads its current version when it is not on
 * the device, and handles the outcome of the launch. Like "Send a copy" and Download, it does not
 * check the file's signature. It runs in the scope of the ViewModel that drives it; the UI launches
 * the file with [OpenWithLauncher] when the state is [OpenWithViewState.Launch].
 */
class OpenWithHandler @Inject constructor(
    @ApplicationContext private val appContext: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val getFile: GetFile,
    private val getFileUri: GetFileUri,
    private val getMimeType: GetMimeType,
    private val getAlternativeMimeType: GetAlternativeMimeType,
    private val broadcastMessages: BroadcastMessages,
    private val reportOpenWithNoApp: ReportOpenWithNoApp,
    private val appLockManager: AppLockManager,
) {
    private val mutableState = MutableStateFlow<OpenWithViewState>(OpenWithViewState.Idle)
    val state: StateFlow<OpenWithViewState> = mutableState.asStateFlow()

    /** Whether app lock is shown; [OpenWithLauncher] waits for the unlock before launching. */
    val locked: StateFlow<Boolean> = appLockManager.locked

    private var job: Job? = null

    /** Whether a run is in progress: preparing, downloading, or waiting to launch. */
    val isRunning: Boolean get() = mutableState.value.isRunning

    /** Starts getting [driveLink] ready; ignored while a previous run is still in progress. */
    fun start(scope: CoroutineScope, driveLink: DriveLink.File) {
        if (isRunning) return
        job = launchRun(scope, driveLink)
    }

    /** Whether the app is locked now, asked of the lock itself rather than of [locked]. */
    suspend fun isLocked(): Boolean = appLockManager.isLocked()

    /** Stops the run without opening anything; a file kept offline keeps syncing. */
    fun cancel() {
        job?.cancel()
        job = null
        mutableState.value = OpenWithViewState.Idle
    }

    /** Called by the UI once it tried to launch [OpenWithViewState.Launch]. */
    fun onLaunchResult(result: OpenWithLaunchResult) {
        val state = mutableState.value as? OpenWithViewState.Launch ?: return
        job?.cancel()
        job = null
        mutableState.value = OpenWithViewState.Idle
        when (result) {
            OpenWithLaunchResult.LAUNCHED -> Unit
            OpenWithLaunchResult.NO_APP -> {
                showError(state.request.driveLink, I18N.string.open_with_error_no_app)
                // Not tied to the caller's scope, so the report survives the screen closing.
                applicationScope.launch {
                    reportOpenWithNoApp(state.request.driveLink, state.request.mimeType)
                }
            }
            OpenWithLaunchResult.FAILED ->
                showError(state.request.driveLink, I18N.string.open_with_error_could_not_open)
        }
    }

    private fun launchRun(scope: CoroutineScope, driveLink: DriveLink.File): Job {
        mutableState.value = OpenWithViewState.Preparing
        return scope.launch {
            val showProgress = launch {
                delay(PROGRESS_DELAY)
                mutableState.compareAndSet(OpenWithViewState.Preparing, OpenWithViewState.Downloading(null))
            }
            // Everything the run does is guarded: it runs in the host's scope (a viewModelScope
            // without exception handler), where an uncaught exception would crash the app.
            try {
                val result = run(driveLink)
                // The file is ready or the run failed: no progress from here.
                showProgress.cancel()
                mutableState.value = result
            } catch (e: CancellationException) {
                // cancel() and onLaunchResult() already left the run. A cancellation from anywhere
                // else must not leave it running, or the next start() would be ignored.
                val self = coroutineContext.job
                if ((job === self || job == null) && mutableState.value.isInProgress) {
                    job = null
                    mutableState.value = OpenWithViewState.Idle
                }
                throw e
            } catch (e: Exception) {
                CoreLogger.w(LogTag.DEFAULT, e, "Open with failed for ${driveLink.id.id.logId()}")
                mutableState.value = fail(driveLink, OpenWithViewState.Failed.Reason.OTHER)
            } finally {
                showProgress.cancel()
            }
        }
    }

    private suspend fun run(driveLink: DriveLink.File): OpenWithViewState {
        val fileState = getFile(driveLink.revisionContext, checkSignature = false)
            .onEach { state ->
                when (state) {
                    is GetFile.State.Downloading -> mutableState.value = OpenWithViewState.Downloading(state.progress)
                    GetFile.State.Decrypting -> mutableState.value = OpenWithViewState.Downloading(null)
                    else -> Unit
                }
            }
            .first { state -> state is GetFile.State.Ready || state is GetFile.State.Error }
        return when (fileState) {
            is GetFile.State.Ready -> OpenWithViewState.Launch(driveLink.toRequest())
            GetFile.State.Error.NoConnection,
            is GetFile.State.Error.Downloading -> fail(driveLink, OpenWithViewState.Failed.Reason.DOWNLOAD)
            else -> fail(driveLink, OpenWithViewState.Failed.Reason.OTHER)
        }
    }


    private suspend fun DriveLink.File.toRequest() = OpenWithRequest(
        driveLink = this,
        uri = getFileUri(userId, id),
        mimeType = getMimeType(this),
        alternativeMimeType = getAlternativeMimeType(this),
    )

    private fun fail(driveLink: DriveLink.File, reason: OpenWithViewState.Failed.Reason): OpenWithViewState {
        CoreLogger.i(LogTag.DEFAULT, "Open with ${driveLink.id.id.logId()} failed: $reason")
        showError(
            driveLink,
            when (reason) {
                OpenWithViewState.Failed.Reason.DOWNLOAD -> I18N.string.description_file_download_failed
                OpenWithViewState.Failed.Reason.OTHER -> I18N.string.open_with_error_could_not_open
            }
        )
        return OpenWithViewState.Failed(reason)
    }

    private fun showError(driveLink: DriveLink.File, @StringRes message: Int) {
        broadcastMessages(
            userId = driveLink.userId,
            message = appContext.getString(message),
            type = BroadcastMessage.Type.ERROR,
        )
    }

    companion object {
        /** A run still preparing after this long shows indeterminate progress, e.g. a queued download. */
        val PROGRESS_DELAY = 300.milliseconds
    }
}

/** Preparing or downloading: what a cancelled run may leave behind. */
private val OpenWithViewState.isInProgress: Boolean
    get() = this == OpenWithViewState.Preparing || this is OpenWithViewState.Downloading
