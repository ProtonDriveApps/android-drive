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

package me.proton.core.drive.pending.upload.domain.usecase

import kotlinx.coroutines.Dispatchers
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.domain.usecase.GetMimeType
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.util.PendingFileName
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

class AddPendingFileFromText @Inject constructor(
    private val getMimeType: GetMimeType,
    private val getPendingFileFolder: GetPendingFileFolder,
    private val createPendingFile: CreatePendingFile,
    private val completePendingFile: CompletePendingFile,
    private val abandonPendingFile: AbandonPendingFile
) {

    suspend operator fun invoke(
        userId: UserId,
        text: String,
        name: String,
        origin: PendingUpload.Origin,
        destination: FolderId?,
        id: String? = null,
        mimeType: String? = null,
        coroutineContext: CoroutineContext = Dispatchers.IO
    ): Result<PendingUpload> = coRunCatchingException(coroutineContext) {
        val pendingUpload = createPendingFile.create(
            userId = userId,
            name = name,
            mimeType = mimeType ?: getMimeType(name),
            origin = origin,
            destination = destination,
            id = id
        )
        try {
            File(getPendingFileFolder(userId, pendingUpload.id), PendingFileName.INCOMING)
                .writeText(text, Charsets.UTF_8)
            completePendingFile.commit(pendingUpload, allowEmpty = true)
        } catch (e: Throwable) {
            abandonPendingFile.discardAfter(e, pendingUpload)
        }
    }
}
