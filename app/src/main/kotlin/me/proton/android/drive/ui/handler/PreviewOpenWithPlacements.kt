/*
 * Copyright (c) 2026 Proton AG.
 * This file is part of Proton Drive.
 *
 * Proton Drive is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Drive is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Drive.  If not, see <https://www.gnu.org/licenses/>.
 */
package me.proton.android.drive.ui.handler

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import me.proton.core.drive.base.domain.entity.toFileTypeCategory
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.files.preview.presentation.component.PreviewComposable
import me.proton.core.drive.files.preview.presentation.component.state.ContentState
import me.proton.core.drive.files.preview.presentation.component.state.OpenWithPlacement
import me.proton.core.drive.files.preview.presentation.component.toComposable
import me.proton.core.drive.link.domain.extension.isProtonCloudFile

/**
 * Where each preview page offers Open with: in the top app bar while the file's content is shown,
 * as a bottom button when the content cannot be shown (a type the preview does not support, a text
 * file too large to preview, or a render failure), and nowhere while loading, on other errors, with
 * the feature disabled, or for files that cannot be handed over.
 *
 * [sourceOf] gives the source a page renders its content from, so that a render failure or a
 * too-large text file reported for a source is attributed to that page only.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PreviewOpenWithPlacements(
    private val isEnabled: Flow<Boolean>,
    private val sourceOf: (DriveLink.File) -> Any,
) {
    private val noPreviewSources = MutableStateFlow<Set<Any>>(emptySet())

    /**
     * The content from [source] could not be shown: it failed to render or is too large to preview.
     * It stays recorded: a later successful draw (a PDF reports one for every page it draws) does not
     * mean the whole content can be shown.
     */
    fun onNoPreview(source: Any) {
        noPreviewSources.update { sources -> sources + source }
    }

    /**
     * The page's content state is only collected while the feature is enabled and for a file that
     * can be handed over: with the feature off the preview must not do any extra work (a Proton Docs
     * content flow, for one, forks a session per collector).
     */
    fun placement(driveLink: DriveLink.File, contentState: Flow<ContentState>): Flow<OpenWithPlacement> =
        if (!driveLink.canBeOpenedWith) {
            flowOf(OpenWithPlacement.NONE)
        } else {
            isEnabled.distinctUntilChanged().flatMapLatest { isEnabled ->
                if (!isEnabled) {
                    flowOf(OpenWithPlacement.NONE)
                } else {
                    combine(contentState, noPreviewSources) { state, noPreviewSources ->
                        placement(
                            driveLink = driveLink,
                            contentState = state,
                            hasNoPreview = sourceOf(driveLink) in noPreviewSources,
                        )
                    }
                }
            }.distinctUntilChanged()
        }

    /**
     * A recorded render failure or too-large text only counts while the page shows content or the
     * error of that failed render (a non-retryable error without a message resource): not while the
     * page loads again or shows another error, such as the unverified-signature message.
     */
    private fun placement(
        driveLink: DriveLink.File,
        contentState: ContentState,
        hasNoPreview: Boolean,
    ): OpenWithPlacement = when (contentState) {
        ContentState.TooLargeToPreview -> OpenWithPlacement.BOTTOM
        is ContentState.Available -> if (hasNoPreview || !driveLink.hasPreview) {
            OpenWithPlacement.BOTTOM
        } else {
            OpenWithPlacement.TOP_BAR
        }
        is ContentState.Error.NonRetryable -> if (hasNoPreview && contentState.messageResId == 0) {
            OpenWithPlacement.BOTTOM
        } else {
            OpenWithPlacement.NONE
        }
        else -> OpenWithPlacement.NONE
    }

    private val DriveLink.File.canBeOpenedWith: Boolean
        get() = !isProtonCloudFile && !isTrashed && sharePermissions?.canRead != false

    private val DriveLink.File.hasPreview: Boolean
        get() = mimeType.toFileTypeCategory().toComposable() != PreviewComposable.Unknown
}
