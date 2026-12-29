/*
 * Copyright (c) 2022-2023 Proton AG.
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
package me.proton.core.drive.announce.event.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.announce.event.domain.handler.EventHandler
import me.proton.core.drive.base.domain.log.LogTag.ANNOUNCE_EVENT
import me.proton.core.drive.base.domain.usecase.ReportError
import me.proton.core.drive.base.domain.util.coRunCatchingException
import javax.inject.Inject

class AnnounceEvent @Inject constructor(
    private val eventHandlers: @JvmSuppressWildcards Set<EventHandler>,
    private val reportError: ReportError,
) {
    suspend operator fun invoke(
        userId: UserId,
        event: Event,
    ) = coRunCatchingException {
        eventHandlers.forEach { handler ->
            coRunCatchingException {
                handler.onEvent(userId, event)
            }.onFailure { error ->
                reportError(
                    tag = ANNOUNCE_EVENT,
                    error = error,
                    message = "Error during broadcast of ${event.id} to $handler"
                )
            }
        }
    }

    suspend operator fun invoke(
        userId: UserId,
        events: List<Event>,
    ) = coRunCatchingException {
        eventHandlers.forEach { handler ->
            coRunCatchingException {
                handler.onEvents(userId, events)
            }.onFailure { error ->
                reportError(
                    tag = ANNOUNCE_EVENT,
                    error = error,
                    message = "Error during broadcast of events to $handler"
                )
            }
        }
    }

    suspend operator fun invoke(
        event: Event,
    ) = coRunCatchingException {
        eventHandlers.forEach { handler ->
            coRunCatchingException {
                handler.onEvent(event)
            }.onFailure { error ->
                reportError(
                    tag = ANNOUNCE_EVENT,
                    error = error,
                    message = "Error during broadcast of ${event.id} to $handler"
                )
            }
        }
    }
}
