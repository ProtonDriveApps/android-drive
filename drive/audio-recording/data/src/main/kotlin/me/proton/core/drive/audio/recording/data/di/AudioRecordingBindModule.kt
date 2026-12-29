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

package me.proton.core.drive.audio.recording.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import me.proton.core.drive.audio.recording.data.recorder.MediaRecorderAudioRecorder
import me.proton.core.drive.audio.recording.data.repository.TranscriptionLanguageRepositoryImpl
import me.proton.core.drive.audio.recording.domain.provider.AudioRecorder
import me.proton.core.drive.audio.recording.domain.repository.TranscriptionLanguageRepository
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface AudioRecordingBindModule {

    @Binds
    @Singleton
    fun bindAudioRecorder(impl: MediaRecorderAudioRecorder): AudioRecorder

    @Binds
    @Singleton
    fun bindTranscriptionLanguageRepository(impl: TranscriptionLanguageRepositoryImpl): TranscriptionLanguageRepository
}
