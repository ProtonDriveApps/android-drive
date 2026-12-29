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

package me.proton.core.drive.pending.upload.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import me.proton.core.account.data.entity.AccountEntity
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.base.data.db.Column
import me.proton.core.drive.base.data.db.Column.CREATED_AT
import me.proton.core.drive.base.data.db.Column.DESTINATION_FOLDER_ID
import me.proton.core.drive.base.data.db.Column.DESTINATION_SHARE_ID
import me.proton.core.drive.base.data.db.Column.ID
import me.proton.core.drive.base.data.db.Column.IS_COMPLETE
import me.proton.core.drive.base.data.db.Column.LAST_OUTCOME
import me.proton.core.drive.base.data.db.Column.LAST_REASON
import me.proton.core.drive.base.data.db.Column.MIME_TYPE
import me.proton.core.drive.base.data.db.Column.NAME
import me.proton.core.drive.base.data.db.Column.ORIGIN
import me.proton.core.drive.base.data.db.Column.SIZE
import me.proton.core.drive.base.data.db.Column.USER_ID
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload

@Entity(
    primaryKeys = [USER_ID, ID],
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = [Column.Core.USER_ID],
            childColumns = [USER_ID],
            onDelete = ForeignKey.CASCADE
        ),
    ],
)
data class PendingUploadEntity(
    @ColumnInfo(name = USER_ID)
    val userId: UserId,
    @ColumnInfo(name = ID)
    val id: String,
    @ColumnInfo(name = NAME)
    val name: String,
    @ColumnInfo(name = MIME_TYPE)
    val mimeType: String,
    @ColumnInfo(name = SIZE)
    val size: Long,
    @ColumnInfo(name = ORIGIN)
    val origin: PendingUpload.Origin,
    @ColumnInfo(name = DESTINATION_SHARE_ID)
    val destinationShareId: String?,
    @ColumnInfo(name = DESTINATION_FOLDER_ID)
    val destinationFolderId: String?,
    @ColumnInfo(name = CREATED_AT)
    val createdAt: Long,
    @ColumnInfo(name = IS_COMPLETE)
    val isComplete: Boolean,
    @ColumnInfo(name = LAST_OUTCOME)
    val lastOutcome: PendingUpload.Outcome?,
    @ColumnInfo(name = LAST_REASON)
    val lastReason: Event.Upload.Reason?,
)
