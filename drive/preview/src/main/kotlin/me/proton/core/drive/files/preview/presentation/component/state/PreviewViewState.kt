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
package me.proton.core.drive.files.preview.presentation.component.state

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.base.domain.entity.FileTypeCategory
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.link.domain.entity.FileId

@Immutable
data class PreviewViewState(
    val navigationIconResId: Int,
    val navigationContentDescription: String?,
    val isFullscreen: Flow<Boolean>,
    val previewContentState: PreviewContentState,
    val items: List<Item>,
    val currentIndex: Int,
    val host: String,
    val appVersionHeader: String,
    val maxTextPreviewSize: Bytes,
    val maxMarkdownPreviewSize: Bytes,
    val openWithDownload: Flow<OpenWithDownload?> = flowOf(null),
    /** The user whose files are previewed; Markdown pages show their images only when it is set. */
    val userId: UserId? = null,
) {

    @Immutable
    data class Item(
        val key: String,
        val title: String,
        val category: FileTypeCategory,
        val contentState: Flow<ContentState>,
        val isTitleEncrypted: Boolean = false,
        val openWith: Flow<OpenWithPlacement> = flowOf(OpenWithPlacement.NONE),
        /** The page is a [FileTypeCategory.Text] file to render as Markdown. */
        val isMarkdown: Boolean = false,
        /** The page's file; a Markdown page shows its images only when it is set. */
        val fileId: FileId? = null,
    )
}

/** Open with is downloading the current page's file; [progress] is null while it is unknown. */
@Immutable
data class OpenWithDownload(val progress: Flow<Percentage>?)

/** Where the preview offers to open a page's file with another app, if at all. */
enum class OpenWithPlacement {
    NONE,

    /** The preview shows the file's content: an action in the top app bar. */
    TOP_BAR,

    /** The preview cannot show the content: a button in the bottom part of the screen. */
    BOTTOM,
}

sealed interface PreviewContentState {
    object Loading : PreviewContentState
    object Empty : PreviewContentState
    object Content : PreviewContentState
}
