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

package me.proton.core.drive.base.domain.util

// crossinline: a non-local return would skip the cleanup, or from the cleanup the rethrow.
/** try/finally that keeps [block]'s error and adds [cleanup]'s to it as suppressed. */
suspend inline fun tryFinally(crossinline block: suspend () -> Unit, crossinline cleanup: suspend () -> Unit) {
    val failure = runCatching { block() }.exceptionOrNull() ?: return cleanup()
    // Not failure::addSuppressed: that binds to Throwable's member, which rejects self-suppression.
    runCatching { cleanup() }.exceptionOrNull()?.let { failure.addSuppressed(it) }
    throw failure
}
