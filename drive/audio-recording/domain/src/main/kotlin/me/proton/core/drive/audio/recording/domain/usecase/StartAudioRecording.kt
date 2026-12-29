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

package me.proton.core.drive.audio.recording.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.audio.recording.domain.entity.AUDIO_RECORDING_EXTENSION
import me.proton.core.drive.audio.recording.domain.entity.AUDIO_RECORDING_FOLDER
import me.proton.core.drive.audio.recording.domain.entity.AudioRecording
import me.proton.core.drive.audio.recording.domain.provider.AudioRecorder
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.base.domain.usecase.GetPermanentTempFolder
import me.proton.core.drive.base.domain.util.coRunCatchingException
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject

/**
 * Starts recording into a new `<uuid>.m4a` in the user's [AUDIO_RECORDING_FOLDER]. The default name
 * is `Recording_<yyyyMMdd_HHmmss>` in local time, like the document scanner's `Scan_` names.
 */
class StartAudioRecording @Inject constructor(
    private val getPermanentTempFolder: GetPermanentTempFolder,
    private val audioRecorder: AudioRecorder
) {

    suspend operator fun invoke(
        userId: UserId,
        startTime: TimestampMs = TimestampMs(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Result<AudioRecording> = coRunCatchingException {
        val folder = getPermanentTempFolder(userId, AUDIO_RECORDING_FOLDER)
        val file = File(folder, "${UUID.randomUUID()}.$AUDIO_RECORDING_EXTENSION")
        AudioRecording(
            basename = "$BASENAME_PREFIX${startTime.format(zoneId)}",
            recording = audioRecorder.start(file).getOrThrow()
        )
    }

    private fun TimestampMs.format(zoneId: ZoneId): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(value), zoneId).format(FORMATTER)

    private companion object {
        const val BASENAME_PREFIX = "Recording_"
        val FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
    }
}
