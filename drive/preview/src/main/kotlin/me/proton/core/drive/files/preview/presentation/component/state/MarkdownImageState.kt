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

/** Where one image of a Markdown preview is, without its pixels. */
sealed interface MarkdownImageState {

    /** A remote image that is not loaded because automatic loading is off and the user did not ask. */
    data object NotLoaded : MarkdownImageState

    /** Being looked up, downloaded or read. */
    data object Loading : MarkdownImageState

    /** A local copy whose header says [width] × [height]; it is decoded when shown. */
    data class Ready(val width: Int, val height: Int) : MarkdownImageState

    /** The image proxy failed for a reason other than size: it can be loaded from its source. */
    data object ProxyFailed : MarkdownImageState

    /** Loading it from its source failed. */
    data object Failed : MarkdownImageState

    /**
     * The image is too large to show: its file is over the remote image size limit, its header over
     * the image source size limit, or its decode ran out of memory.
     */
    data object TooLarge : MarkdownImageState

    /** The bytes are not an image the app can decode. */
    data object Invalid : MarkdownImageState
}
