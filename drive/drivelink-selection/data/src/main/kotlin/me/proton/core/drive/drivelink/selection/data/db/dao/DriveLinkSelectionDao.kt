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
package me.proton.core.drive.drivelink.selection.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.db.Column
import me.proton.core.drive.drivelink.data.db.dao.DriveLinkDao
import me.proton.core.drive.drivelink.data.db.entity.DriveLinkEntity
import me.proton.core.drive.drivelink.data.db.entity.DriveLinkEntity.Companion.SELECTION_PREFIX
import me.proton.core.drive.drivelink.selection.data.db.entity.LinkIdEntity
import me.proton.core.drive.drivelink.selection.data.db.entity.SelectedLinkIdEntity
import me.proton.core.drive.drivelink.selection.data.db.entity.SelectedTrashedLinkIdEntity
import me.proton.core.drive.link.data.api.entity.LinkDto
import me.proton.core.drive.link.selection.data.db.dao.LinkSelectionDao
import me.proton.core.drive.link.selection.domain.entity.SelectionId
import me.proton.core.drive.linktrash.data.db.dao.LinkTrashDao

@Dao
interface DriveLinkSelectionDao : DriveLinkDao {

    @Transaction
    @Query(
        """
        SELECT ${DriveLinkDao.DRIVE_LINK_SELECT},
            LinkSelectionEntity.${Column.SELECTION_ID} AS ${SELECTION_PREFIX}_${Column.SELECTION_ID}
        FROM ${DriveLinkDao.DRIVE_LINK_ENTITY}
          ${LinkSelectionDao.LINK_JOIN_STATEMENT}
        WHERE ${SELECTION_PREFIX}_${Column.SELECTION_ID} = :selectionId AND ${LinkTrashDao.NOT_TRASHED_CONDITION}
        """
    )
    fun getSelectedLinks(selectionId: SelectionId): Flow<List<DriveLinkEntity>>

    @Query(
        """
        SELECT $LINK_ID_SELECT,
            LinkEntity.${Column.PARENT_ID} AS ${Column.PARENT_ID},
            ParentLinkEntity.${Column.TYPE} AS ${Column.PARENT_TYPE}
        FROM LinkSelectionEntity
          JOIN LinkEntity ON
            LinkSelectionEntity.${Column.USER_ID} = LinkEntity.${Column.USER_ID} AND
            LinkSelectionEntity.${Column.SHARE_ID} = LinkEntity.${Column.SHARE_ID} AND
            LinkSelectionEntity.${Column.LINK_ID} = LinkEntity.${Column.ID}
          $LINK_ID_JOIN_STATEMENT
          LEFT JOIN LinkEntity AS ParentLinkEntity ON
            LinkEntity.${Column.USER_ID} = ParentLinkEntity.${Column.USER_ID} AND
            LinkEntity.${Column.SHARE_ID} = ParentLinkEntity.${Column.SHARE_ID} AND
            LinkEntity.${Column.PARENT_ID} = ParentLinkEntity.${Column.ID}
        WHERE
            LinkSelectionEntity.${Column.SELECTION_ID} = :selectionId AND
            ${LinkTrashDao.NOT_TRASHED_CONDITION}
        """
    )
    fun getSelectedLinkIds(selectionId: SelectionId): Flow<List<SelectedLinkIdEntity>>

    @Query(
        """
        SELECT $LINK_ID_SELECT
        FROM LinkEntity
          $LINK_ID_JOIN_STATEMENT
        WHERE
            LinkEntity.${Column.USER_ID} = :userId AND
            LinkEntity.${Column.SHARE_ID} = :shareId AND
            LinkEntity.${Column.PARENT_ID} = :parentId AND
            ${LinkTrashDao.NOT_TRASHED_CONDITION}
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getChildLinkIds(
        userId: UserId,
        shareId: String,
        parentId: String,
        limit: Int,
        offset: Int,
    ): List<LinkIdEntity>

    /** The selected links that are trashed and not being restored or deleted. */
    @Transaction
    @Query(
        """
        SELECT ${DriveLinkDao.DRIVE_LINK_SELECT},
            LinkSelectionEntity.${Column.SELECTION_ID} AS ${SELECTION_PREFIX}_${Column.SELECTION_ID}
        FROM ${DriveLinkDao.DRIVE_LINK_ENTITY}
          ${LinkSelectionDao.LINK_JOIN_STATEMENT}
        WHERE ${SELECTION_PREFIX}_${Column.SELECTION_ID} = :selectionId AND $TRASHED_IDLE_CONDITION
        """
    )
    fun getSelectedTrashedLinks(selectionId: SelectionId): Flow<List<DriveLinkEntity>>

    /** Ids of the selected links that are trashed and not being restored or deleted, with their volume. */
    @Query(
        """
        SELECT $LINK_ID_SELECT,
            LinkTrashStateEntity.${Column.VOLUME_ID} AS ${Column.VOLUME_ID}
        FROM LinkSelectionEntity
          JOIN LinkEntity ON
            LinkSelectionEntity.${Column.USER_ID} = LinkEntity.${Column.USER_ID} AND
            LinkSelectionEntity.${Column.SHARE_ID} = LinkEntity.${Column.SHARE_ID} AND
            LinkSelectionEntity.${Column.LINK_ID} = LinkEntity.${Column.ID}
          $LINK_ID_JOIN_STATEMENT
        WHERE
            LinkSelectionEntity.${Column.SELECTION_ID} = :selectionId AND
            $TRASHED_IDLE_CONDITION
        """
    )
    fun getSelectedTrashedLinkIds(selectionId: SelectionId): Flow<List<SelectedTrashedLinkIdEntity>>

    /** Ids of the links of [volumeId] that are trashed and not being restored or deleted. */
    @Query(
        """
        SELECT $LINK_ID_SELECT
        FROM LinkEntity
          $LINK_ID_JOIN_STATEMENT
        WHERE
            LinkEntity.${Column.USER_ID} = :userId AND
            ShareEntity.${Column.VOLUME_ID} = :volumeId AND
            $TRASHED_IDLE_CONDITION
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getTrashedLinkIds(
        userId: UserId,
        volumeId: String,
        limit: Int,
        offset: Int,
    ): List<LinkIdEntity>

    companion object {
        /** Trashed, and neither being restored nor being deleted. */
        const val TRASHED_IDLE_CONDITION = "LinkTrashStateEntity.state = 'TRASHED'"

        // The link type comes from the properties tables, in the order LinkWithPropertiesEntity maps them.
        const val LINK_ID_SELECT = """
            LinkEntity.${Column.USER_ID} AS ${Column.USER_ID},
            LinkEntity.${Column.SHARE_ID} AS ${Column.SHARE_ID},
            LinkEntity.${Column.ID} AS ${Column.ID},
            CASE
                WHEN LinkFolderPropertiesEntity.folder_link_id IS NOT NULL THEN ${LinkDto.TYPE_FOLDER}
                WHEN LinkFilePropertiesEntity.file_link_id IS NOT NULL THEN ${LinkDto.TYPE_FILE}
                WHEN LinkAlbumPropertiesEntity.album_link_id IS NOT NULL THEN ${LinkDto.TYPE_ALBUM}
            END AS ${Column.TYPE}
        """

        // ShareEntity is joined before the trash state, which keys on the volume.
        const val LINK_ID_JOIN_STATEMENT = """
            LEFT JOIN LinkFilePropertiesEntity ON
                LinkEntity.${Column.SHARE_ID} = LinkFilePropertiesEntity.file_share_id AND
                LinkEntity.${Column.ID} = LinkFilePropertiesEntity.file_link_id
            LEFT JOIN LinkFolderPropertiesEntity ON
                LinkEntity.${Column.SHARE_ID} = LinkFolderPropertiesEntity.folder_share_id AND
                LinkEntity.${Column.ID} = LinkFolderPropertiesEntity.folder_link_id
            LEFT JOIN LinkAlbumPropertiesEntity ON
                LinkEntity.${Column.SHARE_ID} = LinkAlbumPropertiesEntity.album_share_id AND
                LinkEntity.${Column.ID} = LinkAlbumPropertiesEntity.album_link_id
            LEFT JOIN ShareEntity ON
                LinkEntity.${Column.SHARE_ID} = ShareEntity.${Column.ID} AND
                LinkEntity.${Column.USER_ID} = ShareEntity.${Column.USER_ID}
            ${LinkTrashDao.LINK_JOIN_STATEMENT}
        """
    }
}
