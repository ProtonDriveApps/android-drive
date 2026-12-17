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

package me.proton.core.drive.files.preview.presentation.component.event

import me.proton.core.drive.files.preview.presentation.component.MarkdownImage

/**
 * One occurrence of an image on screen asking for its decoded image to fit its box of [widthPx] ×
 * [heightPx]: each occurrence is its own request (compared by identity), held until it is released.
 */
@Suppress("UseDataClass") // Each occurrence is a request of its own, compared by identity.
class MarkdownImageDecodeRequest(val source: String, val widthPx: Int, val heightPx: Int)

interface MarkdownImagesViewEvent {
    /** The Markdown page with [images] became the page shown, after a successful parse. */
    val onShown: (images: List<MarkdownImage>) -> Unit

    /** The page is no longer shown (swiped away, closed). */
    val onHidden: () -> Unit
    val onRequestDecode: (MarkdownImageDecodeRequest) -> Unit
    val onRelease: (MarkdownImageDecodeRequest) -> Unit

    /** Load one remote image through the proxy, without changing the setting. */
    val onLoad: (source: String) -> Unit

    /** Load every remote image of the page through the proxy, without changing the setting. */
    val onLoadAll: () -> Unit

    /** Load one image whose proxy load failed directly from its source. */
    val onLoadFromSource: (source: String) -> Unit

    /** Change the "Load remote images automatically" setting. */
    val onLoadAutomaticallyChange: (Boolean) -> Unit
}
