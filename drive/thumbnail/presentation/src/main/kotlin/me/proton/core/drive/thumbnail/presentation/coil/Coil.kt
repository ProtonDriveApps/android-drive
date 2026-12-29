/*
 * Copyright (c) 2021-2023 Proton AG.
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

package me.proton.core.drive.thumbnail.presentation.coil

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import coil.decode.VideoFrameDecoder
import coil.imageLoader
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.linkoffline.domain.usecase.IsLinkOrAnyAncestorMarkedAsOffline
import me.proton.core.drive.thumbnail.domain.usecase.GetThumbnailDecryptedFile
import me.proton.core.drive.thumbnail.domain.usecase.GetThumbnail
import me.proton.core.drive.thumbnail.presentation.coil.fetch.ThumbnailFetcher
import me.proton.core.drive.thumbnail.presentation.coil.fetch.ThumbnailKeyer

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
fun ThumbnailEnabled(
    configurationProvider: ConfigurationProvider,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val currentImageLoader = LocalDriveImageLoader.current
    val imageLoader = remember {
        val injections = EntryPointAccessors.fromApplication(context, HiltEntryPoint::class.java)
        val thumbnailFetcherFactory = ThumbnailFetcher.Factory(
            context = context,
            getThumbnailDecryptedFile = injections.getThumbnailDecryptedFile,
            getThumbnail = injections.getThumbnail,
            isLinkOrAnyAncestorMarkedAsOffline = injections.isLinkOrAnyAncestorMarkedAsOffline,
        )
        currentImageLoader.newBuilder()
            .components {
                add(ImageDecoderDecoder.Factory())
                add(SvgDecoder.Factory())
                add(VideoFrameDecoder.Factory())
                add(ThumbnailKeyer)
                add(thumbnailFetcherFactory)
            }
            .build()
    }
    CompositionLocalProvider(LocalDriveImageLoader provides imageLoader) {
        content()
    }
}

/**
 * [ThumbnailEnabled]'s image loader, else the app's singleton. Coil calls must pass
 * `imageLoader = LocalDriveImageLoader.current`: the overloads without it fall back to the
 * default loader, which has no thumbnail fetcher.
 */
object LocalDriveImageLoader {
    private val local = staticCompositionLocalOf<ImageLoader?> { null }

    val current: ImageLoader
        @Composable
        @ReadOnlyComposable
        get() = local.current ?: LocalContext.current.imageLoader

    infix fun provides(imageLoader: ImageLoader): ProvidedValue<ImageLoader?> = local provides imageLoader
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface HiltEntryPoint {
    val getThumbnailDecryptedFile: GetThumbnailDecryptedFile
    val getThumbnail: GetThumbnail
    val isLinkOrAnyAncestorMarkedAsOffline: IsLinkOrAnyAncestorMarkedAsOffline
}
