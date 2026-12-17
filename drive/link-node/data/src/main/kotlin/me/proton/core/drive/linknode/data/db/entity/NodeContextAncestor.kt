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
package me.proton.core.drive.linknode.data.db.entity

import androidx.room.ColumnInfo
import me.proton.core.drive.base.data.db.Column.LINK_ID
import me.proton.core.drive.base.data.db.Column.PARENT_ID
import me.proton.core.drive.base.data.db.Column.TYPE
import me.proton.core.drive.base.data.db.Column.VOLUME_ID
import me.proton.core.drive.base.data.db.Column.VOLUME_TYPE

/** Just enough of a link to build a `NodeContext`. No share: the SDK has none to give. */
data class NodeContextAncestor(
    @ColumnInfo(name = LINK_ID)
    val linkId: String,
    @ColumnInfo(name = TYPE)
    val type: Long,
    @ColumnInfo(name = PARENT_ID)
    val parentId: String?,
    @ColumnInfo(name = VOLUME_ID)
    val volumeId: String,
    @ColumnInfo(name = VOLUME_TYPE)
    val volumeType: Long,
)
