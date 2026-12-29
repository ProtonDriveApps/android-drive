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

package me.proton.core.drive.test.handler

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.upload.domain.entity.UploadSourceResult
import me.proton.core.drive.upload.domain.handler.UploadSourceHandler
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TestUploadSourceHandler @Inject constructor() : UploadSourceHandler {

    val calls: MutableList<Call> = CopyOnWriteArrayList()

    var failure: Throwable? = null

    var onCall: suspend (Call) -> Unit = {}

    fun suspendUntilCancelled(): CompletableDeferred<Unit> {
        val reporting = CompletableDeferred<Unit>()
        onCall = {
            reporting.complete(Unit)
            awaitCancellation()
        }
        return reporting
    }

    override suspend fun onUploadFinished(
        userId: UserId,
        uriString: String,
        result: UploadSourceResult,
    ) {
        val call = Call(userId, uriString, result)
        calls += call
        onCall(call)
        failure?.let { error -> throw error }
    }

    data class Call(val userId: UserId, val uriString: String, val result: UploadSourceResult)
}
