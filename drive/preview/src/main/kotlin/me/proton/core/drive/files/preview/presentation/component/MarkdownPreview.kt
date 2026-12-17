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

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.mikepenz.markdown.compose.LazyMarkdownSuccess
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.LocalTableRowIndex
import com.mikepenz.markdown.compose.elements.MarkdownTable
import com.mikepenz.markdown.compose.elements.MarkdownTableHeader
import com.mikepenz.markdown.compose.elements.MarkdownTableRow
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.elements.MarkdownCheckBox
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.MarkdownAnnotator
import com.mikepenz.markdown.model.MarkdownColors
import com.mikepenz.markdown.model.MarkdownTypography
import com.mikepenz.markdown.model.NoOpImageTransformerImpl
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.rememberMarkdownState
import kotlinx.coroutines.launch
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.base.domain.entity.FileTypeCategory
import me.proton.core.drive.base.domain.extension.KiB
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHost
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHostState
import me.proton.core.drive.base.presentation.component.ProtonSnackbarType
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.util.kotlin.CoreLogger
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.MarkdownFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import me.proton.core.drive.i18n.R as I18N
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.layoutBounds
import com.mikepenz.markdown.compose.components.CurrentComponentsBridge
import com.mikepenz.markdown.compose.LocalMarkdownTypography
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import com.mikepenz.markdown.compose.components.MarkdownComponent
import com.mikepenz.markdown.compose.components.MarkdownComponents
import com.mikepenz.markdown.model.markdownAnnotatorConfig
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.key
import com.mikepenz.markdown.compose.elements.MarkdownBulletList
import com.mikepenz.markdown.compose.elements.MarkdownOrderedList
import com.mikepenz.markdown.compose.elements.listDepth

/**
 * Renders the Markdown file at [uri] with formatting. It reads the file like [TextPreview]: a file
 * larger than [maxSize] shows the too large to preview screen. Content larger than
 * [maxMarkdownSize] (clamped to [maxSize]) or that cannot be parsed is shown in the plain text
 * preview. Without [images] each image is shown as its alt text; with them, embedded and remote
 * images are shown as [MarkdownImagesViewModel] loads them, while other images keep their alt text.
 */
@Composable
fun MarkdownPreview(
    uri: Uri,
    maxSize: Bytes,
    maxMarkdownSize: Bytes,
    modifier: Modifier = Modifier,
    onRenderSucceeded: (Any) -> Unit,
    onRenderFailed: (Throwable, Any) -> Unit,
    onDownload: () -> Unit,
    onTooLargeToPreview: (Any) -> Unit = {},
    images: MarkdownPreviewImages? = null,
) {
    TextFileContent(
        uri = uri,
        maxSize = maxSize,
        onRenderFailed = onRenderFailed,
        onDownload = onDownload,
        onTooLargeToPreview = onTooLargeToPreview,
        modifier = modifier,
    ) { content ->
        MarkdownPreview(
            content = content,
            maxMarkdownSize = if (maxMarkdownSize < maxSize) maxMarkdownSize else maxSize,
            onRenderSucceeded = { onRenderSucceeded(uri) },
            modifier = modifier,
            images = images,
        )
    }
}

@Composable
internal fun MarkdownPreview(
    content: String,
    maxMarkdownSize: Bytes,
    onRenderSucceeded: () -> Unit,
    modifier: Modifier = Modifier,
    images: MarkdownPreviewImages? = null,
    flavour: MarkdownFlavourDescriptor = remember { GFMFlavourDescriptor() },
    parseImmediately: Boolean = false,
) {
    val isTooLargeToRender = remember(content, maxMarkdownSize) { content.utf8Size() > maxMarkdownSize.value }
    when {
        // Not read yet, or an empty file: shown exactly as the plain text preview does.
        content.isEmpty() -> TextPreview(content = content, onRenderSucceeded = onRenderSucceeded, modifier = modifier)
        isTooLargeToRender -> PlainTextFallback(content, onRenderSucceeded, modifier)
        else -> RenderedMarkdown(content, onRenderSucceeded, modifier, images, flavour, parseImmediately)
    }
}

@Composable
private fun PlainTextFallback(
    content: String,
    onRenderSucceeded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextPreview(
        content = content,
        onRenderSucceeded = onRenderSucceeded,
        modifier = modifier.testTag(MarkdownPreviewTestTag.plainText),
    )
}

@Composable
private fun RenderedMarkdown(
    content: String,
    onRenderSucceeded: () -> Unit,
    modifier: Modifier,
    images: MarkdownPreviewImages?,
    flavour: MarkdownFlavourDescriptor,
    parseImmediately: Boolean,
) {
    // Parsing runs in the background; previews parse on composition so screenshots show the result.
    val markdownState = rememberMarkdownState(content = content, flavour = flavour, immediate = parseImmediately)
    val state by markdownState.state.collectAsState()
    when (val currentState = state) {
        is State.Error -> {
            LaunchedEffect(currentState) {
                // The exception message may quote the file's content, so only its class is logged.
                CoreLogger.w(
                    LogTag.DEFAULT,
                    "Markdown parsing failed with ${currentState.result::class.java.simpleName}, showing plain text",
                )
            }
            PlainTextFallback(content, onRenderSucceeded, modifier)
        }
        else -> MarkdownContent(currentState, onRenderSucceeded, modifier, images)
    }
}

@Composable
@Suppress("LongMethod")
private fun MarkdownContent(
    state: State,
    onRenderSucceeded: () -> Unit,
    modifier: Modifier,
    images: MarkdownPreviewImages?,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { ProtonSnackbarHostState() }
    val noAppMessage = stringResource(I18N.string.preview_markdown_open_link_no_app)
    var pendingLink by remember { mutableStateOf<MarkdownLink?>(null) }
    // The library opens every tapped link through LocalUriHandler; this one only asks to confirm.
    val uriHandler = remember {
        object : UriHandler {
            override fun openUri(uri: String) {
                markdownLink(uri)?.let { link -> pendingLink = link }
            }
        }
    }
    val currentOnRenderSucceeded by rememberUpdatedState(onRenderSucceeded)
    var isRenderSucceededReported by remember { mutableStateOf(false) }
    val hasImages = images != null
    val lineFloorPx = with(LocalDensity.current) { MARKDOWN_IMAGE_LINE_FLOOR.roundToPx() }
    // A document without embedded or remote images renders exactly as without images.
    val document = remember(state, hasImages, lineFloorPx) {
        (state as? State.Success)
            ?.takeIf { hasImages }
            ?.let { success ->
                MarkdownImageDocument(success.node, success.content, success.referenceLinkHandler, lineFloorPx)
            }
            ?.takeIf { document -> document.loadableImages.isNotEmpty() }
    }
    val viewport = remember { LayoutBoundsHolder() }
    // The area text is laid out in (the list without its horizontal padding), which images fit into:
    // zero until the list is laid out, then its size once it settles, so a size animated every
    // frame (full screen toggling the top bar) does not resize and decode images every frame.
    val listAreaPx = remember { mutableStateOf(IntSize.Zero) }
    val textAreaPx = remember { mutableStateOf(IntSize.Zero) }
    if (document != null && images != null) {
        LaunchedEffect(Unit) {
            snapshotFlow { listAreaPx.value }.collectLatest { area ->
                // Measured in frame time, the clock the size is animated on.
                if (textAreaPx.value != IntSize.Zero) {
                    val start = withFrameMillis { frameMillis -> frameMillis }
                    val settleMillis = images.viewState.textAreaSettleDuration.inWholeMilliseconds
                    while (withFrameMillis { frameMillis -> frameMillis } - start < settleMillis) {
                        // Wait for the size to stay the same; a change restarts the wait.
                    }
                }
                textAreaPx.value = area
            }
        }
    }
    val horizontalPaddingPx = with(LocalDensity.current) {
        val left = markdownContentPadding.calculateLeftPadding(LayoutDirection.Ltr)
        val right = markdownContentPadding.calculateRightPadding(LayoutDirection.Ltr)
        (left + right).roundToPx()
    }
    val transformer = remember(document, images?.viewState, images?.viewEvent) {
        if (document != null && images != null) {
            MarkdownImageTransformer(document, images.viewState, images.viewEvent, viewport, textAreaPx, coroutineScope)
        } else {
            null
        }
    }
    if (document != null && images != null) {
        val viewEvent by rememberUpdatedState(images.viewEvent)
        val activity = LocalContext.current.findActivity()
        val isShown = images.isShown
        // Keyed by the images, not the parse: parsing the same content again changes nothing. The
        // file is hidden when it stops being the page shown, or when its page leaves the screen;
        // not when the activity is recreated (rotation, theme), which keeps the page's ViewModel.
        DisposableEffect(document.loadableImages, isShown) {
            if (isShown) viewEvent.onShown(document.loadableImages)
            onDispose {
                if (isShown && activity?.isChangingConfigurations != true) viewEvent.onHidden()
            }
        }
    }
    val typography = protonMarkdownTypography()
    val imageTypography = protonMarkdownTypography(fixedLineHeights = false)
    val components = remember(transformer, document, imageTypography) {
        markdownComponents(transformer, document, imageTypography)
    }
    Box(modifier = modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalUriHandler provides uriHandler) {
            Markdown(
                state = state,
                colors = protonMarkdownColors(),
                typography = typography,
                modifier = Modifier.fillMaxSize(),
                imageTransformer = transformer ?: NoOpImageTransformerImpl(),
                annotator = remember(document, typography.textLink) {
                    markdownAnnotator(document, typography.textLink)
                },
                components = components,
                loading = {
                    PreviewPlaceholder(
                        fileTypeCategory = FileTypeCategory.Text,
                        message = stringResource(id = I18N.string.preview_processing_state),
                    )
                },
                success = { successState, successComponents, successModifier ->
                    LaunchedEffect(Unit) {
                        if (!isRenderSucceededReported) {
                            isRenderSucceededReported = true
                            currentOnRenderSucceeded()
                        }
                    }
                    if (transformer == null || images == null) {
                        SelectionContainer {
                            LazyMarkdownSuccess(
                                state = successState,
                                components = successComponents,
                                modifier = successModifier.testTag(MarkdownPreviewTestTag.rendered),
                                contentPadding = markdownContentPadding,
                            )
                        }
                    } else {
                        Column(modifier = successModifier) {
                            if (images.viewState.isBannerShown) {
                                MarkdownImagesBanner(
                                    onLoadAll = images.viewEvent.onLoadAll,
                                    onLoadAutomaticallyChange = images.viewEvent.onLoadAutomaticallyChange,
                                    modifier = Modifier.testTag(MarkdownPreviewTestTag.imagesBanner),
                                )
                            }
                            SelectionContainer(modifier = Modifier.weight(1f)) {
                                LazyMarkdownSuccess(
                                    state = successState,
                                    components = successComponents,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .onSizeChanged { size ->
                                            listAreaPx.value = IntSize(
                                                width = (size.width - horizontalPaddingPx).coerceAtLeast(0),
                                                height = size.height,
                                            )
                                        }
                                        .layoutBounds(viewport)
                                        .testTag(MarkdownPreviewTestTag.rendered),
                                    contentPadding = markdownContentPadding,
                                )
                            }
                        }
                    }
                },
            )
        }
        ProtonSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    pendingLink?.let { link ->
        MarkdownOpenLinkDialog(
            link = link,
            onConfirm = {
                pendingLink = null
                if (!context.openMarkdownLink(link.destination)) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(type = ProtonSnackbarType.ERROR, message = noAppMessage)
                    }
                }
            },
            onDismiss = { pendingLink = null },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private val markdownContentPadding = PaddingValues(
    horizontal = ProtonDimens.MediumSpacing,
    vertical = ProtonDimens.SmallSpacing,
)

/**
 * The library's components with wrapping tables, and with [transformer] drawing inline images.
 * Blocks holding an image of [document] use [imageTypography], without fixed line heights: a
 * fixed line height (`LineHeightStyleSpan`) forces every line to it, also the line of an image
 * placeholder taller than the text, which then spills over the lines around it. Lists holding an
 * image align each marker with its item's first baseline: their rows align to the top, and a line
 * grown for an image would leave the marker above the text.
 */
private fun markdownComponents(
    transformer: MarkdownImageTransformer?,
    document: MarkdownImageDocument?,
    imageTypography: MarkdownTypography,
): MarkdownComponents {
    val checkbox: MarkdownComponent = { model -> MarkdownCheckBox(model.content, model.node, model.typography.text) }
    val table: MarkdownComponent = { model -> WrappingMarkdownTable(model) }
    if (transformer == null || document == null) {
        return markdownComponents(checkbox = checkbox, table = table)
    }
    val defaults = CurrentComponentsBridge
    fun MarkdownComponent.withImages(): MarkdownComponent = imageBlock(document, imageTypography, this)
    return markdownComponents(
        heading1 = defaults.heading1.withImages(),
        heading2 = defaults.heading2.withImages(),
        heading3 = defaults.heading3.withImages(),
        heading4 = defaults.heading4.withImages(),
        heading5 = defaults.heading5.withImages(),
        heading6 = defaults.heading6.withImages(),
        setextHeading1 = defaults.setextHeading1.withImages(),
        setextHeading2 = defaults.setextHeading2.withImages(),
        blockQuote = defaults.blockQuote.withImages(),
        paragraph = defaults.paragraph.withImages(),
        orderedList = imageBlock(document, imageTypography) { model ->
            MarkdownOrderedList(
                content = model.content,
                node = model.node,
                style = model.typography.ordered,
                depth = model.listDepth,
                markerModifier = { Modifier.alignByBaseline() },
                listModifier = { Modifier.alignByBaseline() },
            )
        },
        unorderedList = imageBlock(document, imageTypography) { model ->
            MarkdownBulletList(
                content = model.content,
                node = model.node,
                style = model.typography.bullet,
                depth = model.listDepth,
                markerModifier = { Modifier.alignByBaseline() },
                listModifier = { Modifier.alignByBaseline() },
            )
        },
        checkbox = checkbox,
        table = imageBlock(document, imageTypography) { model ->
            WrappingMarkdownTable(model, rowKey = transformer::rowKey)
        },
        inlineImage = { model -> transformer.InlineImage(alternateText = model.content) },
    )
}

/** [component], with [typography] for a block that holds an image of [document]. */
private fun imageBlock(
    document: MarkdownImageDocument,
    typography: MarkdownTypography,
    component: MarkdownComponent,
): MarkdownComponent = { model ->
    if (document.containsImage(model.node)) {
        CompositionLocalProvider(LocalMarkdownTypography provides typography) {
            component(model.copy(typography = typography))
        }
    } else {
        component(model)
    }
}

/**
 * - Images of the [document] that load (embedded and remote) are written as the inline content it
 *   gives, kept inline (never promoted to blocks); every other image, and every image without a
 *   document, is written into the text as its alt text.
 * - A GFM `www.` autolink links to `http://www.…`, as GFM defines it; the library would link to the
 *   bare `www.…` text, which is not a web link.
 */
private fun markdownAnnotator(document: MarkdownImageDocument?, linkStyles: TextLinkStyles?): MarkdownAnnotator =
    markdownAnnotator(
        config = if (document == null) {
            markdownAnnotatorConfig()
        } else {
            markdownAnnotatorConfig(inlineImageAsBlock = false)
        },
    ) { content, child ->
        when {
            child.type == MarkdownElementTypes.IMAGE -> {
                val inline = document?.inline(child)
                if (inline != null) {
                    appendInlineContent(inline.id, inline.alternateText)
                } else {
                    child.imageAltText(content)?.let { altText -> append(altText) }
                }
                true
            }
            child.type == GFMTokenTypes.GFM_AUTOLINK -> {
                val text = child.getTextInNode(content).toString()
                if (text.startsWith(WWW_AUTOLINK_PREFIX, ignoreCase = true)) {
                    withLink(LinkAnnotation.Url(url = wwwAutolinkDestination(text), styles = linkStyles)) {
                        append(text)
                    }
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }

private const val WWW_AUTOLINK_PREFIX = "www."

/**
 * The library's table with cell text wrapped onto as many lines as it needs: by default each cell is
 * cut to one line and ellipsized, so its full text cannot be read even by scrolling the table.
 */
@Composable
private fun WrappingMarkdownTable(model: MarkdownComponentModel, rowKey: (ASTNode) -> Any? = { null }) {
    MarkdownTable(
        content = model.content,
        node = model.node,
        style = model.typography.table,
        headerBlock = { content, header, tableWidth, style ->
            // The library keeps a cell's placeholder sizes until a decoded image reports its size, so
            // a row is built again when what its image boxes depend on changes ([rowKey]); only the
            // row, so the table keeps its horizontal scroll position.
            key(rowKey(header)) {
                MarkdownTableHeader(
                    content = content,
                    header = header,
                    tableWidth = tableWidth,
                    style = style,
                    maxLines = Int.MAX_VALUE,
                    overflow = TextOverflow.Clip,
                )
            }
        },
        rowBlock = { content, row, tableWidth, style ->
            key(rowKey(row)) {
                MarkdownTableRow(
                    content = content,
                    header = row,
                    tableWidth = tableWidth,
                    style = style,
                    rowIndex = LocalTableRowIndex.current,
                    maxLines = Int.MAX_VALUE,
                    overflow = TextOverflow.Clip,
                )
            }
        },
    )
}

@Composable
private fun protonMarkdownColors(): MarkdownColors = markdownColor(
    text = ProtonTheme.colors.textNorm,
    codeBackground = ProtonTheme.colors.backgroundSecondary,
    inlineCodeBackground = ProtonTheme.colors.backgroundSecondary,
    dividerColor = ProtonTheme.colors.separatorNorm,
    tableBackground = ProtonTheme.colors.backgroundSecondary,
)

/**
 * The preview's Markdown typography; without [fixedLineHeights], each style keeps the line height
 * of its font, so a line grows to fit an image placeholder.
 */
@Composable
private fun protonMarkdownTypography(fixedLineHeights: Boolean = true): MarkdownTypography {
    val typography = ProtonTheme.typography
    fun TextStyle.lineHeights() = if (fixedLineHeights) this else copy(lineHeight = TextUnit.Unspecified)
    val text = typography.body1Regular.lineHeights()
    return markdownTypography(
        h1 = typography.hero.lineHeights(),
        h2 = typography.headline.lineHeights(),
        h3 = typography.subheadline.lineHeights(),
        h4 = typography.body1Bold.lineHeights(),
        h5 = typography.body1Medium.lineHeights(),
        h6 = typography.body2Medium.lineHeights(),
        text = text,
        code = typography.body2Regular.copy(fontFamily = FontFamily.Monospace).lineHeights(),
        inlineCode = text.copy(fontFamily = FontFamily.Monospace),
        quote = text.copy(fontStyle = FontStyle.Italic, color = ProtonTheme.colors.textWeak),
        paragraph = text,
        ordered = text,
        bullet = text,
        list = text,
        textLink = TextLinkStyles(
            style = SpanStyle(color = ProtonTheme.colors.textAccent, textDecoration = TextDecoration.Underline),
        ),
        table = text,
    )
}

/** The size of this string encoded in UTF-8, without encoding it. */
internal fun String.utf8Size(): Long {
    var size = 0L
    var index = 0
    while (index < length) {
        val char = this[index]
        size += when {
            char.code < UTF8_ONE_BYTE_LIMIT -> UTF8_ONE_BYTE
            char.code < UTF8_TWO_BYTES_LIMIT -> UTF8_TWO_BYTES
            char.isHighSurrogate() && index + 1 < length && this[index + 1].isLowSurrogate() -> {
                index++
                UTF8_SURROGATE_PAIR_BYTES
            }
            else -> UTF8_THREE_BYTES
        }
        index++
    }
    return size
}

/** Code points below this take one byte in UTF-8. */
private const val UTF8_ONE_BYTE_LIMIT = 0x80

/** Code points below this (and not below [UTF8_ONE_BYTE_LIMIT]) take two bytes in UTF-8. */
private const val UTF8_TWO_BYTES_LIMIT = 0x800
private const val UTF8_ONE_BYTE = 1
private const val UTF8_TWO_BYTES = 2
private const val UTF8_THREE_BYTES = 3

/** A surrogate pair encodes a code point above U+FFFF, which takes four bytes in UTF-8. */
private const val UTF8_SURROGATE_PAIR_BYTES = 4

object MarkdownPreviewTestTag {
    const val rendered = "markdown preview rendered"
    const val plainText = "markdown preview plain text"
    const val openLinkDialog = "markdown preview open link dialog"
    const val openLinkText = "markdown preview open link text"
    const val openLinkConfirm = "markdown preview open link confirm"
    const val openLinkCancel = "markdown preview open link cancel"
    const val image = "markdown preview image"
    const val imageIcon = "markdown preview image icon"
    const val imagesBanner = "markdown preview images banner"
}

private const val PREVIEW_MARKDOWN = """# Release notes

Some **bold**, *italic*, ~~struck~~ and `inline code` text with a [link](https://proton.me).

## Lists

1. First
2. Second

- Bullet
- [x] Done task
- [ ] Open task

> A quote

```
val code = "block"
```

| Name | Size |
|------|------|
| a.md | 1 KiB |
| A longer name that wraps.md | 12 KiB |

---

![Proton logo](https://proton.me/logo.png)
"""

@Composable
private fun PreviewMarkdown(isDark: Boolean) {
    DriveTheme(isDark = isDark) {
        Surface {
            MarkdownPreview(
                content = PREVIEW_MARKDOWN,
                maxMarkdownSize = 512.KiB,
                parseImmediately = true,
                onRenderSucceeded = {},
            )
        }
    }
}

@Preview
@Composable
fun PreviewMarkdownPreviewLight() {
    PreviewMarkdown(isDark = false)
}

@Preview
@Composable
fun PreviewMarkdownPreviewDark() {
    PreviewMarkdown(isDark = true)
}
