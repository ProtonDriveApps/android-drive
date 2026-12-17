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

import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.PixelFormat
import android.graphics.PostProcessor
import android.os.Build
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.withContext
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.util.kotlin.DispatcherProvider
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import javax.inject.Inject
import kotlin.math.abs

/** The local copy of a Markdown image's bytes. */
sealed interface MarkdownImageData {

    /** The decoded payload of a `data:` URI. */
    @Suppress("UseDataClass") // An array has no structural equality; compared by identity.
    class Embedded(val bytes: ByteArray) : MarkdownImageData

    /** A downloaded image: a cache entry or a temporary file. */
    data class LocalFile(val file: File) : MarkdownImageData
}

/**
 * What the header of an image says: its size, and the bytes per pixel its decoded image may take
 * ([bytesPerPixel] 8 for formats that may decode to `RGBA_F16`, see [markdownImageBytesPerPixel]).
 */
data class MarkdownImageHeader(
    val width: Int,
    val height: Int,
    val bytesPerPixel: Int,
)

/** Whether this image has more pixels than [maxSourcePixels]: it is too large to show, never decoded. */
internal fun MarkdownImageHeader.isOverSourceLimit(maxSourcePixels: Long): Boolean =
    width.toLong() * height > maxSourcePixels

sealed interface MarkdownImageHeaderResult {
    data class Read(val header: MarkdownImageHeader) : MarkdownImageHeaderResult

    /** The local copy no longer exists. */
    data object Missing : MarkdownImageHeaderResult

    /** The bytes are not an image the platform can decode. */
    data object Invalid : MarkdownImageHeaderResult
}

sealed interface MarkdownImageDecodeResult {
    data class Decoded(val bitmap: ImageBitmap, val byteCount: Long) : MarkdownImageDecodeResult

    /** The local copy no longer exists. */
    data object Missing : MarkdownImageDecodeResult

    /** The bytes are not an image the platform can decode. */
    data object Invalid : MarkdownImageDecodeResult

    /** The platform ran out of memory decoding it: the image is too large to show. */
    data object TooLarge : MarkdownImageDecodeResult
}

/** How to decode an image: to [width] × [height] pixels, [reservedBytes] the memory its decoded image takes. */
data class MarkdownImageDecodePlan(
    val width: Int,
    val height: Int,
    val reservedBytes: Long,
)

/** Decodes the images of a Markdown preview, off the main thread. */
interface MarkdownImageDecoder {

    /** Reads only the header of [data]: its size and format, without decoding any pixel. */
    suspend fun readHeader(data: MarkdownImageData): MarkdownImageHeaderResult

    /**
     * How [header] is decoded to be shown in a box of [widthPx] × [heightPx], a size
     * [markdownImageTargetSize] gave for it: to that size (see [markdownImageDecodeTarget]), or null,
     * as it is too large to show, when its source is over
     * [ConfigurationProvider.maxMarkdownImageSourcePixels] or its decoded image alone would take more
     * than [budgetBytes].
     */
    fun plan(
        header: MarkdownImageHeader,
        widthPx: Int,
        heightPx: Int,
        budgetBytes: Long,
    ): MarkdownImageDecodePlan?

    /**
     * Decodes [data] as [plan] says; an animated image gives its first frame. Running out of memory
     * gives [MarkdownImageDecodeResult.TooLarge].
     */
    suspend fun decode(data: MarkdownImageData, plan: MarkdownImageDecodePlan): MarkdownImageDecodeResult
}

/**
 * [MarkdownImageDecoder] with the platform's [ImageDecoder], into software bitmaps, without the extra
 * images a file may carry (see [applyMarkdownDecodePlan]).
 */
class ImageDecoderMarkdownImageDecoder @Inject constructor(
    private val configurationProvider: ConfigurationProvider,
    private val dispatcherProvider: DispatcherProvider,
) : MarkdownImageDecoder {

    override suspend fun readHeader(data: MarkdownImageData): MarkdownImageHeaderResult =
        withContext(dispatcherProvider.Io) { readHeaderBlocking(data) }

    override suspend fun decode(data: MarkdownImageData, plan: MarkdownImageDecodePlan): MarkdownImageDecodeResult =
        withContext(dispatcherProvider.Comp) { decodeBlocking(data, plan) }

    private fun readHeaderBlocking(data: MarkdownImageData): MarkdownImageHeaderResult {
        if (data is MarkdownImageData.LocalFile && !data.file.exists()) return MarkdownImageHeaderResult.Missing
        var info: Pair<String, Size>? = null
        return try {
            ImageDecoder.decodeBitmap(data.toSource()) { _, imageInfo, _ ->
                info = imageInfo.mimeType to imageInfo.size
                throw HeaderRead()
            }
            MarkdownImageHeaderResult.Invalid
        } catch (_: HeaderRead) {
            info?.let { (mimeType, size) ->
                MarkdownImageHeaderResult.Read(
                    MarkdownImageHeader(size.width, size.height, markdownImageBytesPerPixel(mimeType)),
                )
            }
                ?: MarkdownImageHeaderResult.Invalid
        } catch (_: FileNotFoundException) {
            MarkdownImageHeaderResult.Missing
        } catch (_: IOException) {
            MarkdownImageHeaderResult.Invalid
        } catch (_: IllegalArgumentException) {
            MarkdownImageHeaderResult.Invalid
        }
    }

    override fun plan(
        header: MarkdownImageHeader,
        widthPx: Int,
        heightPx: Int,
        budgetBytes: Long,
    ): MarkdownImageDecodePlan? = planMarkdownImageDecode(
        header = header,
        widthPx = widthPx,
        heightPx = heightPx,
        maxDimension = configurationProvider.maxMarkdownImageDimension,
        budgetBytes = budgetBytes,
        maxSourcePixels = configurationProvider.maxMarkdownImageSourcePixels,
    )

    private fun decodeBlocking(data: MarkdownImageData, plan: MarkdownImageDecodePlan): MarkdownImageDecodeResult {
        if (data is MarkdownImageData.LocalFile && !data.file.exists()) return MarkdownImageDecodeResult.Missing
        return try {
            decodeOrTooLarge {
                val bitmap = ImageDecoder.decodeBitmap(data.toSource()) { decoder, _, _ ->
                    decoder.applyMarkdownDecodePlan(plan)
                }
                // Gainmaps are not decoded (see applyMarkdownDecodePlan); one a platform decodes anyway counts.
                val gainmapBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    bitmap.gainmap?.gainmapContents?.allocationByteCount?.toLong() ?: 0L
                } else {
                    0L
                }
                MarkdownImageDecodeResult.Decoded(
                    bitmap = bitmap.asImageBitmap(),
                    byteCount = bitmap.allocationByteCount + gainmapBytes,
                )
            }
        } catch (_: FileNotFoundException) {
            MarkdownImageDecodeResult.Missing
        } catch (_: IOException) {
            MarkdownImageDecodeResult.Invalid
        } catch (_: IllegalArgumentException) {
            MarkdownImageDecodeResult.Invalid
        }
    }

    /** Thrown from the header listener to stop before any pixel is decoded. */
    private class HeaderRead : RuntimeException()

    private fun MarkdownImageData.toSource(): ImageDecoder.Source = when (this) {
        is MarkdownImageData.Embedded -> ImageDecoder.createSource(ByteBuffer.wrap(bytes))
        is MarkdownImageData.LocalFile -> ImageDecoder.createSource(file)
    }
}

/**
 * The result of [decode], or [MarkdownImageDecodeResult.TooLarge] when it runs out of memory, as when
 * the platform cannot allocate the decoded image. Android's low-memory killer usually stops the app
 * before a native allocation fails, so this is a fallback; the source size limit is what bounds a
 * decode's memory.
 */
internal inline fun decodeOrTooLarge(decode: () -> MarkdownImageDecodeResult): MarkdownImageDecodeResult = try {
    decode()
} catch (_: OutOfMemoryError) {
    MarkdownImageDecodeResult.TooLarge
}

/**
 * Sets up a decode as [plan] says, into a software bitmap. The post-processor draws nothing; having
 * one makes the platform skip the extra images a file may carry, such as an HDR gain map, which it
 * would otherwise decode at their own size, beyond the plan (Android 14 and 15 extract a gain map
 * only without a post-processor and without `MEMORY_POLICY_LOW_RAM`, which would also decode opaque
 * images to `RGB_565`). The preview does not show HDR, so nothing visible changes.
 */
internal fun ImageDecoder.applyMarkdownDecodePlan(plan: MarkdownImageDecodePlan) {
    allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    setPostProcessor(KeepPixelsPostProcessor)
    setTargetSize(plan.width, plan.height)
}

/** Leaves the decoded pixels as they are; see [applyMarkdownDecodePlan]. */
internal object KeepPixelsPostProcessor : PostProcessor {
    override fun onPostProcess(canvas: Canvas): Int = PixelFormat.UNKNOWN
}

/**
 * Bytes per pixel the decoded image of [mimeType] may take: 4 for JPEG, GIF, WebP and BMP, 8 for every
 * other format, which may decode to `RGBA_F16` (a 16-bit PNG, HEIF, AVIF, an ICO wrapping a 16-bit PNG).
 */
internal fun markdownImageBytesPerPixel(mimeType: String): Int =
    if (mimeType in eightBitMimeTypes) BYTES_PER_PIXEL_8888 else BYTES_PER_PIXEL_F16

private val eightBitMimeTypes = setOf("image/jpeg", "image/gif", "image/webp", "image/bmp")

/** Bytes per pixel of `ARGB_8888`. */
internal const val BYTES_PER_PIXEL_8888 = 4

/** Bytes per pixel of `RGBA_F16`. */
internal const val BYTES_PER_PIXEL_F16 = 8

/**
 * The size an image of [width] × [height] pixels (as its header says) is decoded to and shown at:
 * no wider than [containerWidthPx] (the text it is in), no taller than [visibleHeightPx] (the
 * visible area of the preview) and at most [maxDimension] on its longest side, keeping its aspect
 * ratio, never upscaled, and at least 1 px on each side. Computed in [Long], as a header may claim
 * any size. Fitting a size this function gives into that same size leaves it unchanged, so the
 * box an image is shown in and its decode target are the same.
 */
fun markdownImageTargetSize(
    width: Int,
    height: Int,
    containerWidthPx: Int,
    visibleHeightPx: Int,
    maxDimension: Int,
): IntSize {
    val imageWidth = width.toLong().coerceAtLeast(1)
    val imageHeight = height.toLong().coerceAtLeast(1)
    val dimension = maxDimension.toLong().coerceAtLeast(1)
    val maxWidth = minOf(containerWidthPx.toLong(), dimension).coerceAtLeast(1)
    val maxHeight = minOf(visibleHeightPx.toLong(), dimension).coerceAtLeast(1)
    if (imageWidth <= maxWidth && imageHeight <= maxHeight) {
        return IntSize(imageWidth.toInt(), imageHeight.toInt())
    }
    // The tighter of maxWidth / imageWidth and maxHeight / imageHeight, compared without division.
    return if (maxWidth * imageHeight <= maxHeight * imageWidth) {
        IntSize(maxWidth.toInt(), (imageHeight * maxWidth / imageWidth).coerceIn(1, maxHeight).toInt())
    } else {
        IntSize((imageWidth * maxHeight / imageHeight).coerceIn(1, maxWidth).toInt(), maxHeight.toInt())
    }
}

/**
 * The size an image with [header] is decoded to for a box of [widthPx] × [heightPx]: the box itself,
 * which [markdownImageTargetSize] fitted to the image keeping its aspect ratio, so the decode is
 * exactly the box. Fitting the image into the box again would not give the box back (rounding a
 * wide, short image to a whole height changes the width that fits). The box is only kept within the
 * image's own size and [maxDimension], never enlarged, at least 1 px on each side.
 */
internal fun markdownImageDecodeTarget(
    header: MarkdownImageHeader,
    widthPx: Int,
    heightPx: Int,
    maxDimension: Int,
): IntSize {
    val dimension = maxDimension.coerceAtLeast(1)
    val box = IntSize(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1))
    // A box that does not have the image's aspect ratio (one still laid out for another state) gets
    // the image fitted into it instead, so the image is never stretched.
    val target = if (box.hasAspectRatioOf(header)) {
        box
    } else {
        markdownImageTargetSize(header.width, header.height, box.width, box.height, dimension)
    }
    return IntSize(
        width = minOf(target.width, header.width, dimension).coerceAtLeast(1),
        height = minOf(target.height, header.height, dimension).coerceAtLeast(1),
    )
}

/** Whether this size is the image of [header] scaled, one side rounded down (within 2 px). */
private fun IntSize.hasAspectRatioOf(header: MarkdownImageHeader): Boolean {
    val imageWidth = header.width.toLong().coerceAtLeast(1)
    val imageHeight = header.height.toLong().coerceAtLeast(1)
    val heightForWidth = imageHeight * width / imageWidth
    val widthForHeight = imageWidth * height / imageHeight
    return abs(heightForWidth - height) <= ASPECT_TOLERANCE_PX || abs(widthForHeight - width) <= ASPECT_TOLERANCE_PX
}

private const val ASPECT_TOLERANCE_PX = 2

/**
 * The decode of [header] into its box of [widthPx] × [heightPx] ([markdownImageDecodeTarget]), and
 * the memory its decoded image takes, at [MarkdownImageHeader.bytesPerPixel]. The decoder's own
 * working memory, which depends on the format and the Android version, is not reserved: the source
 * size limit bounds it.
 *
 * Null, so the image is never decoded and is too large to show, when its source is over
 * [maxSourcePixels] or its decoded image alone would take more than [budgetBytes].
 */
@Suppress("LongParameterList")
internal fun planMarkdownImageDecode(
    header: MarkdownImageHeader,
    widthPx: Int,
    heightPx: Int,
    maxDimension: Int,
    budgetBytes: Long,
    maxSourcePixels: Long,
): MarkdownImageDecodePlan? {
    if (header.isOverSourceLimit(maxSourcePixels)) return null
    val target = markdownImageDecodeTarget(header, widthPx, heightPx, maxDimension)
    val reservedBytes = target.width.toLong() * target.height * header.bytesPerPixel
    return if (reservedBytes <= budgetBytes) {
        MarkdownImageDecodePlan(target.width, target.height, reservedBytes)
    } else {
        null
    }
}
