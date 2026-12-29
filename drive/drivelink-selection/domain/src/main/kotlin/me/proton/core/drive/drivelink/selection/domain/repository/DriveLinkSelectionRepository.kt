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
package me.proton.core.drive.drivelink.selection.domain.repository

import kotlinx.coroutines.flow.Flow
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.selection.domain.entity.SelectedLinkId
import me.proton.core.drive.drivelink.selection.domain.entity.SelectedTrashedLinkId
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.domain.entity.ParentId
import me.proton.core.drive.link.selection.domain.entity.SelectionId
import me.proton.core.drive.volume.domain.entity.VolumeId

interface DriveLinkSelectionRepository {

    fun getSelectedDriveLinks(selectionId: SelectionId): Flow<List<DriveLink>>

    /**
     * Ids of the selected links that are not trashed, with their parent ids, without loading the
     * links themselves.
     */
    fun getSelectedLinkIds(selectionId: SelectionId): Flow<List<SelectedLinkId>>

    /**
     * Selects every child of [parentId] that is not trashed and matches [linkIdFilter], page by
     * page, in one transaction.
     */
    suspend fun selectAll(
        parentId: ParentId,
        selectionId: SelectionId?,
        linkIdFilter: (LinkId) -> Boolean,
        selectLinks: suspend (SelectionId?, List<LinkId>) -> Result<SelectionId>,
    )

    /** The selected links that are trashed and not being restored or deleted. */
    fun getSelectedTrashedDriveLinks(selectionId: SelectionId): Flow<List<DriveLink>>

    /**
     * Ids of the selected links that are trashed and not being restored or deleted, with the
     * volume of their trash state, without loading the links themselves.
     */
    fun getSelectedTrashedLinkIds(selectionId: SelectionId): Flow<List<SelectedTrashedLinkId>>

    /**
     * Selects every link of [volumeId] that is trashed and not being restored or deleted, page by
     * page, in one transaction.
     */
    suspend fun selectAllTrashed(
        userId: UserId,
        volumeId: VolumeId,
        selectionId: SelectionId?,
        selectLinks: suspend (SelectionId?, List<LinkId>) -> Result<SelectionId>,
    )
}
