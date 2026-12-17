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

package me.proton.core.drive.files.preview.presentation.component.event

import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import me.proton.core.drive.files.preview.presentation.component.state.PreviewViewState

interface PreviewViewEvent {
    val onTopAppBarNavigation: () -> Unit
    val onMoreOptions: () -> Unit
    val onSingleTap: () -> Unit
    val onRenderSucceeded: (Any) -> Unit
    val onRenderFailed: (Throwable, Any) -> Unit
    val mediaControllerVisibility: (Boolean) -> Unit
    val onOpenInBrowser: () -> Unit
    val onDownload: () -> Unit
    val onProtonDocsDownloadResult: (Result<String>) -> Unit
    val onProtonDocsShowFileChooser: (ValueCallback<Array<Uri>>?, FileChooserParams?) -> Boolean
    val onWebViewRelease: (String) -> Unit
    /** Open the file of the page with this [PreviewViewState.Item.key] with another app. */
    val onOpenWith: (String) -> Unit get() = {}
    val onCancelOpenWith: () -> Unit get() = {}

    /** A text file turned out to be too large to preview after it was downloaded; [Any] is its source. */
    val onTooLargeToPreview: (Any) -> Unit get() = {}
}
