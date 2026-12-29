/*
 * Copyright (c) 2026 Proton AG.
 * This file is part of Proton Drive.
 *
 * Proton Drive is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Drive is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Drive.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.android.drive.photos.data.usecase

import me.proton.core.drive.base.domain.extension.getHexMessageDigest
import me.proton.core.drive.base.domain.extension.toHex
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FileContext
import me.proton.core.drive.link.domain.usecase.FetchNode
import me.proton.core.drive.photo.domain.usecase.ScanFileByName
import me.proton.core.drive.upload.domain.resolver.UriResolver
import me.proton.drive.sdk.entity.AlbumNode
import me.proton.drive.sdk.entity.FileNode
import me.proton.drive.sdk.entity.FolderNode
import me.proton.drive.sdk.entity.PhotoNode
import javax.inject.Inject

/** Finds a local file with the cloud file's name and the SHA1 its active revision claims; none without a claim. */
class FindLocalFileSdk @Inject constructor(
    private val scanFileByName: ScanFileByName,
    private val fetchNode: FetchNode,
    private val uriResolver: UriResolver,
    private val configurationProvider: ConfigurationProvider,
) {
    suspend operator fun invoke(fileContext: FileContext): Result<String?> = coRunCatchingException {
        val node = checkNotNull(fetchNode(fileContext).getOrThrow()) { "Node not found" }
        val (name, activeRevision) = when (node) {
            is FileNode -> node.name to node.activeRevision
            is PhotoNode -> node.name to node.activeRevision
            is FolderNode, is AlbumNode -> error("Node is not a file")
        }
        val sha1 = activeRevision.claimedDigests?.sha1?.toHex() ?: return@coRunCatchingException null
        scanFileByName(name.getOrThrow()).firstOrNull { uriString -> uriString.hasDigest(sha1) }
    }

    private suspend fun String.hasDigest(hexDigest: String) = uriResolver.useInputStream(this) { inputStream ->
        inputStream.getHexMessageDigest(configurationProvider.contentDigestAlgorithm) == hexDigest
    } ?: false
}
