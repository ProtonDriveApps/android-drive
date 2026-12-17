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
package me.proton.core.drive.linknode.domain.entity

import me.proton.core.drive.link.domain.entity.NodeContext

/** A node and its ancestry by node uid, the counterpart of [LinkNode]. */
data class NodeContextNode(
    val parent: NodeContextNode? = null,
    val nodeContext: NodeContext,
) {
    /** Out of the constructor on purpose: in equals it would close the cycle with [parent]. */
    var child: NodeContextNode? = null

    val root: NodeContextNode = parent?.root ?: this
}
