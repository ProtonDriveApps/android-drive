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
package me.proton.android.drive.ui.component

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.AndroidRuntimeException
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import me.proton.android.drive.ui.viewstate.OpenWithLaunchResult
import me.proton.android.drive.ui.viewstate.OpenWithRequest
import me.proton.android.drive.ui.viewstate.OpenWithViewState
import me.proton.core.drive.base.domain.entity.FileTypeCategory
import me.proton.core.drive.base.domain.entity.toFileTypeCategory
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.util.kotlin.CoreLogger
import me.proton.core.drive.i18n.R as I18N

/**
 * Launches the system chooser for [OpenWithViewState.Launch] and reports the result. It only launches
 * while the screen is at least started and the app is not [locked], so a file that became ready
 * while the app was in the background opens when the user returns, and only once the app is
 * unlocked: app lock draws over the screen without stopping it, and the chooser would otherwise
 * open on top of the lock and hand the file over. [locked] publishes a lock only after the app
 * locked, so [isLocked], which asks the lock itself, is checked again right before handing over.
 */
@Composable
fun OpenWithLauncher(
    state: StateFlow<OpenWithViewState>,
    locked: StateFlow<Boolean>,
    isLocked: suspend () -> Boolean,
    onLaunchResult: (OpenWithLaunchResult) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnLaunchResult by rememberUpdatedState(onLaunchResult)
    val currentIsLocked by rememberUpdatedState(isLocked)
    LaunchedEffect(state, locked, lifecycleOwner, context) {
        // A lock and unlock while the host still holds the same Launch must not hand it over twice.
        var launched: OpenWithViewState.Launch? = null
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            combine(state, locked) { openWith, isLocked -> openWith.takeUnless { isLocked } }
                .filterIsInstance<OpenWithViewState.Launch>()
                .filter { launch -> launch !== launched }
                .collect { launch ->
                    // Locked but not published yet: wait, the unlock brings this Launch back.
                    if (currentIsLocked()) return@collect
                    // Asking the lock suspends; the run may have been cancelled meanwhile.
                    if (state.value !== launch) return@collect
                    launched = launch
                    currentOnLaunchResult(context.launchOpenWith(launch.request))
                }
        }
    }
}

/**
 * Hands [request] to an app the user picks in the system chooser, with temporary read-only access.
 * The chooser is shown even when a single app can open the file, so the user sees which app got it.
 * A file is also offered to the apps for [OpenWithRequest.alternativeMimeType], and a text file to
 * the apps that open plain text.
 * Never shows an empty chooser: when no installed app can open the file, returns
 * [OpenWithLaunchResult.NO_APP] without launching anything.
 */
internal fun Context.launchOpenWith(request: OpenWithRequest): OpenWithLaunchResult {
    val intent = request.viewIntent(request.mimeType)
    val alternateIntents = request.alternateMimeTypes.map { mimeType -> request.viewIntent(mimeType) }
    // Resolves with MATCH_DEFAULT_ONLY, as the chooser does, within the manifest's <queries>.
    if ((listOf(intent) + alternateIntents).none { it.resolveActivity(packageManager) != null }) {
        return OpenWithLaunchResult.NO_APP
    }
    val chooser = Intent.createChooser(intent, getString(I18N.string.open_with_action))
        .putExtra(Intent.EXTRA_AUTO_LAUNCH_SINGLE_CHOICE, false)
    if (alternateIntents.isNotEmpty()) {
        // The chooser merges these apps with the ones for the file's own type.
        chooser.putExtra(Intent.EXTRA_ALTERNATE_INTENTS, alternateIntents.toTypedArray())
    }
    return runCatching { startActivity(chooser) }
        .fold(
            onSuccess = { OpenWithLaunchResult.LAUNCHED },
            onFailure = { error ->
                if (!error.isChooserFailure) throw error
                CoreLogger.w(LogTag.DEFAULT, error, "Open with could not start the chooser")
                OpenWithLaunchResult.FAILED
            }
        )
}

private fun OpenWithRequest.viewIntent(mimeType: String): Intent = Intent(Intent.ACTION_VIEW)
    .setDataAndType(uri, mimeType)
    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

/**
 * The other types the file is offered as: the one for its extension, and plain text for a text
 * file. Each type once, and never the file's own type.
 */
private val OpenWithRequest.alternateMimeTypes: List<String>
    get() = listOfNotNull(
        alternativeMimeType,
        MIME_TYPE_TEXT_PLAIN.takeIf { mimeType.isViewableAsPlainText },
    ).distinct().filter { type -> type != mimeType }

/**
 * Any text type but plain text itself, and the other types the app treats as text or XML, such as
 * JSON or XML. Any app that opens plain text can show them. Parameters such as `charset` are
 * ignored. Apps match mime types case-sensitively, so only the exact `text/plain` needs no
 * alternative: another spelling of it is offered as `text/plain` too.
 */
private val String.isViewableAsPlainText: Boolean
    get() = this != MIME_TYPE_TEXT_PLAIN && substringBefore(';').trim().let { type ->
        type.startsWith("text/", ignoreCase = true) ||
            type.toFileTypeCategory() in setOf(FileTypeCategory.Text, FileTypeCategory.Xml)
    }

private const val MIME_TYPE_TEXT_PLAIN = "text/plain"

/** What starting the chooser can fail with; anything else is a bug and is rethrown. */
private val Throwable.isChooserFailure: Boolean
    get() = this is ActivityNotFoundException || this is SecurityException || this is AndroidRuntimeException
