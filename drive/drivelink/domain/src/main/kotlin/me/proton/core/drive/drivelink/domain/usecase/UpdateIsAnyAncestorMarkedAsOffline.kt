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
package me.proton.core.drive.drivelink.domain.usecase

import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.linkoffline.domain.usecase.IsLinkOrAnyAncestorMarkedAsOffline
import javax.inject.Inject

class UpdateIsAnyAncestorMarkedAsOffline @Inject constructor(
    private val isLinkOrAnyAncestorMarkedAsOffline: IsLinkOrAnyAncestorMarkedAsOffline,
) {
    suspend operator fun invoke(driveLinks: List<DriveLink>): List<DriveLink> {
        val parentsMarkedOffline = driveLinks
            .groupBy { driveLink -> driveLink.parentId }
            .mapNotNull { (parentId, links) ->
                parentId?.let {
                    parentId to isLinkOrAnyAncestorMarkedAsOffline(
                        parentId.userId,
                        parentId.nodeUid(links.first().volumeId),
                    )
                }
            }
            .toMap()
        return driveLinks.map { driveLink ->
            when (driveLink) {
                is DriveLink.File -> driveLink.copy(
                    isAnyAncestorMarkedAsOffline = parentsMarkedOffline[driveLink.parentId] == true
                )
                is DriveLink.Folder -> driveLink.copy(
                    isAnyAncestorMarkedAsOffline = parentsMarkedOffline[driveLink.parentId] == true
                )
                is DriveLink.Album -> driveLink.copy(
                    isAnyAncestorMarkedAsOffline = parentsMarkedOffline[driveLink.parentId] == true
                )
            }
        }
    }
}
