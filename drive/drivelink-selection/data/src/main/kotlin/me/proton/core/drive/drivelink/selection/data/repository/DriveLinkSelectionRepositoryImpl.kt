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
package me.proton.core.drive.drivelink.selection.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.drivelink.data.extension.toDriveLinks
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.selection.data.db.DriveLinkSelectionDatabase
import me.proton.core.drive.drivelink.selection.data.db.entity.LinkIdEntity
import me.proton.core.drive.drivelink.selection.data.extension.toLinkId
import me.proton.core.drive.drivelink.selection.data.extension.toSelectedLinkId
import me.proton.core.drive.drivelink.selection.data.extension.toSelectedTrashedLinkId
import me.proton.core.drive.drivelink.selection.domain.entity.SelectedLinkId
import me.proton.core.drive.drivelink.selection.domain.entity.SelectedTrashedLinkId
import me.proton.core.drive.drivelink.selection.domain.repository.DriveLinkSelectionRepository
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.domain.entity.ParentId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.link.selection.domain.entity.SelectionId
import me.proton.core.drive.volume.domain.entity.VolumeId
import javax.inject.Inject

class DriveLinkSelectionRepositoryImpl @Inject constructor(
    private val db: DriveLinkSelectionDatabase,
    private val configurationProvider: ConfigurationProvider,
) : DriveLinkSelectionRepository {

    override fun getSelectedDriveLinks(selectionId: SelectionId): Flow<List<DriveLink>> =
        db.driveLinkSelectionDao.getSelectedLinks(selectionId).map { entities ->
            entities.toDriveLinks()
        }

    override fun getSelectedLinkIds(selectionId: SelectionId): Flow<List<SelectedLinkId>> =
        db.driveLinkSelectionDao.getSelectedLinkIds(selectionId).map { entities ->
            entities.mapNotNull { entity -> entity.toSelectedLinkId() }
        }

    override fun getSelectedTrashedDriveLinks(selectionId: SelectionId): Flow<List<DriveLink>> =
        db.driveLinkSelectionDao.getSelectedTrashedLinks(selectionId).map { entities ->
            entities.toDriveLinks()
        }

    override fun getSelectedTrashedLinkIds(selectionId: SelectionId): Flow<List<SelectedTrashedLinkId>> =
        db.driveLinkSelectionDao.getSelectedTrashedLinkIds(selectionId).map { entities ->
            entities.mapNotNull { entity -> entity.toSelectedTrashedLinkId() }
        }

    override suspend fun selectAll(
        parentId: ParentId,
        selectionId: SelectionId?,
        linkIdFilter: (LinkId) -> Boolean,
        selectLinks: suspend (SelectionId?, List<LinkId>) -> Result<SelectionId>,
    ) = selectPages(selectionId, linkIdFilter, selectLinks) { limit, offset ->
        db.driveLinkSelectionDao.getChildLinkIds(
            userId = parentId.userId,
            shareId = parentId.shareId.id,
            parentId = parentId.id,
            limit = limit,
            offset = offset,
        )
    }

    override suspend fun selectAllTrashed(
        userId: UserId,
        volumeId: VolumeId,
        selectionId: SelectionId?,
        selectLinks: suspend (SelectionId?, List<LinkId>) -> Result<SelectionId>,
    ) = selectPages(selectionId, { true }, selectLinks) { limit, offset ->
        db.driveLinkSelectionDao.getTrashedLinkIds(
            userId = userId,
            volumeId = volumeId.id,
            limit = limit,
            offset = offset,
        )
    }

    private suspend fun selectPages(
        selectionId: SelectionId?,
        linkIdFilter: (LinkId) -> Boolean,
        selectLinks: suspend (SelectionId?, List<LinkId>) -> Result<SelectionId>,
        getPage: suspend (limit: Int, offset: Int) -> List<LinkIdEntity>,
    ) {
        val pageSize = configurationProvider.dbPageSize
        var id = selectionId
        db.inTransaction {
            var pageIndex = 0
            while (true) {
                val page = getPage(pageSize, pageIndex++ * pageSize)
                if (page.isEmpty()) {
                    break
                }
                // A page the filter empties is not the end of the links.
                val linkIds = page.mapNotNull { entity -> entity.toLinkId() }.filter(linkIdFilter)
                if (linkIds.isNotEmpty()) {
                    id = selectLinks(
                        id,
                        linkIds,
                    ).getOrNull()
                }
            }
        }
    }
}
