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

package me.proton.core.drive.files.preview.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.files.preview.presentation.component.event.MarkdownImagesViewEvent
import me.proton.core.drive.files.preview.presentation.component.state.MarkdownImagesViewState
import me.proton.core.drive.link.domain.entity.FileId

/**
 * What a Markdown page needs to show its images: their state and events, and whether the page is
 * the one shown (only then is anything loaded).
 */
@Immutable
data class MarkdownPreviewImages(
    val viewState: MarkdownImagesViewState,
    val viewEvent: MarkdownImagesViewEvent,
    val isShown: Boolean,
)

/** The images of the Markdown page [pageKey] of [fileId], with a ViewModel of their own per page. */
@Composable
fun rememberMarkdownPreviewImages(
    userId: UserId,
    fileId: FileId,
    pageKey: String,
    isShown: Boolean,
): MarkdownPreviewImages {
    val viewModel = hiltViewModel<MarkdownImagesViewModel>(key = "markdown_images_$pageKey")
    val viewEvent = remember(viewModel, userId, fileId) { viewModel.viewEvent(userId, fileId) }
    return remember(viewModel, viewEvent, isShown) {
        MarkdownPreviewImages(viewState = viewModel.viewState, viewEvent = viewEvent, isShown = isShown)
    }
}

/** Gives a Markdown page its images; [Default] gives each page a ViewModel of its own. */
@Stable
interface MarkdownPreviewImagesProvider {

    /** The images of the page [pageKey] of [fileId], loaded only while [isShown]. */
    @Composable
    fun images(userId: UserId, fileId: FileId, pageKey: String, isShown: Boolean): MarkdownPreviewImages

    companion object Default : MarkdownPreviewImagesProvider {
        @Composable
        override fun images(userId: UserId, fileId: FileId, pageKey: String, isShown: Boolean): MarkdownPreviewImages =
            rememberMarkdownPreviewImages(userId, fileId, pageKey, isShown)
    }
}
