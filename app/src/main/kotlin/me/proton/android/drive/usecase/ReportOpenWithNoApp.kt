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
package me.proton.android.drive.usecase

import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.announce.event.domain.usecase.AnnounceEvent
import me.proton.core.drive.base.domain.usecase.GetReportedExtension
import me.proton.core.drive.base.domain.usecase.GetReportedMimeType
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.extension.isNameEncrypted
import me.proton.core.drive.link.domain.extension.userId
import javax.inject.Inject

/**
 * Reports to Sentry that no installed app can open [DriveLink.File] with a mime type. Only the
 * reportable forms of the mime type and the extension are sent, never the name, path, URI or any ID.
 */
class ReportOpenWithNoApp @Inject constructor(
    private val getReportedMimeType: GetReportedMimeType,
    private val getReportedExtension: GetReportedExtension,
    private val announceEvent: AnnounceEvent,
) {
    suspend operator fun invoke(driveLink: DriveLink.File, mimeType: String) {
        announceEvent(
            userId = driveLink.userId,
            event = Event.Sentry.OpenWithNoApp(
                mimeType = getReportedMimeType(mimeType),
                extension = getReportedExtension(driveLink.name.takeUnless { driveLink.isNameEncrypted }),
            ),
        )
    }
}
