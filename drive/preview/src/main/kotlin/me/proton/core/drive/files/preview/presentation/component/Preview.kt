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
package me.proton.core.drive.files.preview.presentation.component

import android.content.Context
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.layout.getDefaultLazyLayoutKey
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.LocalImageLoader
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import me.proton.core.compose.flow.rememberFlowWithLifecycle
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonDimens.DefaultSpacing
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.captionNorm
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.base.domain.entity.FileTypeCategory
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.domain.extension.KiB
import me.proton.core.drive.base.domain.extension.MiB
import me.proton.core.drive.base.domain.extension.requireIsInstance
import me.proton.core.drive.base.presentation.component.ActionButton
import me.proton.core.drive.base.presentation.component.Deferred
import me.proton.core.drive.base.presentation.component.ErrorPadding
import me.proton.core.drive.base.presentation.component.LinearProgressIndicator
import me.proton.core.drive.base.presentation.component.ProtonErrorMessage
import me.proton.core.drive.base.presentation.component.ProtonErrorMessageWithAction
import me.proton.core.drive.base.presentation.component.ProtonSolidButton
import me.proton.core.drive.base.presentation.component.ProtonTextButton
import me.proton.core.drive.base.presentation.component.TopAppBar
import me.proton.core.drive.base.presentation.component.list.ListEmpty
import me.proton.core.drive.base.presentation.extension.conditional
import me.proton.core.drive.base.presentation.extension.debugOnly
import me.proton.core.drive.base.presentation.extension.iconResId
import me.proton.core.drive.base.presentation.extension.isLandscape
import me.proton.core.drive.base.presentation.extension.isPortrait
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.files.preview.presentation.component.event.PreviewViewEvent
import me.proton.core.drive.files.preview.presentation.component.state.ContentState
import me.proton.core.drive.files.preview.presentation.component.state.PreviewContentState
import me.proton.core.drive.files.preview.presentation.component.state.OpenWithDownload
import me.proton.core.drive.files.preview.presentation.component.state.OpenWithPlacement
import me.proton.core.drive.files.preview.presentation.component.state.PreviewViewState
import me.proton.core.drive.thumbnail.presentation.extension.preCache
import me.proton.core.util.kotlin.exhaustive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@Composable
@OptIn(ExperimentalFoundationApi::class)
@Suppress("LongMethod")
fun Preview(
    viewState: PreviewViewState,
    viewEvent: PreviewViewEvent,
    modifier: Modifier = Modifier,
    markdownImagesProvider: MarkdownPreviewImagesProvider = MarkdownPreviewImagesProvider.Default,
    onPageChanged: FlowCollector<Int>? = null,
) {
    val pagerState = key(viewState.items) {
        rememberPagerState(initialPage = viewState.currentIndex) {
            viewState.items.size
        }
    }
    val userScrollEnabled = remember { mutableStateOf(true) }
    val isFullScreen by viewState.isFullscreen.collectAsState(false)
    val openWithDownload by viewState.openWithDownload.collectAsState(null)

    onPageChanged?.let {
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.currentPage }
                .distinctUntilChanged()
                .collect(onPageChanged)
        }
    }

    var topBarHeight by remember { mutableIntStateOf(0) }
    val topBarHeightAnimated by animateIntAsState(
        if (isFullScreen) {
            0
        } else {
            topBarHeight + WindowInsets.statusBars.getTop(LocalDensity.current)
        }
    )
    Box(modifier) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = userScrollEnabled.value,
            key = { page ->
                takeIf { page in viewState.items.indices }
                    ?.let { viewState.items[page].key }
                    ?: getDefaultLazyLayoutKey(page)
            },
            modifier = Modifier.testTag(PreviewComponentTestTag.pager)
        ) { page ->
            takeIf { page in viewState.items.indices }?.let {
                PreCachePhotoItems(viewState.items, page)
                Box {
                    PreviewContent(
                        viewState.items[page],
                        viewState.userId,
                        isFullScreen,
                        viewState.host,
                        viewState.appVersionHeader,
                        viewState.maxTextPreviewSize,
                        viewState.maxMarkdownPreviewSize,
                        viewEvent,
                        with(LocalDensity.current) { topBarHeightAnimated.toDp() },
                        isFocused = pagerState.currentPage == page,
                        userScrollEnabled = userScrollEnabled,
                        // Settled, not current: dragging past halfway and back does not leave the file.
                        isSettled = pagerState.settledPage == page,
                        markdownImagesProvider = markdownImagesProvider,
                    )
                    if (openWithDownload == null) {
                        val key = viewState.items[page].key
                        OpenWithButton(
                            placement = viewState.items[page].openWith,
                            onOpenWith = { viewEvent.onOpenWith(key) },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = !isFullScreen,
            enter = slideInVertically(initialOffsetY = { fullHeight: Int -> -fullHeight }),
            exit = slideOutVertically(targetOffsetY = { fullHeight: Int -> -fullHeight }),
        ) {
            val item = viewState.items.getOrNull(pagerState.currentPage)
            TopAppBar(
                modifier = Modifier
                    .background(appBarGradient)
                    .statusBarsPadding()
                    .conditional(isLandscape) {
                        navigationBarsPadding()
                    }
                    .onSizeChanged { size ->
                        topBarHeight = size.height
                    }
                    .testTag(PreviewComponentTestTag.screen),
                navigationIcon = painterResource(id = viewState.navigationIconResId),
                navigationContentDescription = viewState.navigationContentDescription,
                onNavigationIcon = { viewEvent.onTopAppBarNavigation() },
                title = item?.title ?: "",
                isTitleEncrypted = item?.isTitleEncrypted ?: false,
                backgroundColor = Color.Transparent,
                actions = {
                    val openWith by (item?.openWith ?: flowOf(OpenWithPlacement.NONE))
                        .collectAsState(OpenWithPlacement.NONE)
                    if (openWithDownload != null) {
                        ProtonTextButton(
                            onClick = viewEvent.onCancelOpenWith,
                            modifier = Modifier.testTag(PreviewComponentTestTag.openWithCancel),
                        ) {
                            Text(text = stringResource(id = I18N.string.common_cancel_action))
                        }
                    } else if (openWith == OpenWithPlacement.TOP_BAR) {
                        ActionButton(
                            modifier = Modifier.testTag(PreviewComponentTestTag.openWithAction),
                            icon = CorePresentation.drawable.ic_proton_arrow_out_square,
                            contentDescription = I18N.string.open_with_action,
                            onClick = { item?.key?.let(viewEvent.onOpenWith) },
                        )
                    }
                    // Hidden while Open with downloads, so the user cannot navigate away from it.
                    if (openWithDownload == null) {
                        ActionButton(
                            icon = CorePresentation.drawable.ic_proton_three_dots_vertical,
                            contentDescription = I18N.string.content_description_more_options,
                            onClick = viewEvent.onMoreOptions,
                        )
                    }
                },
            )
        }
        openWithDownload?.let { download ->
            val progress = download.progress?.let { progress ->
                rememberFlowWithLifecycle(progress).collectAsState(null)
            }
            LinearProgressIndicator(
                progress = progress?.value?.value,
                height = ProgressHeight,
                modifier = Modifier
                    .padding(top = with(LocalDensity.current) { topBarHeightAnimated.toDp() })
                    .testTag(PreviewComponentTestTag.openWithProgress),
            )
        }
    }
}

private val appBarGradient: Brush @Composable get() = Brush.verticalGradient(
    colors = listOf(0.8f, 0.7f, 0.6f, 0.5f, 0f).map { alpha ->
        ProtonTheme.colors.backgroundNorm.copy(alpha = alpha)
    }
)

@Composable
fun PreCachePhotoItems(items: List<PreviewViewState.Item>, currentPage: Int) {
    val localContext = LocalContext.current
    val imageLoader = LocalImageLoader.current
    LaunchedEffect(currentPage, items) {
        items.forEachIndexed { index, item ->
            if (index == currentPage - 1 || index == currentPage + 1) {
                item.contentState.firstOrNull()?.let { contentState ->
                    when (contentState) {
                        is ContentState.Downloading -> contentState.thumbnail
                        is ContentState.Decrypting -> contentState.thumbnail
                        else -> null
                    }?.preCache(localContext, imageLoader)
                }
            }
        }
    }
}

@Composable
@Suppress("LongParameterList")
fun PreviewContent(
    item: PreviewViewState.Item,
    userId: UserId?,
    isFullScreen: Boolean,
    host: String,
    appVersionHeader: String,
    maxTextPreviewSize: Bytes,
    maxMarkdownPreviewSize: Bytes,
    viewEvent: PreviewViewEvent,
    topBarHeight: Dp,
    isFocused: Boolean,
    userScrollEnabled: MutableState<Boolean>,
    isSettled: Boolean = isFocused,
    markdownImagesProvider: MarkdownPreviewImagesProvider = MarkdownPreviewImagesProvider.Default,
) {
    val contentState by item.contentState.collectAsState(ContentState.Downloading(null))
    // Leave room for the Open with button the pager shows below content that is not previewed
    // (a generic icon, a text file too large to preview, a failed render), so it covers neither
    // the content nor its own action, such as Download.
    val openWith by item.openWith.collectAsState(OpenWithPlacement.NONE)
    val bottomButtonSpace = if (openWith == OpenWithPlacement.BOTTOM) {
        Modifier.padding(bottom = OpenWithButtonSpace)
    } else {
        Modifier
    }
    val markdownImages = item.fileId
        ?.takeIf { userId != null && item.toComposable() == PreviewComposable.Markdown }
        ?.let { fileId -> markdownImagesProvider.images(requireNotNull(userId), fileId, item.key, isSettled) }
    when (val contentStateLocal = contentState) {
        is ContentState.Downloading,
        is ContentState.Decrypting,
        is ContentState.Available -> {
            val (photoSource, thumbnailSource) = when (contentStateLocal) {
                is ContentState.Downloading -> null to contentStateLocal.thumbnail
                is ContentState.Decrypting -> null to contentStateLocal.thumbnail
                is ContentState.Available -> contentStateLocal.source to contentStateLocal.thumbnailSource
                else -> error("Unhandled state $contentStateLocal")
            }
            if (thumbnailSource != null) {
                PreviewContent(
                    source = photoSource ?: thumbnailSource,
                    thumbnailSource = thumbnailSource,
                    item.title,
                    host,
                    appVersionHeader,
                    maxTextPreviewSize,
                    maxMarkdownPreviewSize,
                    item.toComposable(),
                    isFullScreen,
                    viewEvent,
                    topBarHeight,
                    isFocused,
                    userScrollEnabled,
                    modifier = bottomButtonSpace,
                    markdownImages = markdownImages,
                )
            } else {
                if (contentStateLocal is ContentState.Available) {
                    PreviewContent(
                        source = contentStateLocal.source,
                        thumbnailSource = contentStateLocal.thumbnailSource,
                        title = item.title,
                        host = host,
                        appVersionHeader = appVersionHeader,
                        maxTextPreviewSize = maxTextPreviewSize,
                        maxMarkdownPreviewSize = maxMarkdownPreviewSize,
                        previewComposable = item.toComposable(),
                        isFullScreen = isFullScreen,
                        viewEvent = viewEvent,
                        topBarHeight = topBarHeight,
                        isFocused = isFocused,
                        userScrollEnabled = userScrollEnabled,
                        modifier = bottomButtonSpace,
                        markdownImages = markdownImages,
                    )
                } else {
                    Deferred {
                        PreviewDownloadingAndDecrypting(
                            modifier = Modifier.padding(top = topBarHeight),
                            state = contentStateLocal,
                            fileTypeCategory = item.category,
                        )
                    }
                }
            }
        }
        ContentState.NotFound -> PreviewNotFound()
        ContentState.TooLargeToPreview -> TooLargeToPreview(
            fileTypeCategory = item.category,
            onDownload = viewEvent.onDownload,
            modifier = Modifier
                .padding(top = topBarHeight)
                .then(bottomButtonSpace),
        )
        is ContentState.Error -> {
            when (contentStateLocal) {
                is ContentState.Error.Retryable -> PreviewErrorWithAction(
                    message = stringResource(id = contentStateLocal.messageResId),
                    action = stringResource(id = contentStateLocal.actionResId),
                    onAction = contentStateLocal.action,
                    fileTypeCategory = item.category,
                    modifier = bottomButtonSpace,
                )
                is ContentState.Error.NonRetryable -> PreviewError(
                    message = contentStateLocal.message
                        ?: stringResource(id = contentStateLocal.messageResId),
                    fileTypeCategory = item.category,
                    modifier = bottomButtonSpace,
                )
            }
        }
    }.exhaustive
}

@Composable
fun PreviewDownloadingAndDecrypting(
    state: ContentState,
    fileTypeCategory: FileTypeCategory,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        val (progress, placeholderMessage) = when (state) {
            is ContentState.Downloading -> {
                val progress = state.progress?.let {
                    rememberFlowWithLifecycle(state.progress).collectAsState(null)
                }
                progress?.value?.value to stringResource(id = I18N.string.preview_downloading_state).debugOnly()
            }
            is ContentState.Decrypting -> null to stringResource(id = I18N.string.preview_processing_state).debugOnly()
            else -> throw IllegalStateException("Allowed states are Downloading or Decrypting but was $state")
        }
        LinearProgressIndicator(
            progress = progress,
            height = ProgressHeight,
        )
        PreviewPlaceholder(
            fileTypeCategory = fileTypeCategory,
            modifier = Modifier.navigationBarsPadding(),
            message = placeholderMessage,
        )
    }
}

@Composable
@Suppress("LongParameterList")
fun PreviewContent(
    source: Any,
    thumbnailSource: Any?,
    title: String,
    host: String,
    appVersionHeader: String,
    maxTextPreviewSize: Bytes,
    maxMarkdownPreviewSize: Bytes,
    previewComposable: PreviewComposable,
    isFullScreen: Boolean,
    viewEvent: PreviewViewEvent,
    topBarHeight: Dp,
    isFocused: Boolean,
    userScrollEnabled: MutableState<Boolean>,
    modifier: Modifier = Modifier,
    transformationState : TransformationState = rememberTransformationState(),
    onDoubleTap : () -> Unit = { transformationState.scale = 2F },
    markdownImages: MarkdownPreviewImages? = null,
) {
    val dragEnable = transformationState.hasScale()
    val protonCloud = setOf(PreviewComposable.ProtonDoc, PreviewComposable.ProtonSheet)

    if (isFocused) {
        DisposableEffect(dragEnable) {
            userScrollEnabled.value = when {
                previewComposable in protonCloud -> false
                else -> !dragEnable
            }
            onDispose {
                userScrollEnabled.value = previewComposable !in protonCloud
            }
        }
    }

    val pointerInputModifier = modifier
        .pointerInput(Unit) {
            detectTapGestures(
                onTap = { viewEvent.onSingleTap() },
                onDoubleTap = {
                    if (transformationState.scale == 1F) {
                        onDoubleTap()
                    } else {
                        transformationState.scale = 1F
                        transformationState.offset = Offset.Zero
                    }
                }
            )
        }

    val context = LocalContext.current
    val isWebViewAvailable = isWebViewAvailable(context)

    when (previewComposable) {
        PreviewComposable.Image -> ImagePreviewWithThumbnail(
            modifier = pointerInputModifier,
            source = source,
            thumbnailSource = thumbnailSource,
            transformationState = transformationState,
            isFullScreen = isFullScreen,
            onRenderSucceeded = viewEvent.onRenderSucceeded,
            onRenderFailed = viewEvent.onRenderFailed,
        )
        PreviewComposable.Sound,
        PreviewComposable.Video -> MediaPreview(
            modifier = pointerInputModifier.testTag(PreviewComponentTestTag.mediaPreview),
            uri = requireIsInstance(source),
            isFullScreen = isFullScreen,
            play = isFocused,
            mediaControllerVisibility = viewEvent.mediaControllerVisibility,
            onRenderSucceeded = viewEvent.onRenderSucceeded,
        )
        PreviewComposable.Pdf -> PdfPreview(
            uri = requireIsInstance(source),
            modifier = pointerInputModifier.padding(top = topBarHeight),
            transformationState = transformationState,
            onRenderSucceeded = viewEvent.onRenderSucceeded,
            onRenderFailed = viewEvent.onRenderFailed,
        )
        PreviewComposable.Text -> TextPreview(
            uri = requireIsInstance(source),
            maxSize = maxTextPreviewSize,
            modifier = pointerInputModifier.padding(top = topBarHeight),
            onRenderSucceeded = viewEvent.onRenderSucceeded,
            onRenderFailed = viewEvent.onRenderFailed,
            onDownload = viewEvent.onDownload,
            onTooLargeToPreview = viewEvent.onTooLargeToPreview,
        )
        PreviewComposable.Markdown -> MarkdownPreview(
            uri = requireIsInstance(source),
            maxSize = maxTextPreviewSize,
            maxMarkdownSize = maxMarkdownPreviewSize,
            modifier = pointerInputModifier.padding(top = topBarHeight),
            onRenderSucceeded = viewEvent.onRenderSucceeded,
            onRenderFailed = viewEvent.onRenderFailed,
            onDownload = viewEvent.onDownload,
            onTooLargeToPreview = viewEvent.onTooLargeToPreview,
            images = markdownImages,
        )
        PreviewComposable.ProtonDoc -> when (source) {
            is String -> {
                if (isWebViewAvailable) {
                    ProtonDocumentPreview(
                        uriString = requireIsInstance(source),
                        title = title,
                        host = host,
                        appVersionHeader = appVersionHeader,
                        modifier = pointerInputModifier.padding(top = topBarHeight),
                        onWebViewRelease = viewEvent.onWebViewRelease,
                        onDownloadResult = viewEvent.onProtonDocsDownloadResult,
                        onShowFileChooser = viewEvent.onProtonDocsShowFileChooser,
                        onContentShown = { viewEvent.onRenderSucceeded(source) }
                    )
                } else {
                    ProtonDocumentPreview(
                        modifier = pointerInputModifier.padding(top = topBarHeight),
                        onOpenInBrowser = viewEvent.onOpenInBrowser,
                    )
                }
            }
            is Uri -> ProtonDocumentPreview(
                modifier = pointerInputModifier.padding(top = topBarHeight),
                onOpenInBrowser = viewEvent.onOpenInBrowser,
            )
            else -> Unit
        }
        PreviewComposable.ProtonSheet -> when (source) {
            is String -> {
                if (isWebViewAvailable) {
                    ProtonSpreadsheetPreview(
                        uriString = requireIsInstance(source),
                        title = title,
                        host = host,
                        appVersionHeader = appVersionHeader,
                        modifier = pointerInputModifier.padding(top = topBarHeight),
                        onWebViewRelease = viewEvent.onWebViewRelease,
                        onContentShown = { viewEvent.onRenderSucceeded(source) }
                    )
                } else {
                    ProtonSpreadsheetPreview(
                        modifier = pointerInputModifier.padding(top = topBarHeight),
                        onOpenInBrowser = viewEvent.onOpenInBrowser,
                    )
                }
            }
            is Uri -> ProtonSpreadsheetPreview(
                modifier = pointerInputModifier.padding(top = topBarHeight),
                onOpenInBrowser = viewEvent.onOpenInBrowser,
            )
            else -> Unit
        }
        PreviewComposable.Unknown -> UnknownPreview()
    }.exhaustive
}

private fun isWebViewAvailable(context: Context): Boolean =
    try {
        WebView(context).destroy()
        true
    } catch (_: Throwable) {
        false
    }

@Composable
fun PreviewError(
    message: String,
    fileTypeCategory: FileTypeCategory,
    modifier: Modifier = Modifier,
) {
    PreviewError(
        fileTypeCategory = fileTypeCategory,
        modifier = modifier.navigationBarsPadding(),
    ) {
        ProtonErrorMessage(errorMessage = message)
    }
}

@Composable
fun PreviewErrorWithAction(
    message: String,
    action: String,
    onAction: () -> Unit,
    fileTypeCategory: FileTypeCategory,
    modifier: Modifier = Modifier,
) {
    PreviewError(
        fileTypeCategory = fileTypeCategory,
        modifier = modifier.navigationBarsPadding(),
    ) {
        ProtonErrorMessageWithAction(
            errorMessage = message,
            action = action,
            onAction = onAction,
        )
    }
}

@Composable
internal fun PreviewError(
    fileTypeCategory: FileTypeCategory,
    modifier: Modifier = Modifier,
    error: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(ErrorPadding),
        ) {
            error()
        }
        PreviewPlaceholder(fileTypeCategory = fileTypeCategory)
    }
}

/** The bottom Open with button of a page whose content cannot be previewed. */
@Composable
fun OpenWithButton(
    placement: Flow<OpenWithPlacement>,
    onOpenWith: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val openWith by placement.collectAsState(OpenWithPlacement.NONE)
    if (openWith == OpenWithPlacement.BOTTOM) {
        OpenWithButton(onOpenWith = onOpenWith, modifier = modifier)
    }
}

@Composable
fun OpenWithButton(
    onOpenWith: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Same style as the action button of an empty list (ListEmpty), such as Upload in an empty folder.
    ProtonSolidButton(
        onClick = onOpenWith,
        modifier = modifier
            .navigationBarsPadding()
            .conditional(isPortrait) {
                this
                    .padding(all = ProtonDimens.MediumSpacing)
                    .fillMaxWidth()
            }
            .conditional(isLandscape) {
                this
                    .padding(all = ProtonDimens.SmallSpacing)
                    .widthIn(min = OpenWithButtonMinWidth)
            }
            .heightIn(min = ProtonDimens.ListItemHeight)
            .testTag(PreviewComponentTestTag.openWithButton),
    ) {
        Text(
            text = stringResource(id = I18N.string.open_with_action),
            modifier = Modifier.padding(horizontal = DefaultSpacing),
        )
    }
}

@Composable
fun TooLargeToPreview(
    fileTypeCategory: FileTypeCategory,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListEmpty(
        imageResId = fileTypeCategory.iconResId,
        titleResId = I18N.string.preview_text_too_large,
        descriptionResId = null,
        actionResId = I18N.string.common_download,
        onAction = onDownload,
        modifier = modifier,
    )
}

@Composable
fun PreviewPlaceholder(
    fileTypeCategory: FileTypeCategory,
    modifier: Modifier = Modifier,
    message: String? = null,
    onMessage: (() -> Unit)? = null,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier.align(Alignment.Center),
        ) {
            Image(
                modifier = Modifier
                    .size(PlaceholderSize)
                    .testTag(PreviewComponentTestTag.placeholder),
                painter = painterResource(id = fileTypeCategory.iconResId),
                contentDescription = null,
            )
        }
        if (message != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(PlaceholderMessagePadding),
            ) {
                if (onMessage == null) {
                    Text(
                        text = message,
                        style = ProtonTheme.typography.captionNorm,
                    )
                } else {
                    ProtonSolidButton(
                        onClick = onMessage,
                    ) {
                        Text(
                            text = message,
                            modifier = Modifier.padding(horizontal = DefaultSpacing)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PreviewNotFound(
    modifier: Modifier = Modifier,
    deferDuration: Duration = 1.seconds,
) {
    var showPreviewNotFound by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(deferDuration)
        showPreviewNotFound = true
    }
    if (showPreviewNotFound) {
        PreviewError(
            message = stringResource(id = I18N.string.title_not_found),
            fileTypeCategory = FileTypeCategory.Unknown,
            modifier = modifier.navigationBarsPadding(),
        )
    }
}

private val PlaceholderSize = 96.dp
private val PlaceholderMessagePadding = 16.dp
private val OpenWithButtonMinWidth = 300.dp

/** The height [OpenWithButton] takes, including its padding, which depends on the orientation. */
private val OpenWithButtonSpace: Dp
    @Composable get() = ProtonDimens.ListItemHeight + when {
        isPortrait -> ProtonDimens.MediumSpacing * 2
        isLandscape -> ProtonDimens.SmallSpacing * 2
        else -> 0.dp
    }
private val ProgressHeight = 2.dp


@Preview
@Composable
fun PreviewPreviewLoadingState() {
    DriveTheme {
        Surface {
            Preview(
                viewState = PreviewViewState(
                    navigationIconResId = CorePresentation.drawable.ic_proton_arrow_back,
                    navigationContentDescription = null,
                    isFullscreen = flowOf(true),
                    currentIndex = 0,
                    previewContentState = PreviewContentState.Content,
                    items = listOf(
                        PreviewViewState.Item(
                            key = "key",
                            title = "Title",
                            category = FileTypeCategory.Image,
                            contentState = emptyFlow(),
                        )
                    ),
                    host = "proton.me",
                    appVersionHeader = "android-drive@1.0.0",
                    maxTextPreviewSize = 2.MiB,
                    maxMarkdownPreviewSize = 512.KiB,
                ),
                viewEvent = object : PreviewViewEvent {
                    override val onTopAppBarNavigation: () -> Unit = {}
                    override val onMoreOptions: () -> Unit = {}
                    override val onSingleTap: () -> Unit = {}
                    override val onRenderSucceeded: (Any) -> Unit = { _ -> }
                    override val onRenderFailed: (Throwable, Any) -> Unit = { _, _ -> }
                    override val mediaControllerVisibility: (Boolean) -> Unit = {}
                    override val onOpenInBrowser: () -> Unit = {}
                    override val onDownload: () -> Unit = {}
                    override val onProtonDocsDownloadResult: (Result<String>) -> Unit = {}
                    override val onProtonDocsShowFileChooser: (ValueCallback<Array<Uri>>?, WebChromeClient.FileChooserParams?) -> Boolean = { _, _ -> false }
                    override val onWebViewRelease: (String) -> Unit = {}
                },
            )
        }
    }
}

@Preview
@Composable
@Suppress("MagicNumber")
fun PreviewPreviewDownloading() {
    DriveTheme {
        Surface {
            PreviewDownloadingAndDecrypting(
                state = ContentState.Downloading(flowOf(Percentage(50))),
                fileTypeCategory = FileTypeCategory.Zip
            )
        }
    }
}

@Preview
@Composable
fun PreviewPreviewOpenWithButton() {
    DriveTheme {
        Surface {
            Box {
                UnknownPreview()
                OpenWithButton(onOpenWith = {}, modifier = Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Preview
@Composable
fun PreviewPreviewOpenWithTopBarAction() {
    DriveTheme {
        Surface {
            Preview(
                viewState = previewViewStateWithOpenWith(OpenWithPlacement.TOP_BAR, ContentState.Available(Uri.EMPTY)),
                viewEvent = object : PreviewViewEvent {
                    override val onTopAppBarNavigation = {}
                    override val onMoreOptions = {}
                    override val onSingleTap = {}
                    override val onRenderSucceeded = { _: Any -> }
                    override val onRenderFailed = { _: Throwable, _: Any -> }
                    override val mediaControllerVisibility = { _: Boolean -> }
                    override val onOpenInBrowser = {}
                    override val onDownload = {}
                    override val onProtonDocsDownloadResult = { _: Result<String> -> }
                    override val onProtonDocsShowFileChooser =
                        { _: ValueCallback<Array<Uri>>?, _: WebChromeClient.FileChooserParams? -> false }
                    override val onWebViewRelease = { _: String -> }
                },
            )
        }
    }
}

@Preview
@Composable
fun PreviewPreviewOpenWithDownloading() {
    DriveTheme {
        Surface {
            Preview(
                viewState = previewViewStateWithOpenWith(OpenWithPlacement.TOP_BAR, ContentState.Available(Uri.EMPTY))
                    .copy(openWithDownload = flowOf(OpenWithDownload(flowOf(Percentage(40))))),
                viewEvent = object : PreviewViewEvent {
                    override val onTopAppBarNavigation = {}
                    override val onMoreOptions = {}
                    override val onSingleTap = {}
                    override val onRenderSucceeded = { _: Any -> }
                    override val onRenderFailed = { _: Throwable, _: Any -> }
                    override val mediaControllerVisibility = { _: Boolean -> }
                    override val onOpenInBrowser = {}
                    override val onDownload = {}
                    override val onProtonDocsDownloadResult = { _: Result<String> -> }
                    override val onProtonDocsShowFileChooser =
                        { _: ValueCallback<Array<Uri>>?, _: WebChromeClient.FileChooserParams? -> false }
                    override val onWebViewRelease = { _: String -> }
                },
            )
        }
    }
}

@Preview
@Composable
fun PreviewRenderErrorOpenWith() {
    DriveTheme {
        Surface {
            Box {
                PreviewError(
                    message = "Could not render the file",
                    fileTypeCategory = FileTypeCategory.Pdf,
                    modifier = Modifier.padding(bottom = OpenWithButtonSpace),
                )
                OpenWithButton(onOpenWith = {}, modifier = Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

private fun previewViewStateWithOpenWith(placement: OpenWithPlacement, contentState: ContentState) = PreviewViewState(
    navigationIconResId = CorePresentation.drawable.ic_arrow_back,
    navigationContentDescription = null,
    isFullscreen = flowOf(false),
    previewContentState = PreviewContentState.Content,
    items = listOf(
        PreviewViewState.Item(
            key = "FILE",
            title = "document.bin",
            category = FileTypeCategory.Unknown,
            contentState = flowOf(contentState),
            openWith = flowOf(placement),
        )
    ),
    currentIndex = 0,
    host = "",
    appVersionHeader = "",
    maxTextPreviewSize = 1.MiB,
    maxMarkdownPreviewSize = 512.KiB,
)

@Preview
@Composable
fun PreviewPreviewNotFound() {
    DriveTheme {
        Surface {
            PreviewNotFound(deferDuration = 0.seconds)
        }
    }
}

@Preview
@Composable
fun PreviewPreviewError() {
    DriveTheme {
        Surface {
            PreviewError(
                message = "Error message",
                fileTypeCategory = FileTypeCategory.Keynote,
            )
        }
    }
}

/**
 * The composable that renders the page: the single place that decides it. A [FileTypeCategory.Text]
 * page marked [PreviewViewState.Item.isMarkdown] is rendered as Markdown; every other page as its
 * category says.
 */
fun PreviewViewState.Item.toComposable(): PreviewComposable = if (category == FileTypeCategory.Text && isMarkdown) {
    PreviewComposable.Markdown
} else {
    category.toComposable()
}

fun FileTypeCategory.toComposable(): PreviewComposable = when (this) {
    FileTypeCategory.Audio -> PreviewComposable.Sound
    FileTypeCategory.Image -> PreviewComposable.Image
    FileTypeCategory.Pdf -> PreviewComposable.Pdf
    FileTypeCategory.Text -> PreviewComposable.Text
    FileTypeCategory.Video -> PreviewComposable.Video
    FileTypeCategory.ProtonDoc -> PreviewComposable.ProtonDoc
    FileTypeCategory.ProtonSheet -> PreviewComposable.ProtonSheet
    FileTypeCategory.Calendar,
    FileTypeCategory.Doc,
    FileTypeCategory.Keynote,
    FileTypeCategory.Numbers,
    FileTypeCategory.Pages,
    FileTypeCategory.Ppt,
    FileTypeCategory.TrustedKey,
    FileTypeCategory.Unknown,
    FileTypeCategory.Xls,
    FileTypeCategory.Xml,
    FileTypeCategory.Zip,
    -> PreviewComposable.Unknown
}

/**
 * This class helps ensuring we have only one place which defines if a preview is
 * supported or not
 */
enum class PreviewComposable {
    Image,
    Sound,
    Video,
    Pdf,
    ProtonDoc,
    ProtonSheet,
    Text,
    Markdown,
    Unknown,
}

object PreviewComponentTestTag {
    const val screen = "preview screen"
    const val placeholder = "preview placeholder"
    const val pager = "preview pager"
    const val mediaPreview = "preview media"
    const val openWithAction = "preview open with action"
    const val openWithButton = "preview open with button"
    const val openWithCancel = "preview open with cancel"
    const val openWithProgress = "preview open with progress"
}
