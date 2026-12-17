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
package me.proton.android.drive.ui.viewstate

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.drivelink.domain.entity.DriveLink

/**
 * What a file is handed over as: a read-only content [uri] with the [mimeType] the app uses for it.
 * When Android does not know that mime type as stored (not at all, or only in another spelling),
 * [alternativeMimeType] is the one for the file name's extension, whose apps are offered too.
 */
data class OpenWithRequest(
    val driveLink: DriveLink.File,
    val uri: Uri,
    val mimeType: String,
    val alternativeMimeType: String? = null,
)

sealed interface OpenWithViewState {
    /** Nothing is running. */
    data object Idle : OpenWithViewState

    /**
     * A run started and is finding out whether the file is on the device. A local copy goes to
     * [Launch] from here without [Downloading], so hosts show no progress for it.
     */
    data object Preparing : OpenWithViewState

    /** The current version is downloading; [progress] is null while it is unknown. */
    data class Downloading(val progress: Flow<Percentage>?) : OpenWithViewState

    /** The file is ready to be handed over; the UI launches it and reports an [OpenWithLaunchResult]. */
    data class Launch(val request: OpenWithRequest) : OpenWithViewState

    /** The run failed; the user has already been told why. */
    data class Failed(val reason: Reason) : OpenWithViewState {
        enum class Reason { DOWNLOAD, OTHER }
    }
}

/** Whether a run is in progress: a new start is ignored and the host keeps waiting for it to end. */
val OpenWithViewState.isRunning: Boolean
    get() = when (this) {
        OpenWithViewState.Preparing,
        is OpenWithViewState.Downloading,
        is OpenWithViewState.Launch -> true
        OpenWithViewState.Idle,
        is OpenWithViewState.Failed -> false
    }

enum class OpenWithLaunchResult { LAUNCHED, NO_APP, FAILED }
