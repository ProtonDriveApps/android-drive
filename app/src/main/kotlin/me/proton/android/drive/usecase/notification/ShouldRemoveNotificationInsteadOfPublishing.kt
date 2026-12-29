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

package me.proton.android.drive.usecase.notification

import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.announce.event.domain.entity.Event.PendingUpload.State
import me.proton.core.drive.base.domain.extension.requireIsInstance
import me.proton.core.drive.notification.domain.entity.NotificationId
import me.proton.core.drive.notification.domain.repository.NotificationRepository
import javax.inject.Inject

class ShouldRemoveNotificationInsteadOfPublishing @Inject constructor(
    private val notificationRepository: NotificationRepository,
) {
    suspend operator fun invoke(
        notificationId: NotificationId,
        events: List<Event>,
    ): Boolean {
        val pendingUploads = events.filterIsInstance<Event.PendingUpload>()
        val onlyResolved = pendingUploads.isNotEmpty() && pendingUploads.size == events.size &&
            pendingUploads.all { event -> event.state == State.RESOLVED }
        if (!onlyResolved) return false
        val resolvedIds = pendingUploads.map { event -> event.id }.toSet()
        return notificationRepository.getAllNotificationEvents(notificationId = requireIsInstance(notificationId))
            .filterIsInstance<Event.PendingUpload>()
            .filterNot { stored -> stored.id in resolvedIds }
            .all { stored -> stored.state == State.RESOLVED }
    }
}
