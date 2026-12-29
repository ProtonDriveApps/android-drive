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

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import me.proton.android.drive.extension.deepLinkBaseUrl
import me.proton.android.drive.ui.navigation.Screen
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.announce.event.domain.entity.Event.PendingUpload.State
import me.proton.core.drive.notification.domain.entity.NotificationId
import javax.inject.Inject
import me.proton.core.drive.i18n.R as I18N

class PendingUploadNotificationBuilder @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val commonBuilder: CommonNotificationBuilder,
    private val contentIntent: CreateContentPendingIntent,
) {
    operator fun invoke(
        notificationId: NotificationId.User,
        events: List<Event.PendingUpload>,
    ): NotificationCompat.Builder? {
        val failed = events.count { event -> event.state == State.FAILED }
        val cancelled = events.count { event -> event.state == State.CANCELLED }
        if (failed + cancelled == 0) return null
        return commonBuilder(notificationId, events.first())
            .setContentTitle(title(failed, cancelled))
            .setContentText(appContext.getString(I18N.string.pending_uploads_notification_text))
            .setContentIntent(notificationId)
    }

    private fun title(failed: Int, cancelled: Int): String {
        val title = when {
            cancelled == 0 -> I18N.plurals.pending_uploads_notification_title_failed
            failed == 0 -> I18N.plurals.pending_uploads_notification_title_cancelled
            else -> I18N.plurals.pending_uploads_notification_title_failed_or_cancelled
        }
        return appContext.resources.getQuantityString(title, failed + cancelled, failed + cancelled)
    }

    private fun NotificationCompat.Builder.setContentIntent(
        notificationId: NotificationId.User,
    ): NotificationCompat.Builder = setContentIntent(
        contentIntent(
            notificationId = notificationId,
            uri = "${appContext.deepLinkBaseUrl}/${Screen.PendingUploads(notificationId.channel.userId)}".toUri(),
        )
    )
}
