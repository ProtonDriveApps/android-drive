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

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import me.proton.core.drive.audio.recording.data.transcriber.mlkit.DefaultMlKitSpeechRecognition
import me.proton.core.drive.audio.recording.data.transcriber.mlkit.MlKitAudioTranscriber
import me.proton.core.drive.audio.recording.domain.provider.AudioTranscriber
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import javax.inject.Singleton

/**
 * The one place that chooses the transcription engine. The device test of the contract gets its
 * [AudioTranscriber] from [provideAudioTranscriber] too, so a replacement engine runs it unchanged.
 */
@Module
@InstallIn(SingletonComponent::class)
object AudioTranscriberModule {

    @Provides
    @Singleton
    fun provideAudioTranscriber(
        @ApplicationContext context: Context,
        configurationProvider: ConfigurationProvider
    ): AudioTranscriber = MlKitAudioTranscriber(
        speechRecognition = DefaultMlKitSpeechRecognition(context, configurationProvider),
        configurationProvider = configurationProvider
    )
}
