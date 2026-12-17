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

package me.proton.core.drive.test.usecase

import kotlinx.coroutines.test.runTest
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.drive.sdk.entity.LegacyNodeUid
import me.proton.drive.sdk.entity.NodeUid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TestUpdateEventActionTest {

    private val updateEventAction = TestUpdateEventAction()
    private val userId = UserId("user-id")
    private val nodeUid = LegacyNodeUid(volumeId = "volume-id", linkId = "link-id")

    @Test
    fun `the node overload records the node and runs the block in the scope of its volume`() = runTest {
        val scope = updateEventAction(userId, nodeUid) { updateEventAction.volumeScope }

        assertEquals(listOf<NodeUid>(nodeUid), updateEventAction.nodeUidRequests)
        assertEquals(userId to VolumeId("volume-id"), scope)
        assertNull(updateEventAction.volumeScope)
    }

    @Test
    fun `the volume overload records no node`() = runTest {
        updateEventAction(userId, VolumeId("volume-id")) {}

        assertEquals(emptyList<NodeUid>(), updateEventAction.nodeUidRequests)
    }
}
