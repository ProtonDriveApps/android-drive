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

package me.proton.core.drive.test.sdk

import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import me.proton.core.drive.db.test.driveDatabase
import me.proton.core.drive.db.test.file
import me.proton.core.drive.db.test.folder
import me.proton.core.drive.db.test.mainShareId
import me.proton.core.drive.db.test.myFiles
import me.proton.core.drive.db.test.photo
import me.proton.core.drive.db.test.photoShareId
import me.proton.core.drive.link.data.db.entity.LinkFilePropertiesEntity
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.test.DriveRule
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.drive.sdk.entity.FileNode
import me.proton.drive.sdk.entity.Node
import me.proton.drive.sdk.entity.PhotoNode
import me.proton.drive.sdk.entity.PhotoTag
import me.proton.drive.sdk.entity.ScopeId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
class SdkSeedingTest {

    @get:Rule
    val driveRule = DriveRule(this)

    @Test
    fun `toFileNode and toFolderNode match the links the DSL seeded`() = runTest {
        lateinit var fileId: FileId
        lateinit var folderId: FolderId
        lateinit var nestedFileId: FileId
        val rootId = driveRule.db.myFiles {
            fileId = file("file-id")
            folderId = folder("folder-id") {
                nestedFileId = file("nested-file-id")
            }
        }

        assertMatchesDb(fileId, fileId.toFileNode())
        assertMatchesDb(folderId, folderId.toFolderNode())
        assertMatchesDb(nestedFileId, nestedFileId.toFileNode(parentId = folderId))
        assertMatchesDb(rootId, rootId.toFolderNode(parentId = null))
    }

    @Test
    fun `toPhotoNode matches the photo the DSL seeded and carries the tags`() = runTest {
        lateinit var photoId: FileId
        driveRule.db.photo {
            photoId = file("photo-id")
        }

        val node = photoId.toPhotoNode(tags = listOf(PhotoTag.Favorite))

        assertMatchesDb(photoId, node)
        assertEquals(listOf(PhotoTag.Favorite), node.tags)
    }

    @Test
    fun `the helpers put the event scope on the volume they are given`() {
        val volumeId = VolumeId("other-volume-id")
        val scopeId = ScopeId(volumeId.id)

        assertEquals(scopeId, FileId(photoShareId, "photo-id").toPhotoNode(volumeId).treeEventScopeId)
        assertEquals(scopeId, FileId(mainShareId, "file-id").toFileNode(volumeId).treeEventScopeId)
        assertEquals(scopeId, FolderId(mainShareId, "folder-id").toFolderNode(volumeId).treeEventScopeId)
    }

    private suspend fun assertMatchesDb(linkId: LinkId, node: Node) {
        val database = driveRule.db.driveDatabase
        val volumeId = requireNotNull(database.shareDao.get(linkId.shareId.userId, linkId.shareId.id)).volumeId
        val row = requireNotNull(
            database.linkDao.getLinkWithPropertiesFlow(linkId.shareId.userId, linkId.shareId.id, linkId.id).first()
        )

        assertEquals("$volumeId~${row.link.id}", node.uid.value)
        assertEquals(row.link.parentId?.let { parentId -> "$volumeId~$parentId" }, node.parentUid?.value)
        assertEquals(volumeId, node.treeEventScopeId.id)
        assertEquals(row.link.name, node.name.getOrThrow())
        val revisionId = (row.properties as? LinkFilePropertiesEntity)?.activeRevisionId
        val activeRevision = when (node) {
            is FileNode -> node.activeRevision
            is PhotoNode -> node.activeRevision
            else -> null
        }
        assertEquals(revisionId?.let { "$volumeId~${row.link.id}~$revisionId" }, activeRevision?.uid?.value)
    }
}
