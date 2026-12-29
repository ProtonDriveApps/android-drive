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

package me.proton.core.drive.pending.upload.data.filesystem

import me.proton.core.drive.pending.upload.domain.filesystem.PendingFileSystem
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import javax.inject.Inject

class PendingFileSystemImpl @Inject constructor() : PendingFileSystem {

    override fun move(source: Path, target: Path) {
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE)
    }

    override fun syncFile(file: Path) {
        FileChannel.open(file, StandardOpenOption.WRITE).use { channel -> channel.force(true) }
    }

    override fun syncFolder(folder: Path) {
        FileChannel.open(folder, StandardOpenOption.READ).use { channel -> channel.force(true) }
    }

    override fun delete(path: Path) {
        Files.delete(path)
    }

    override fun deleteRecursively(folder: File): Boolean = folder.deleteRecursively()
}
