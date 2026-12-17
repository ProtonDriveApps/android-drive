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

package me.proton.core.drive.base.domain.usecase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.base.domain.extension.bytes
import me.proton.core.drive.base.domain.extension.size
import me.proton.core.drive.base.domain.provider.StorageLocationProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

/**
 * Total size of the files in the folder that [ClearCacheFolder] clears.
 * Cancellable at every file and folder of the walk.
 */
class GetCacheFolderSize @Inject constructor(
    private val storageLocationProvider: StorageLocationProvider
) {
    suspend operator fun invoke(coroutineContext: CoroutineContext = Dispatchers.IO): Result<Bytes> =
        coRunCatchingException(coroutineContext) {
            storageLocationProvider.getCacheFolder()
                .walk()
                .sumOf { file ->
                    currentCoroutineContext().ensureActive()
                    if (file.isFile) file.size.value else 0L
                }
                .bytes
        }
}
