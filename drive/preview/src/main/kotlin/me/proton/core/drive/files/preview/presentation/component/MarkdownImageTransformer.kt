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

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.model.ImageData
import com.mikepenz.markdown.model.ImageTransformer
import com.mikepenz.markdown.model.ImageWidth
import com.mikepenz.markdown.model.PlaceholderConfig
import me.proton.core.drive.files.preview.presentation.component.event.MarkdownImageDecodeRequest
import me.proton.core.drive.files.preview.presentation.component.event.MarkdownImagesViewEvent
import me.proton.core.drive.files.preview.presentation.component.state.MarkdownImageState
import me.proton.core.drive.files.preview.presentation.component.state.MarkdownImagesViewState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.intellij.markdown.ast.ASTNode
import kotlin.math.floor
import kotlin.time.Duration

/**
 * Draws the images of [document] from [viewState].
 *
 * - [placeholderConfig] sizes each occurrence's box with [markdownImageBoxSize], within the width
 *   of its text and the height of the preview's list ([textAreaPx], zero until it is laid out). The
 *   renderer's container of a top-level text is the list itself, padding included, so the width is
 *   also kept within [textAreaPx]. It reads snapshot state, so the box resizes when the image
 *   becomes ready or the list's size changes.
 * - [InlineImage] draws the occurrence inside its box: the decoded image, or its placeholder. While
 *   the box is laid out and at least partly inside [viewport] (what is on screen, not what is
 *   composed), it requests the decode to fit the box in pixels, and releases the request when the
 *   box leaves the viewport or the composition, [MarkdownImagesViewState.releaseDelay] later in
 *   [releaseScope] (at once when it is cancelled): a table row built again composes its occurrences
 *   anew, and they request their
 *   decode only once laid out and seen on screen, so the image must not be dropped for a waiting one in between.
 * - [transform] gives the decoded image with the alt text as its content description.
 */
@Stable
internal class MarkdownImageTransformer(
    private val document: MarkdownImageDocument,
    private val viewState: MarkdownImagesViewState,
    private val viewEvent: MarkdownImagesViewEvent,
    private val viewport: LayoutBoundsHolder,
    private val textAreaPx: State<IntSize>,
    private val releaseScope: CoroutineScope,
) : ImageTransformer {

    @Composable
    override fun transform(link: String): ImageData? {
        val image = document.image(link) ?: return null
        val bitmap = viewState.bitmap(image.source) ?: return null
        val painter = remember(bitmap) { BitmapPainter(bitmap) }
        return ImageData(painter = painter, contentDescription = image.altText)
    }

    override fun placeholderConfig(
        link: String,
        density: Density,
        containerSize: Size,
        imageWidth: ImageWidth,
        imageSize: Size,
        imageSizeChanged: ((link: String, size: Size) -> Unit)?,
    ): PlaceholderConfig {
        val key = document.inlineKey(link)
            ?: return super.placeholderConfig(link, density, containerSize, imageWidth, imageSize, imageSizeChanged)
        val sizePx = with(density) {
            // Until the text or the list is laid out, the library's default side length.
            val defaultSidePx = ImageTransformer.DEFAULT_IMAGE_SIDE_LENGTH_DP.dp.roundToPx()
            val textArea = textAreaPx.value
            val containerWidthPx = containerSize.takeIf { size -> size != Size.Unspecified }
                ?.let { size -> floor(size.width).toInt() }
                ?: defaultSidePx
            markdownImageBoxSize(
                state = viewState.state(key.source),
                area = IntSize(
                    width = textArea.width.takeIf { width -> width > 0 }
                        ?.let { width -> minOf(containerWidthPx, width) }
                        ?: containerWidthPx,
                    height = textArea.height.takeIf { height -> height > 0 } ?: defaultSidePx,
                ),
                maxDimension = viewState.maxImageDimension,
                rowHeightPx = PlaceholderRowHeight.roundToPx(),
                maxHeightPx = key.maxBoxHeightPx,
            )
        }
        return PlaceholderConfig(
            size = with(density) { Size(sizePx.width.toDp().value, sizePx.height.toDp().value) },
            verticalAlign = PlaceholderVerticalAlign.TextCenter,
        )
    }

    /**
     * What the image boxes of a table row at [node] depend on: whether each of its images is ready,
     * and its size, and the text area they are fitted into. Null for a row without images.
     */
    fun rowKey(node: ASTNode): Any? = document.sourcesIn(node)
        .takeIf { sources -> sources.isNotEmpty() }
        ?.let { sources ->
            sources.map { source -> viewState.state(source) as? MarkdownImageState.Ready } to textAreaPx.value
        }

    /**
     * The occurrence whose inline content has [alternateText], filling its box. It asks for a decode
     * only once the image is ready and its box is laid out for it in the known text area.
     */
    @Composable
    fun InlineImage(alternateText: String, modifier: Modifier = Modifier) {
        val image = document.image(alternateText) ?: return
        val source = image.source
        // The box once it is laid out for the ready image in the known text area: a box of the
        // placeholder row, or of the default size before the list is laid out, is never decoded for.
        var readyBox by remember { mutableStateOf(IntSize.Zero) }
        var isOnScreen by remember { mutableStateOf(false) }
        if (isOnScreen && readyBox.width > 0 && readyBox.height > 0) {
            val request = remember(source, readyBox) {
                MarkdownImageDecodeRequest(source, readyBox.width, readyBox.height)
            }
            DisposableEffect(request) {
                viewEvent.onRequestDecode(request)
                onDispose { releaseScope.releaseLater(viewState.releaseDelay) { viewEvent.onRelease(request) } }
            }
        }
        Box(
            modifier = modifier
                .fillMaxSize()
                .onPlaced { coordinates ->
                    val isFinal = viewState.state(source) is MarkdownImageState.Ready &&
                        textAreaPx.value.width > 0
                    readyBox = if (isFinal) coordinates.size else IntSize.Zero
                }
                .onVisibilityChanged(minFractionVisible = 0f, viewportBounds = viewport) { visible ->
                    isOnScreen = visible
                }
                .testTag(MarkdownPreviewTestTag.image),
        ) {
            val bitmap = viewState.bitmap(source)
            if (bitmap != null) {
                Image(
                    painter = remember(bitmap) { BitmapPainter(bitmap) },
                    contentDescription = image.altText,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                MarkdownImagePlaceholder(
                    state = viewState.state(source),
                    altText = image.altText,
                    onLoad = { viewEvent.onLoad(source) },
                    onLoadFromSource = { viewEvent.onLoadFromSource(source) },
                )
            }
        }
    }
}

/**
 * Calls [onRelease] [delay] of frame time from now, the clock the layout runs on, or at once when
 * this scope is cancelled or already is. An occurrence composed anew is laid out, then reported on
 * screen by [onVisibilityChanged] after its debounce, and only then requests its decode, so the delay
 * keeps a released request until then.
 */
internal fun CoroutineScope.releaseLater(delay: Duration, onRelease: () -> Unit) {
    if (!isActive) return onRelease()
    launch {
        val start = withFrameMillis { frameMillis -> frameMillis }
        while (withFrameMillis { frameMillis -> frameMillis } - start < delay.inWholeMilliseconds) {
            // Wait for the delay to pass.
        }
    }.invokeOnCompletion { onRelease() }
}

/** Height of the placeholder row of an image that is not ready. */
internal val PlaceholderRowHeight = 56.dp
