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
package me.proton.core.drive.linknode.domain.extension

import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.linknode.domain.entity.NodeContextNode
import me.proton.drive.sdk.entity.NodeUid

val NodeContextNode.ancestors: Sequence<NodeContextNode>
    get() = sequenceOf { parent }

val NodeContextNode.descendants: Sequence<NodeContextNode>
    get() = sequenceOf { child }

val NodeContextNode.ancestorContexts: List<NodeContext>
    get() = ancestors.map { node -> node.nodeContext }.toList()

val NodeContextNode.ancestorUids: Set<NodeUid>
    get() = ancestors.map { node -> node.nodeContext.nodeUid }.toSet()

/** The ancestors of every path. "Is any ancestor X" is only correct across all of them. */
val List<NodeContextNode>.ancestorUids: Set<NodeUid>
    get() = flatMapTo(mutableSetOf()) { node -> node.ancestorUids }

private inline fun NodeContextNode.sequenceOf(
    crossinline nextNode: NodeContextNode.() -> NodeContextNode?,
) = sequence {
    var current = nextNode()
    while (current != null) {
        yield(current)
        current = current.nextNode()
    }
}
