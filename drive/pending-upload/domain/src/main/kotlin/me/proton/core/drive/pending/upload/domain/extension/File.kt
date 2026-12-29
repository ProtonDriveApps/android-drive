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

package me.proton.core.drive.pending.upload.domain.extension

import me.proton.core.drive.pending.upload.domain.filesystem.PendingFileSystem
import java.io.File
import java.io.IOException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.attribute.FileTime

internal fun File.moveAtomicallyTo(target: File, fileSystem: PendingFileSystem) =
    withoutPaths("Cannot move the pending file") { fileSystem.move(toPath(), target.toPath()) }

internal fun File.refreshLastModified() = withoutPaths("Cannot update the pending file") {
    Files.setLastModifiedTime(toPath(), FileTime.fromMillis(System.currentTimeMillis()))
}

internal fun File.syncFile(fileSystem: PendingFileSystem) =
    withoutPaths("Cannot sync the pending file") { fileSystem.syncFile(toPath()) }

internal fun File.syncFolder(fileSystem: PendingFileSystem) =
    withoutPaths("Cannot sync the pending file folder") { fileSystem.syncFolder(toPath()) }

@Suppress("SwallowedException")
private inline fun withoutPaths(message: String, block: () -> Any?) {
    try {
        block()
    } catch (e: IOException) {
        val reason = (e as? FileSystemException)?.reason?.let { reason -> ": $reason" }.orEmpty()
        val withoutPath = "$message (${e.javaClass.simpleName}$reason)"
        throw if (e is NoSuchFileException) NoSuchFileException(null, null, withoutPath) else IOException(withoutPath)
    }
}
