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

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.defaultSmallNorm
import me.proton.core.compose.theme.defaultSmallWeak
import me.proton.core.drive.base.domain.extension.KiB
import me.proton.core.drive.base.presentation.component.ProtonSettingsToggleItem
import me.proton.core.drive.base.presentation.component.ProtonTextButton
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.files.preview.presentation.component.event.MarkdownImageDecodeRequest
import me.proton.core.drive.files.preview.presentation.component.event.MarkdownImagesViewEvent
import me.proton.core.drive.files.preview.presentation.component.state.MarkdownImageState
import me.proton.core.drive.files.preview.presentation.component.state.MarkdownImagesViewState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation
import kotlin.time.Duration

/**
 * What takes the place of an image that is not drawn: its alt text while it is ready but not
 * decoded (for example while waiting for room in the memory budget), otherwise a row with an image
 * icon, the alt text and the state, with the action the state offers.
 */
@Composable
internal fun MarkdownImagePlaceholder(
    state: MarkdownImageState,
    altText: String?,
    onLoad: () -> Unit,
    onLoadFromSource: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = Modifier.background(ProtonTheme.colors.backgroundSecondary)
    if (state is MarkdownImageState.Ready) {
        Box(modifier = modifier.fillMaxSize().then(background), contentAlignment = Alignment.Center) {
            if (altText != null) {
                PlaceholderText(altText, Modifier.padding(horizontal = ProtonDimens.SmallSpacing))
            } else {
                PlaceholderIcon()
            }
        }
        return
    }
    val isSourceActionArmed = rememberSourceActionArmed(state)
    val loadFromSource = { if (isSourceActionArmed) onLoadFromSource() }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // A narrow box (a table cell) drops the icon, so the alt text gives way first and the
        // action or the state stays readable, on two lines if needed.
        val isNarrow = maxWidth < NarrowPlaceholderWidth
        // "Tap to load" acts on the whole row. "Load from source" sends a direct request to the
        // image's host, so only its own action does, never a tap on the alt text.
        val clickable = if (state == MarkdownImageState.NotLoaded) Modifier.clickable(onClick = onLoad) else Modifier
        Row(
            modifier = Modifier
                .fillMaxSize()
                .then(background)
                .then(clickable)
                .padding(horizontal = ProtonDimens.SmallSpacing),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ProtonDimens.SmallSpacing),
        ) {
            if (!isNarrow) PlaceholderIcon()
            PlaceholderText(altText.orEmpty(), Modifier.weight(1f))
            PlaceholderState(state, loadFromSource, isNarrow)
        }
    }
}

/**
 * Whether "Load from source" acts yet: not for [SOURCE_ACTION_ARM_MILLIS] after the state became
 * [MarkdownImageState.ProxyFailed]. "Tap to load" sits in the same place, so a quick second tap
 * after a fast proxy failure would otherwise send a direct request to the host the user did not ask
 * for. Measured in frame time.
 */
@Composable
private fun rememberSourceActionArmed(state: MarkdownImageState): Boolean {
    var isArmed by remember(state) { mutableStateOf(state != MarkdownImageState.ProxyFailed) }
    if (!isArmed) {
        LaunchedEffect(state) {
            val start = withFrameMillis { frameMillis -> frameMillis }
            while (withFrameMillis { frameMillis -> frameMillis } - start < SOURCE_ACTION_ARM_MILLIS) {
                // Wait for the action to arm.
            }
            isArmed = true
        }
    }
    return isArmed
}

@Composable
private fun PlaceholderIcon() {
    Icon(
        painter = painterResource(CorePresentation.drawable.ic_proton_image),
        contentDescription = null,
        tint = ProtonTheme.colors.iconWeak,
        modifier = Modifier
            .size(PlaceholderIconSize)
            .testTag(MarkdownPreviewTestTag.imageIcon),
    )
}

@Composable
private fun PlaceholderState(state: MarkdownImageState, onLoadFromSource: () -> Unit, isNarrow: Boolean) {
    when (state) {
        MarkdownImageState.Loading -> {
            val description = stringResource(I18N.string.preview_markdown_image_loading)
            CircularProgressIndicator(
                strokeWidth = PlaceholderProgressStroke,
                modifier = Modifier
                    .size(PlaceholderIconSize)
                    .semantics { contentDescription = description },
            )
        }
        MarkdownImageState.NotLoaded -> ActionText(stringResource(I18N.string.preview_markdown_image_tap_to_load))
        // In a narrow box the button's padding would cut its label: the label alone is shown, with
        // a touch target of at least 48 dp.
        MarkdownImageState.ProxyFailed -> if (isNarrow) {
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = MinTouchTarget, minHeight = MinTouchTarget)
                    .clickable(role = Role.Button, onClick = onLoadFromSource),
                contentAlignment = Alignment.Center,
            ) {
                ActionText(stringResource(I18N.string.preview_markdown_image_load_from_source))
            }
        } else {
            ProtonTextButton(onClick = onLoadFromSource) {
                Text(
                    text = stringResource(I18N.string.preview_markdown_image_load_from_source),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        MarkdownImageState.Failed -> StatusText(I18N.string.preview_markdown_image_failed, isNarrow)
        MarkdownImageState.TooLarge -> StatusText(I18N.string.preview_markdown_image_too_large, isNarrow)
        MarkdownImageState.Invalid -> StatusText(I18N.string.preview_markdown_image_invalid, isNarrow)
        is MarkdownImageState.Ready -> Unit
    }
}

@Composable
private fun ActionText(text: String) {
    Text(
        text = text,
        style = ProtonTheme.typography.defaultSmallNorm.copy(color = ProtonTheme.colors.textAccent),
        maxLines = ACTION_MAX_LINES,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The state of a placeholder in words: in a narrow box on two lines if needed, as an action. */
@Composable
private fun StatusText(@StringRes text: Int, isNarrow: Boolean) {
    PlaceholderText(stringResource(text), maxLines = if (isNarrow) ACTION_MAX_LINES else 1)
}

@Composable
private fun PlaceholderText(text: String, modifier: Modifier = Modifier, maxLines: Int = 1) {
    Text(
        text = text,
        style = ProtonTheme.typography.defaultSmallWeak,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Shown above a Markdown file whose remote images are not loaded automatically: "Load images in
 * this file once", then the same toggle as in Settings, whose hint says what loading them means.
 */
@Composable
internal fun MarkdownImagesBanner(
    onLoadAll: () -> Unit,
    onLoadAutomaticallyChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ProtonTheme.colors.backgroundSecondary)
            .padding(vertical = ProtonDimens.SmallSpacing),
    ) {
        ProtonTextButton(
            onClick = onLoadAll,
            modifier = Modifier.padding(horizontal = ProtonDimens.SmallSpacing),
        ) {
            Text(text = stringResource(I18N.string.preview_markdown_images_load_action))
        }
        ProtonSettingsToggleItem(
            name = stringResource(I18N.string.preview_markdown_images_load_automatically),
            hint = stringResource(I18N.string.preview_markdown_images_load_automatically_hint),
            value = false,
            onToggle = onLoadAutomaticallyChange,
        )
    }
}

private val PlaceholderIconSize = 20.dp

/** The smallest touch target of an action. */
private val MinTouchTarget = 48.dp

/** Below this width a placeholder row shows no icon. */
private val NarrowPlaceholderWidth = 240.dp

/** How long "Load from source" ignores taps after it appears, see [rememberSourceActionArmed]. */
private const val SOURCE_ACTION_ARM_MILLIS = 500L

/** An action wraps to this many lines rather than being cut. */
private const val ACTION_MAX_LINES = 2
private val PlaceholderProgressStroke = 2.dp

private val previewPlaceholderStates = listOf(
    MarkdownImageState.Loading,
    MarkdownImageState.NotLoaded,
    MarkdownImageState.ProxyFailed,
    MarkdownImageState.Failed,
    MarkdownImageState.TooLarge,
    MarkdownImageState.Invalid,
    MarkdownImageState.Ready(width = 320, height = 160),
)

@Composable
private fun PreviewImagePlaceholders(isDark: Boolean) {
    DriveTheme(isDark = isDark) {
        Surface {
            Column(
                verticalArrangement = Arrangement.spacedBy(ProtonDimens.SmallSpacing),
                modifier = Modifier.padding(ProtonDimens.DefaultSpacing),
            ) {
                previewPlaceholderStates.forEach { state ->
                    MarkdownImagePlaceholder(
                        state = state,
                        altText = "Architecture diagram",
                        onLoad = {},
                        onLoadFromSource = {},
                        modifier = Modifier.height(PlaceholderRowHeight),
                    )
                }
            }
        }
    }
}

@Preview
@Composable
fun PreviewImagePlaceholdersLight() {
    PreviewImagePlaceholders(isDark = false)
}

@Preview
@Composable
fun PreviewImagePlaceholdersDark() {
    PreviewImagePlaceholders(isDark = true)
}

/** The placeholders of images in table cells: narrow, so without the icon and on two lines if needed. */
@Composable
private fun PreviewNarrowImagePlaceholders(isDark: Boolean) {
    DriveTheme(isDark = isDark) {
        Surface {
            Column(
                verticalArrangement = Arrangement.spacedBy(ProtonDimens.SmallSpacing),
                modifier = Modifier.padding(ProtonDimens.DefaultSpacing),
            ) {
                previewPlaceholderStates.filterNot { state -> state is MarkdownImageState.Ready }.forEach { state ->
                    Row(horizontalArrangement = Arrangement.spacedBy(ProtonDimens.DefaultSpacing)) {
                        previewNarrowCellWidths.forEach { width ->
                            MarkdownImagePlaceholder(
                                state = state,
                                altText = "Architecture diagram",
                                onLoad = {},
                                onLoadFromSource = {},
                                modifier = Modifier.width(width).height(PlaceholderRowHeight),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The text width of a cell of a two-column table (149.5 dp) and of a three-column one (128 dp, the
 * narrowest a cell gets: wider tables scroll) on a 411 dp wide phone; checked by the layout tests.
 */
internal val previewNarrowCellWidths = listOf(150.dp, 128.dp)

@Preview
@Composable
fun PreviewNarrowImagePlaceholdersLight() {
    PreviewNarrowImagePlaceholders(isDark = false)
}

@Preview
@Composable
fun PreviewNarrowImagePlaceholdersDark() {
    PreviewNarrowImagePlaceholders(isDark = true)
}

private const val PREVIEW_EMBEDDED_SOURCE = "data:image/png;base64,AAAA"

private const val PREVIEW_IMAGES_MARKDOWN = """# Images

An embedded diagram:

![Diagram]($PREVIEW_EMBEDDED_SOURCE)

- A logo ![Logo](https://example.com/logo.png) that is not loaded
- A chart ![Chart](https://example.com/chart.png) that is loading

> ![Photo](https://example.com/photo.png)

![Badge](https://example.com/badge.svg) ![Pixel](https://example.com/pixel.png)

A relative image keeps its alt text: ![local](images/local.png)
"""

private val previewImageStates = mapOf(
    PREVIEW_EMBEDDED_SOURCE to MarkdownImageState.Ready(width = 480, height = 240),
    "https://example.com/logo.png" to MarkdownImageState.NotLoaded,
    "https://example.com/chart.png" to MarkdownImageState.Loading,
    "https://example.com/photo.png" to MarkdownImageState.ProxyFailed,
    "https://example.com/badge.svg" to MarkdownImageState.Invalid,
    "https://example.com/pixel.png" to MarkdownImageState.Failed,
)

private fun previewBitmap(width: Int, height: Int): ImageBitmap = ImageBitmap(width, height).also { bitmap ->
    Canvas(bitmap).apply {
        drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { color = Color(PREVIEW_IMAGE_COLOR) })
        drawCircle(
            center = androidx.compose.ui.geometry.Offset(width / 2f, height / 2f),
            radius = height / PREVIEW_CIRCLE_RATIO,
            paint = Paint().apply { color = Color.White },
        )
    }
}

private const val PREVIEW_IMAGE_COLOR = 0xFF6D4AFF
private const val PREVIEW_CIRCLE_RATIO = 3f

private class PreviewMarkdownImagesViewState(
    override val isBannerShown: Boolean,
    private val bitmaps: Map<String, ImageBitmap>,
) : MarkdownImagesViewState {
    override val maxImageDimension: Int = PREVIEW_MAX_IMAGE_DIMENSION
    override val textAreaSettleDuration: Duration = Duration.ZERO
    override val releaseDelay: Duration = Duration.ZERO
    override fun state(source: String): MarkdownImageState = previewImageStates[source] ?: MarkdownImageState.Loading
    override fun bitmap(source: String): ImageBitmap? = bitmaps[source]
}

private const val PREVIEW_MAX_IMAGE_DIMENSION = 2048

private object PreviewMarkdownImagesViewEvent : MarkdownImagesViewEvent {
    override val onShown = { _: List<MarkdownImage> -> }
    override val onHidden = {}
    override val onRequestDecode = { _: MarkdownImageDecodeRequest -> }
    override val onRelease = { _: MarkdownImageDecodeRequest -> }
    override val onLoad = { _: String -> }
    override val onLoadAll = {}
    override val onLoadFromSource = { _: String -> }
    override val onLoadAutomaticallyChange = { _: Boolean -> }
}

@Composable
private fun PreviewMarkdownImages(isDark: Boolean) {
    val bitmap = remember { previewBitmap(width = 480, height = 240) }
    DriveTheme(isDark = isDark) {
        Surface {
            MarkdownPreview(
                content = PREVIEW_IMAGES_MARKDOWN,
                maxMarkdownSize = 512.KiB,
                parseImmediately = true,
                onRenderSucceeded = {},
                images = MarkdownPreviewImages(
                    viewState = PreviewMarkdownImagesViewState(
                        isBannerShown = true,
                        bitmaps = mapOf(PREVIEW_EMBEDDED_SOURCE to bitmap),
                    ),
                    viewEvent = PreviewMarkdownImagesViewEvent,
                    isShown = true,
                ),
            )
        }
    }
}

@Preview
@Composable
fun PreviewMarkdownImagesLight() {
    PreviewMarkdownImages(isDark = false)
}

@Preview
@Composable
fun PreviewMarkdownImagesDark() {
    PreviewMarkdownImages(isDark = true)
}
