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

package me.proton.core.drive.upgrade.hint.presentation.component

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.defaultSmallNorm
import me.proton.core.compose.theme.defaultSmallStrongUnspecified
import me.proton.core.drive.base.presentation.component.ProtonButton
import me.proton.core.drive.base.presentation.component.ProtonTextButton
import me.proton.core.drive.base.presentation.component.protonButtonColors
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.upgrade.hint.presentation.viewevent.UpgradeHintViewEvent
import me.proton.core.drive.upgrade.hint.presentation.viewmodel.UpgradeHintViewModel
import me.proton.core.drive.upgrade.hint.presentation.viewstate.UpgradeHintViewState
import me.proton.core.presentation.utils.openBrowserLink
import me.proton.core.presentation.utils.openMarketLink
import kotlin.math.roundToInt
import me.proton.core.presentation.R as CorePresentation
import me.proton.core.drive.i18n.R as I18N

/**
 * Tells the user to update the app when the backend suggests or requires a newer Drive SDK, or when
 * a response needs a feature the app does not support. Shows nothing otherwise.
 */
@Composable
fun UpgradeHintBanner(modifier: Modifier = Modifier) {
    UpgradeHintBanner(viewModel = hiltViewModel(), modifier = modifier)
}

/**
 * Collects the view state only while the screen is at least started. The view model then stops
 * computing the hint, so a banner that comes back on screen checks again whether the snooze has
 * ended.
 */
@Composable
internal fun UpgradeHintBanner(viewModel: UpgradeHintViewModel, modifier: Modifier = Modifier) {
    val viewState by viewModel.viewState.collectAsStateWithLifecycle(initialValue = null)
    val context = LocalContext.current
    val viewEvent = remember(viewModel, context) { viewModel.viewEvent(context) }
    AnimatedUpgradeHintBanner(
        viewState = viewState,
        viewEvent = viewEvent,
        modifier = modifier
    )
}

/**
 * Keeps the last banner on screen while it shrinks away, and takes at most two thirds of the height
 * it is given, scrolling beyond that. At the default font the whole banner (about 110dp with Home's
 * margins, its message on one line) fits from about 180dp of home content, which phones in
 * landscape have at the default display size. With less height (a larger display size, a large
 * font, split screen) it scrolls, so "Update" may need scrolling into view, and the content below
 * keeps at least a third, even though the required banner cannot be closed. In a parent of
 * unbounded height, such as a scrolling list, it takes its full height and does not scroll.
 */
@Composable
internal fun AnimatedUpgradeHintBanner(
    viewState: UpgradeHintViewState?,
    viewEvent: UpgradeHintViewEvent,
    modifier: Modifier = Modifier
) {
    // The exit animation needs content to shrink: keep showing the last banner once the state is null.
    var lastViewState by remember { mutableStateOf(viewState) }
    if (viewState != null) lastViewState = viewState
    AnimatedVisibility(
        visible = viewState != null,
        enter = EnterTransition.None,
        exit = shrinkVertically() + fadeOut()
    ) {
        lastViewState?.let { state ->
            Box(
                Modifier
                    .maxHeightFraction(MAX_HEIGHT_FRACTION)
                    .then(modifier)
                    .verticalScroll(rememberScrollState())
            ) {
                UpgradeHintBanner(viewState = state, viewEvent = viewEvent)
            }
        }
    }
}

internal fun UpgradeHintViewModel.viewEvent(context: Context): UpgradeHintViewEvent = viewEvent(
    openPlayStore = { context.openMarketLink() },
    openUrl = { url -> context.openBrowserLink(url) }
)

/**
 * Caps a bounded height at [fraction] of it. An unbounded height, as in a scrolling list or in an
 * intrinsic measurement without a height bound, is capped at the content's full height, so the
 * scroll that follows always gets the finite height it needs.
 */
private fun Modifier.maxHeightFraction(fraction: Float) = layout { measurable, constraints ->
    val maxHeight = if (constraints.hasBoundedHeight) {
        (constraints.maxHeight * fraction).toInt()
    } else {
        measurable.maxIntrinsicHeight(constraints.maxWidth)
    }
    val placeable = measurable.measure(
        constraints.copy(minHeight = minOf(constraints.minHeight, maxHeight), maxHeight = maxHeight)
    )
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * A card, light grey with an info icon when the update is suggested or a feature needs it, and light
 * red with an exclamation icon when it is required. Below the message, at the end, come "Not now",
 * when the banner can be closed, and "Update". Flat, without the card's shadow: on Home the banner
 * sits in a vertical scroll, which clips whatever is drawn above and below its content, so a shadow
 * would be cut off at the card's edge.
 */
@Composable
fun UpgradeHintBanner(
    viewState: UpgradeHintViewState,
    viewEvent: UpgradeHintViewEvent,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = ProtonTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = viewState.level.containerColor,
            contentColor = ProtonTheme.colors.textNorm
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(
                start = HorizontalPadding,
                top = TopPadding,
                end = HorizontalPadding,
                bottom = BottomPadding
            ),
            verticalArrangement = Arrangement.spacedBy(ButtonsTopSpacing)
        ) {
            IconAndMessage(
                level = viewState.level,
                message = stringResource(viewState.titleResId, stringResource(I18N.string.app_name))
            )
            UpgradeHintButtons(canClose = viewState.canClose, viewEvent = viewEvent)
        }
    }
}

/**
 * The icon, then the message, the icon centred on the message's first line at any font size. Above
 * the default font size Compose scales a line height differently from TextUnit.toDp, so the first
 * line's height comes from the message's text layout, read in the same measure pass that lays the
 * message out: the icon is placed right from the first frame.
 */
@Composable
private fun IconAndMessage(level: UpgradeHintViewState.Level, message: String) {
    // Written while the message is measured and read right after it in the same pass, so not state.
    val firstLine = remember { FirstLine() }
    // Keeps the half-leading above the first line and below the last, as in the design.
    val style = ProtonTheme.typography.defaultSmallNorm.copy(
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    )
    Layout(
        contents = listOf(
            {
                Icon(
                    painter = painterResource(level.iconResId),
                    contentDescription = null,
                    tint = level.iconTint,
                    modifier = Modifier.size(IconSize)
                )
            },
            {
                Text(
                    text = message,
                    style = style,
                    onTextLayout = { layout -> firstLine.height = layout.getLineBottom(0) - layout.getLineTop(0) }
                )
            }
        )
    ) { (iconMeasurables, messageMeasurables), constraints ->
        // Fixed, not open: in intrinsic measurements a child measured without a width bound reports an
        // unbounded width, which would leave the message no width at all.
        val iconSize = IconSize.roundToPx()
        val icon = iconMeasurables.single().measure(Constraints.fixed(iconSize, iconSize))
        val messageStart = icon.width + IconSpacing.roundToPx()
        val messageMaxWidth = if (constraints.hasBoundedWidth) {
            (constraints.maxWidth - messageStart).coerceAtLeast(0)
        } else {
            Constraints.Infinity
        }
        val messagePlaceable = messageMeasurables.single().measure(Constraints(maxWidth = messageMaxWidth))
        // Intrinsic measurements do not lay the message out, so before its first measure the style's
        // line height stands in. The laid-out line rounds it up to whole pixels, so an intrinsic height
        // can come out a pixel too tall, never too short. Above the default font size the line is
        // taller than the icon, and its exact height does not change the result.
        val firstLineHeight = firstLine.height ?: style.lineHeight.toPx()
        // Centred on the first line; a first line shorter than the icon moves the message down instead.
        val iconTop = ((firstLineHeight - icon.height) / 2).roundToInt()
        val messageTop = (-iconTop).coerceAtLeast(0)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else messageStart + messagePlaceable.width
        val height = maxOf(messageTop + messagePlaceable.height, messageTop + iconTop + icon.height)
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            icon.placeRelative(0, messageTop + iconTop)
            messagePlaceable.placeRelative(messageStart, messageTop)
        }
    }
}

/** The height of the message's first line, in pixels, as its last measure laid it out; null before that. */
private class FirstLine {
    var height: Float? = null
}

/**
 * "Not now" and "Update" at the end, "Update" on a row of its own when they do not fit side by
 * side. Each button takes its full width in intrinsic measurements too: FlowRow decides where lines
 * break there from the narrowest width of each item, which for a label is its longest word, so a
 * parent that sizes the banner from its intrinsic height would get one row too few.
 */
@Composable
private fun UpgradeHintButtons(canClose: Boolean, viewEvent: UpgradeHintViewEvent) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonSpacing, Alignment.End)
    ) {
        if (canClose) {
            ProtonTextButton(
                onClick = viewEvent.onClose,
                modifier = Modifier.width(IntrinsicSize.Max)
            ) {
                Text(
                    text = stringResource(I18N.string.common_not_now),
                    style = ProtonTheme.typography.defaultSmallStrongUnspecified
                )
            }
        }
        ProtonButton(
            onClick = viewEvent.onUpdate,
            modifier = Modifier.width(IntrinsicSize.Max),
            elevation = null,
            shape = ProtonTheme.shapes.medium,
            border = null,
            colors = ButtonDefaults.protonButtonColors(),
            contentPadding = UpdateContentPadding
        ) {
            Text(
                text = stringResource(I18N.string.upgrade_hint_update_action),
                style = ProtonTheme.typography.defaultSmallStrongUnspecified
            )
        }
    }
}

private val UpgradeHintViewState.Level.containerColor: Color
    @Composable get() = when (this) {
        UpgradeHintViewState.Level.SUGGESTED,
        UpgradeHintViewState.Level.FEATURE -> ProtonTheme.colors.backgroundSecondary
        UpgradeHintViewState.Level.REQUIRED -> {
            val alpha = if (ProtonTheme.colors.isDark) DARK_REQUIRED_CONTAINER_ALPHA else REQUIRED_CONTAINER_ALPHA
            ProtonTheme.colors.notificationError.copy(alpha = alpha).compositeOver(ProtonTheme.colors.backgroundNorm)
        }
    }

private val UpgradeHintViewState.Level.iconResId: Int
    get() = when (this) {
        UpgradeHintViewState.Level.SUGGESTED,
        UpgradeHintViewState.Level.FEATURE -> CorePresentation.drawable.ic_proton_info_circle_filled
        UpgradeHintViewState.Level.REQUIRED -> CorePresentation.drawable.ic_proton_exclamation_circle_filled
    }

private val UpgradeHintViewState.Level.iconTint: Color
    @Composable get() = when (this) {
        UpgradeHintViewState.Level.SUGGESTED,
        UpgradeHintViewState.Level.FEATURE -> ProtonTheme.colors.iconAccent
        UpgradeHintViewState.Level.REQUIRED -> ProtonTheme.colors.notificationError
    }

private const val MAX_HEIGHT_FRACTION = 2F / 3

/** The error color at this opacity over the background: the design's light red. */
private const val REQUIRED_CONTAINER_ALPHA = 0.09F

/** Over the bluish dark background 9% looks plum, hardly apart from the grey card: this reads as red. */
private const val DARK_REQUIRED_CONTAINER_ALPHA = 0.2F
private val HorizontalPadding = ProtonDimens.DefaultSpacing
private val IconSize = 20.dp
private val IconSpacing = ProtonDimens.SmallSpacing
private val UpdateContentPadding = PaddingValues(horizontal = 12.dp)

// The buttons are 40dp tall but take 48dp, their minimum touch target, so 4dp of it sits above and
// below each one: the design's 8dp above them and 12dp below are measured from what is drawn.
private val TopPadding = 12.dp
private val ButtonsTopSpacing = 4.dp
private val BottomPadding = 8.dp

/** The "Not now" label ends 34dp before "Update", as in the design: the text button's 12dp padding, then this. */
private val ButtonSpacing = 22.dp

@Preview
@Composable
fun UpgradeHintSuggestedPreview() {
    DriveTheme {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            UpgradeHintBanner(
                viewState = UpgradeHintViewState(
                    level = UpgradeHintViewState.Level.SUGGESTED,
                    titleResId = I18N.string.upgrade_hint_suggested_title,
                    canClose = true
                ),
                viewEvent = object : UpgradeHintViewEvent {}
            )
        }
    }
}

@Preview
@Composable
fun UpgradeHintFeaturePreview() {
    DriveTheme {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            UpgradeHintBanner(
                viewState = UpgradeHintViewState(
                    level = UpgradeHintViewState.Level.FEATURE,
                    titleResId = I18N.string.upgrade_hint_feature_title,
                    canClose = true
                ),
                viewEvent = object : UpgradeHintViewEvent {}
            )
        }
    }
}

@Preview
@Composable
fun UpgradeHintRequiredPreview() {
    DriveTheme {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            UpgradeHintBanner(
                viewState = UpgradeHintViewState(
                    level = UpgradeHintViewState.Level.REQUIRED,
                    titleResId = I18N.string.upgrade_hint_required_title,
                    canClose = false
                ),
                viewEvent = object : UpgradeHintViewEvent {}
            )
        }
    }
}

@Preview
@Composable
fun UpgradeHintSuggestedDarkPreview() {
    DriveTheme(isDark = true) {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            UpgradeHintBanner(
                viewState = UpgradeHintViewState(
                    level = UpgradeHintViewState.Level.SUGGESTED,
                    titleResId = I18N.string.upgrade_hint_suggested_title,
                    canClose = true
                ),
                viewEvent = object : UpgradeHintViewEvent {}
            )
        }
    }
}

@Preview
@Composable
fun UpgradeHintRequiredDarkPreview() {
    DriveTheme(isDark = true) {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            UpgradeHintBanner(
                viewState = UpgradeHintViewState(
                    level = UpgradeHintViewState.Level.REQUIRED,
                    titleResId = I18N.string.upgrade_hint_required_title,
                    canClose = false
                ),
                viewEvent = object : UpgradeHintViewEvent {}
            )
        }
    }
}
