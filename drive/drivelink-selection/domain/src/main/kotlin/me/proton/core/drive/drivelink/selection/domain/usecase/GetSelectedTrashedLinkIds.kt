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

package me.proton.core.drive.drivelink.selection.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import me.proton.core.drive.drivelink.selection.domain.repository.DriveLinkSelectionRepository
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.selection.domain.entity.SelectionId
import me.proton.core.drive.link.selection.domain.usecase.DeselectLinks
import me.proton.core.drive.volume.domain.entity.VolumeId
import javax.inject.Inject

class GetSelectedTrashedLinkIds @Inject constructor(
    private val repository: DriveLinkSelectionRepository,
    private val deselectLinks: DeselectLinks,
) {

    /**
     * Ids of the selected links of [volumeId] that are trashed and not being restored or deleted;
     * deselects the selected trashed links of other volumes.
     */
    operator fun invoke(selectionId: SelectionId, volumeId: VolumeId): Flow<Set<LinkId>> =
        repository.getSelectedTrashedLinkIds(selectionId)
            .map { selectedLinkIds ->
                val (inVolume, others) = selectedLinkIds.partition { selectedLinkId ->
                    selectedLinkId.volumeId == volumeId
                }
                if (others.isNotEmpty()) {
                    deselectLinks(
                        selectionId,
                        others.map { selectedLinkId -> selectedLinkId.linkId },
                    ).getOrThrow()
                }
                inVolume.map { selectedLinkId -> selectedLinkId.linkId }.toSet()
            }
}
