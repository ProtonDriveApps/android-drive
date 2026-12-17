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

package me.proton.core.drive.test.provider

import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.test.runTest
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.drive.test.DriveRule
import me.proton.core.drive.test.sdk.TestProtonDriveClient
import me.proton.core.drive.volume.domain.entity.Volume
import me.proton.core.drive.volume.domain.entity.VolumeId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import javax.inject.Inject

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
class TestProtonClientProvidersTest {

    @get:Rule
    val driveRule = DriveRule(this)

    @Inject
    lateinit var driveClientProvider: TestProtonDriveClientProvider

    @Inject
    lateinit var photosClientProvider: TestProtonPhotosClientProvider

    @Inject
    lateinit var sdkClientProvider: TestProtonSdkClientProvider

    private val userId = UserId("user-id")

    @Before
    fun setUp() {
        // Tests rely on the per-test Hilt component for fresh providers instead of a reset.
        assertNotSame(previousDriveClientProvider, driveClientProvider)
        assertTrue(driveClientProvider.userIds.isEmpty())
        previousDriveClientProvider = driveClientProvider
    }

    @Test
    fun `the Drive and Photos providers hand out their fakes and record the users`() = runTest {
        assertSame(driveClientProvider.client, driveClientProvider.getOrCreate(userId).getOrThrow())
        assertSame(photosClientProvider.client, photosClientProvider.getOrCreate(userId).getOrThrow())

        assertEquals(listOf(userId), driveClientProvider.userIds)
        assertEquals(listOf(userId), photosClientProvider.userIds)
    }

    @Test
    fun `the SDK provider hands out the Drive fake for a regular volume and the Photos fake for a photo volume`() =
        runTest {
            assertSame(
                driveClientProvider.client,
                sdkClientProvider.getOrCreate(userId, Volume.Type.REGULAR).getOrThrow()
            )
            assertSame(
                photosClientProvider.client,
                sdkClientProvider.getOrCreate(userId, Volume.Type.PHOTO).getOrThrow()
            )
        }

    @Test
    fun `the SDK provider hands out the Drive fake for a link or a volume`() = runTest {
        val linkId = FileId(ShareId(userId, "share-id"), "file-id")

        assertSame(driveClientProvider.client, sdkClientProvider.getOrCreate(linkId).getOrThrow())
        assertSame(
            driveClientProvider.client,
            sdkClientProvider.getOrCreate(userId, VolumeId("volume-id")).getOrThrow()
        )
        assertEquals(listOf(userId, userId), driveClientProvider.userIds)
    }

    @Test
    fun `the SDK provider fails for an unknown volume type`() = runTest {
        assertTrue(sdkClientProvider.getOrCreate(userId, Volume.Type.UNKNOWN).isFailure)
    }

    @Test
    fun `an assigned SDK client replaces the routing for every overload`() = runTest {
        val client = TestProtonDriveClient()
        sdkClientProvider.client = client

        assertSame(client, sdkClientProvider.getOrCreate(userId, Volume.Type.REGULAR).getOrThrow())
        assertSame(client, sdkClientProvider.getOrCreate(userId, Volume.Type.PHOTO).getOrThrow())
        assertSame(client, sdkClientProvider.getOrCreate(userId, Volume.Type.UNKNOWN).getOrThrow())
        assertSame(client, sdkClientProvider.getOrCreate(FileId(ShareId(userId, "share-id"), "file-id")).getOrThrow())
        assertSame(client, sdkClientProvider.getOrCreate(userId, VolumeId("volume-id")).getOrThrow())
    }

    @Test
    fun `the SDK provider records the arguments of each overload, also with an assigned client`() = runTest {
        val linkId = FileId(ShareId(userId, "share-id"), "file-id")
        val volumeId = VolumeId("volume-id")
        val requestEveryOverload: suspend () -> Unit = {
            sdkClientProvider.getOrCreate(linkId)
            sdkClientProvider.getOrCreate(userId, Volume.Type.PHOTO)
            sdkClientProvider.getOrCreate(userId, volumeId)
        }

        requestEveryOverload()
        sdkClientProvider.client = TestProtonDriveClient()
        requestEveryOverload()

        assertEquals(listOf(linkId, linkId), sdkClientProvider.linkRequests)
        assertEquals(
            listOf(userId to Volume.Type.PHOTO, userId to Volume.Type.PHOTO),
            sdkClientProvider.volumeTypeRequests
        )
        assertEquals(listOf(userId to volumeId, userId to volumeId), sdkClientProvider.volumeIdRequests)
    }

    @Test
    fun `a provider failure is returned, also through the SDK provider`() = runTest {
        val driveFailure = IllegalStateException("no drive client")
        val photosFailure = IllegalStateException("no photos client")
        driveClientProvider.failure = driveFailure
        photosClientProvider.failure = photosFailure

        assertSame(driveFailure, driveClientProvider.getOrCreate(userId).exceptionOrNull())
        assertSame(photosFailure, photosClientProvider.getOrCreate(userId).exceptionOrNull())
        assertSame(driveFailure, sdkClientProvider.getOrCreate(userId, Volume.Type.REGULAR).exceptionOrNull())
        assertSame(photosFailure, sdkClientProvider.getOrCreate(userId, Volume.Type.PHOTO).exceptionOrNull())
    }

    private companion object {
        var previousDriveClientProvider: TestProtonDriveClientProvider? = null
    }
}
