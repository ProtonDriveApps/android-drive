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

package me.proton.core.drive.audio.recording.presentation.component

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import me.proton.core.compose.theme.ProtonTheme
import kotlin.math.log10

/**
 * The latest sound levels as bars that scroll from right to left. Each bar's place follows from its
 * level's number and the [WaveformScroll] position, so a new level never moves the bars already shown:
 * it fades in at the right edge, and the oldest fade out at the left edge. A bar's height follows the
 * level in decibels, so silence is a row of short dashes. The waveform is drawn at most
 * [WaveformHeight] tall and shrinks with the height it is given.
 */
@Composable
internal fun SoundWaveform(
    levels: List<Float>,
    levelCount: Long,
    modifier: Modifier = Modifier
) {
    val color = ProtonTheme.colors.brandNorm
    val scroll = remember { WaveformScroll(levelCount) }
    val currentLevelCount by rememberUpdatedState(levelCount)
    var position by remember { mutableDoubleStateOf(scroll.position) }
    LaunchedEffect(scroll) {
        while (true) {
            withInfiniteAnimationFrameNanos { frameNanos -> position = scroll.onFrame(frameNanos, currentLevelCount) }
        }
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = WaveformHorizontalPadding)
            .height(WaveformHeight)
            .clipToBounds()
            .testTag(AudioRecordingTestTag.waveform)
    ) {
        val barWidth = BarWidth.toPx()
        val step = barWidth + BarGap.toPx()
        val minHeight = MinBarHeight.toPx().coerceAtMost(size.height)
        val fadeWidth = size.width * FADE_FRACTION
        val centerY = size.height / 2
        forEachVisibleBar(levels, levelCount, position, size.width, step, barWidth) { right, level ->
            val height = minHeight + (size.height - minHeight) * level.toBarFraction()
            drawRoundRect(
                color = color,
                topLeft = Offset(right - barWidth, centerY - height / 2),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2),
                alpha = barAlpha(center = right - barWidth / 2, width = size.width, fadeWidth = fadeWidth)
            )
        }
    }
}

/**
 * Where the waveform is scrolled to, in levels: the bar of the newest level ends at the right edge when
 * the position equals the number of levels. The position trails the newest level by about
 * [TARGET_LAG] levels and moves at a constant speed between two levels, so the bars glide without
 * stopping when a level comes a little late. On each new level the speed is set to cover one level in
 * the time levels take to arrive, corrected by part of the distance from that trail. A position that
 * falls further behind than [MAX_LAG] levels, as when the screen comes back or first shows a
 * recording already under way, jumps to the trail.
 */
internal class WaveformScroll(levelCount: Long) {

    var position: Double = levelCount.toDouble()
        private set

    private var levelCount = levelCount
    private var lastFrameNanos: Long? = null
    private var lastLevelNanos: Long? = null
    private var intervalNanos = DEFAULT_LEVEL_INTERVAL_NANOS

    /** In levels per nanosecond. */
    private var speed = 0.0

    /** Moves the position on to the frame at [frameNanos], when [levelCount] levels have arrived. */
    fun onFrame(frameNanos: Long, levelCount: Long): Double {
        lastFrameNanos?.let { last ->
            position = (position + (frameNanos - last) * speed).coerceAtMost(this.levelCount.toDouble())
        }
        lastFrameNanos = frameNanos
        if (levelCount != this.levelCount) onLevels(frameNanos, levelCount)
        return position
    }

    private fun onLevels(frameNanos: Long, levelCount: Long) {
        val added = levelCount - this.levelCount
        lastLevelNanos?.takeIf { added > 0 }?.let { last ->
            val measured = ((frameNanos - last).toDouble() / added)
                .coerceIn(MIN_LEVEL_INTERVAL_NANOS, MAX_LEVEL_INTERVAL_NANOS)
            intervalNanos += (measured - intervalNanos) * INTERVAL_SMOOTHING
        }
        lastLevelNanos = frameNanos
        this.levelCount = levelCount
        val lag = levelCount - position
        if (lag < 0 || lag > MAX_LAG) position = levelCount - TARGET_LAG
        val distance = 1 + LAG_CORRECTION * (levelCount - position - TARGET_LAG)
        speed = distance.coerceAtLeast(0.0) / intervalNanos
    }
}

/**
 * Calls [action] with the right edge, in px, and the level of each bar that is at least partly inside
 * a waveform [width] px wide, newest first. [levels] are the latest ones, so the first is level number
 * `levelCount - levels.size`.
 */
@Suppress("LongParameterList")
internal inline fun forEachVisibleBar(
    levels: List<Float>,
    levelCount: Long,
    position: Double,
    width: Float,
    step: Float,
    barWidth: Float,
    action: (right: Float, level: Float) -> Unit
) {
    val firstNumber = levelCount - levels.size
    for (index in levels.indices.reversed()) {
        val right = barRight(number = firstNumber + index, position = position, width = width, step = step)
        if (right <= 0F) break
        if (right - barWidth < width) action(right, levels[index])
    }
}

/** The right edge, in px, of the bar of level [number], counted from 0, with the waveform at [position]. */
internal fun barRight(
    number: Long,
    position: Double,
    width: Float,
    step: Float
): Float = width - ((position - 1 - number) * step).toFloat()

/** A bar's opacity: it fades in over [fadeWidth] at the right edge and out over the same width at the left. */
internal fun barAlpha(
    center: Float,
    width: Float,
    fadeWidth: Float
): Float = (minOf(center, width - center) / fadeWidth).coerceIn(0F, 1F)

/** A level between 0 and 1 of the full scale, as a bar height between 0 and 1 on a decibel scale. */
internal fun Float.toBarFraction(): Float = if (this <= 0F) {
    0F
} else {
    ((DECIBELS_PER_DECADE * log10(this) - FLOOR_DECIBELS) / -FLOOR_DECIBELS).coerceIn(0F, 1F)
}

internal val WaveformHeight = 96.dp
private val WaveformHorizontalPadding = 40.dp
internal val BarWidth = 5.dp
internal val BarGap = 4.dp
private val MinBarHeight = 2.dp
private const val FADE_FRACTION = 0.2F
/** Levels this far below full scale, or quieter, are drawn as silence. */
private const val FLOOR_DECIBELS = -45F
private const val DECIBELS_PER_DECADE = 20F
internal const val TARGET_LAG = 1.5
internal const val MAX_LAG = 4.0
private const val LAG_CORRECTION = 0.5
private const val INTERVAL_SMOOTHING = 0.2
private const val DEFAULT_LEVEL_INTERVAL_NANOS = 100_000_000.0
private const val MIN_LEVEL_INTERVAL_NANOS = 16_000_000.0
private const val MAX_LEVEL_INTERVAL_NANOS = 500_000_000.0
