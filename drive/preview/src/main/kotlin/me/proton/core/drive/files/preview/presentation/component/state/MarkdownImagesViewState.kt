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

package me.proton.core.drive.files.preview.presentation.component.state

import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.time.Duration

/**
 * The images of the Markdown page being shown. Every value is backed by snapshot state, so reading
 * it in composition or in a derived state follows its changes.
 */
@Stable
interface MarkdownImagesViewState {

    /** Longest side an image is decoded to and shown at. */
    val maxImageDimension: Int

    /** How long the text area must keep its size before images are fitted to it again. */
    val textAreaSettleDuration: Duration

    /** How long a released decode request is kept, in frame time. */
    val releaseDelay: Duration

    /** Remote images are not loaded automatically and some of them are not loaded. */
    val isBannerShown: Boolean

    /** The state of the image with [source]; [MarkdownImageState.Loading] until it is known. */
    fun state(source: String): MarkdownImageState

    /** The decoded image with [source], while it is in memory. */
    fun bitmap(source: String): ImageBitmap?
}
