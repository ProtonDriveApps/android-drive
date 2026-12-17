/*
 * Copyright (c) 2026 Proton AG.
 * This file is part of Proton Core.
 *
 * Proton Core is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Core is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Core.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.core.drive.test.sdk

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import me.proton.drive.sdk.CancellationTokenSource
import me.proton.drive.sdk.ProgressUpdate
import me.proton.drive.sdk.UploadController
import me.proton.drive.sdk.entity.UploadResult

/** State-based [UploadController]; [awaitCompletion] waits for [completion], override a member to fail. */
open class TestUploadController : UploadController {

    /** Emitted as [progressFlow]. */
    val progress: MutableStateFlow<ProgressUpdate?> = MutableStateFlow(null)

    /** Complete it with the result to finish the upload, or complete it exceptionally to fail [awaitCompletion]. */
    val completion: CompletableDeferred<UploadResult> = CompletableDeferred()

    var paused: Boolean = false
    var tryResumeCount: Int = 0
        private set
    var cancelled: Boolean = false
        private set
    var disposed: Boolean = false
        private set
    var closed: Boolean = false
        private set

    override val progressFlow: Flow<ProgressUpdate?> get() = progress

    // The SDK's CancellationTokenSource has an internal constructor; cancel() is faked instead.
    override val cancellationTokenSource: CancellationTokenSource
        get() = notFaked(OWNER, "cancellationTokenSource")

    // Not await(): its stack trace recovery rethrows a copy whose cause is the error, which hides the error's cause.
    @OptIn(ExperimentalCoroutinesApi::class)
    override suspend fun awaitCompletion(): UploadResult {
        completion.join()
        completion.getCompletionExceptionOrNull()?.let { error -> throw error }
        return completion.getCompleted()
    }

    override suspend fun pause() {
        paused = true
    }

    override suspend fun tryResume(coroutineScope: CoroutineScope): Boolean {
        tryResumeCount++
        return paused.also { paused = false }
    }

    override suspend fun isPaused(): Boolean = paused

    override suspend fun cancel() {
        cancelled = true
    }

    override suspend fun dispose() {
        disposed = true
    }

    override fun close() {
        closed = true
    }

    private companion object {
        const val OWNER = "TestUploadController"
    }
}
