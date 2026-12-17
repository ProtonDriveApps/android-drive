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

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.mikepenz.markdown.model.ReferenceLinkHandler
import me.proton.core.drive.files.preview.presentation.component.state.MarkdownImageState
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes

/**
 * How the images of a parsed Markdown document are written into its text and laid out.
 *
 * The renderer (0.41.0) draws an image for inline content whose id starts with
 * `MARKDOWN_IMAGE_URL_`: it passes the rest of the id to [ImageTransformer.placeholderConfig]
 * and, to the composable drawn inside the placeholder, only the inline content's alternate text.
 * So each [MarkdownImage.Kind.Embedded] or [MarkdownImage.Kind.Remote] image occurrence is written
 * as inline content with:
 * - an opaque id (`<top-level block>:<table start or ->:<image>`: the index of its top-level
 *   block, the start offset of the table holding it or `-`, and the image's index), never the
 *   URL, which [inlineKey] resolves to the image, the number of image occurrences in its top-level
 *   block and in its table, and the height limit they give;
 * - its alt text as alternate text, so accessibility services and copied text get the alt text,
 *   never the URL or a payload. The alternate text is how the drawn image is found ([image]), so it
 *   is unique per image: an image without alt text gets U+FFFC, and an alt text already used by
 *   another image gets " (2)", " (3)", … appended. Line breaks in it become spaces: an alternate
 *   text across a line break gets no placeholder from the text layout, so the image would never be
 *   drawn.
 *
 * Each top-level block holds at most [MAX_BLOCK_IMAGES_HEIGHT_PX], and each table at any depth in it
 * at most [MAX_TABLE_IMAGES_HEIGHT_PX], divided by the height of a text line ([lineFloorPx]) image
 * occurrences: every occurrence takes at least one line, so more could not stay within the limit.
 * Occurrences past that are written as their alt text.
 *
 * @property images every image of the document, as [collectMarkdownImages] returns them.
 */
internal class MarkdownImageDocument private constructor(
    val images: List<MarkdownImage>,
    private val inlines: Map<Int, MarkdownImageInline>,
    private val keys: Map<String, MarkdownImageInlineKey>,
    private val byLabel: Map<String, MarkdownImage>,
) {
    /** The images that load or decode; empty when the document renders exactly as without images. */
    val loadableImages: List<MarkdownImage> = images.filter { image -> image.kind != MarkdownImage.Kind.Unsupported }

    private val imageOffsets: List<Int> = inlines.keys.sorted()

    /** Whether [node] holds an image occurrence written as inline content. */
    fun containsImage(node: ASTNode): Boolean {
        val index = imageOffsets.binarySearch(node.startOffset).let { found -> if (found < 0) -found - 1 else found }
        return index < imageOffsets.size && imageOffsets[index] < node.endOffset
    }

    /** The distinct sources of the image occurrences [node] holds, in document order. */
    fun sourcesIn(node: ASTNode): List<String> {
        val first = imageOffsets.binarySearch(node.startOffset).let { found -> if (found < 0) -found - 1 else found }
        return imageOffsets.subList(first, imageOffsets.size)
            .takeWhile { offset -> offset < node.endOffset }
            .mapNotNull { offset -> inlines[offset]?.alternateText?.let(byLabel::get)?.source }
            .distinct()
    }

    /** The inline content an image node is written as, or null to write its alt text. */
    fun inline(imageNode: ASTNode): MarkdownImageInline? = inlines[imageNode.startOffset]

    /** The image whose inline content has [alternateText]. */
    fun image(alternateText: String): MarkdownImage? = byLabel[alternateText]

    /** What the renderer's [link] (the inline content id without its prefix) stands for. */
    fun inlineKey(link: String): MarkdownImageInlineKey? = keys[link]

    companion object {
        /** The renderer's inline content id prefix for images (`MARKDOWN_IMAGE_URL_`). */
        const val INLINE_ID_PREFIX = "MARKDOWN_IMAGE_URL_"

        /** U+FFFC OBJECT REPLACEMENT CHARACTER: inline content needs a non-empty alternate text. */
        const val NO_ALT_TEXT = "\uFFFC"

        /** The table part of the key of an occurrence outside any table. */
        private const val NO_TABLE = "-"

        /**
         * @param lineFloorPx the height of the tallest text line an image occurrence can sit on, in
         * pixels ([MARKDOWN_IMAGE_LINE_FLOOR] at the screen's density and font scale).
         */
        operator fun invoke(
            root: ASTNode,
            content: String,
            referenceLinkHandler: ReferenceLinkHandler?,
            lineFloorPx: Int,
        ): MarkdownImageDocument {
            val images = collectMarkdownImages(root, content, referenceLinkHandler)
            val loadable = images.filter { image -> image.kind != MarkdownImage.Kind.Unsupported }
            val indexBySource = loadable.withIndex().associate { (index, image) -> image.source to index }
            val labels = markdownImageLabels(loadable)
            val inlines = mutableMapOf<Int, MarkdownImageInline>()
            val keys = mutableMapOf<String, MarkdownImageInlineKey>()
            val floorPx = lineFloorPx.coerceAtLeast(1)
            val maxBlockOccurrences = (MAX_BLOCK_IMAGES_HEIGHT_PX / floorPx).coerceAtLeast(1)
            val maxTableOccurrences = (MAX_TABLE_IMAGES_HEIGHT_PX / floorPx).coerceAtLeast(1)
            root.children.forEachIndexed { blockIndex, block ->
                // Each occurrence counts for its top-level block and, inside a table at any depth
                // (also in a quote or a list item), for that table: the header row of every table
                // is measured at its intrinsic height.
                val tableCounts = mutableMapOf<Int, Int>()
                val occurrences = block.loadableImageNodes(content, referenceLinkHandler, indexBySource)
                    .map { (imageNode, source) -> Triple(imageNode, source, imageNode.tableStart(block)) }
                    .filter { (_, _, tableStart) ->
                        val inTable = tableStart?.let { start ->
                            (tableCounts.getOrDefault(start, 0) + 1).also { count -> tableCounts[start] = count }
                        }
                        inTable == null || inTable <= maxTableOccurrences
                    }
                    .take(maxBlockOccurrences)
                val tableSizes = occurrences.mapNotNull { (_, _, tableStart) -> tableStart }
                    .groupingBy { tableStart -> tableStart }
                    .eachCount()
                occurrences.forEach { (imageNode, source, tableStart) ->
                    val key = "$blockIndex:${tableStart ?: NO_TABLE}:${indexBySource.getValue(source)}"
                    keys[key] = MarkdownImageInlineKey(
                        source = source,
                        blockImageCount = occurrences.size,
                        tableImageCount = tableStart?.let(tableSizes::getValue) ?: 0,
                        lineFloorPx = floorPx,
                    )
                    inlines[imageNode.startOffset] = MarkdownImageInline(
                        id = INLINE_ID_PREFIX + key,
                        alternateText = labels.getValue(source),
                    )
                }
            }
            return MarkdownImageDocument(
                images = images,
                inlines = inlines,
                keys = keys,
                byLabel = loadable.associateBy { image -> labels.getValue(image.source) },
            )
        }

        /** The start of the table this node is in, up to [block], or null outside a table. */
        private fun ASTNode.tableStart(block: ASTNode): Int? {
            var node: ASTNode? = this
            while (node != null) {
                if (node.type == GFMElementTypes.TABLE) return node.startOffset
                if (node === block) return null
                node = node.parent
            }
            return null
        }

        private fun ASTNode.loadableImageNodes(
            content: String,
            referenceLinkHandler: ReferenceLinkHandler?,
            indexBySource: Map<String, Int>,
        ): List<Pair<ASTNode, String>> = buildList {
            forEachMarkdownImageNode { imageNode ->
                imageNode.markdownImageSource(content, referenceLinkHandler)
                    ?.takeIf { source -> source in indexBySource }
                    ?.let { source -> add(imageNode to source) }
            }
        }
    }
}

/**
 * The alternate text of each image, by source: its alt text with line breaks as spaces (U+FFFC
 * without one), unique per image (" (2)", " (3)", … appended), in linear time: each base
 * remembers the next number to try, so the labels tried ([used]) are at most twice the images.
 */
internal fun markdownImageLabels(
    images: List<MarkdownImage>,
    used: MutableSet<String> = HashSet(),
): Map<String, String> {
    val nextNumber = HashMap<String, Int>()
    return images.associate { image ->
        val base = image.altText?.replace(lineBreaks, " ") ?: MarkdownImageDocument.NO_ALT_TEXT
        var label = base
        if (!used.add(label)) {
            var number = nextNumber[base] ?: 2
            do {
                label = "$base (${number++})"
            } while (!used.add(label))
            nextNumber[base] = number
        }
        image.source to label
    }
}

private val lineBreaks = Regex("\\r\\n|[\\r\\n\\u2028\\u2029\\u0085]")

/** The inline content an image occurrence is written as. */
internal data class MarkdownImageInline(val id: String, val alternateText: String)

/**
 * An image occurrence's [source], the number of image occurrences shown in its top-level block and,
 * when it is in a table (at any depth), in that table, and the height of the text line it sits on.
 */
internal data class MarkdownImageInlineKey(
    val source: String,
    val blockImageCount: Int,
    val tableImageCount: Int = 0,
    val lineFloorPx: Int = 0,
) {
    /**
     * The tallest box of this occurrence, at least 1 px: its share of its block's height limit and,
     * in a table, of the table's, less the text line it sits on, so that its line, which grows
     * around the box, stays within the share.
     */
    val maxBoxHeightPx: Int get() {
        val blockShare = MAX_BLOCK_IMAGES_HEIGHT_PX / blockImageCount.coerceAtLeast(1)
        val tableShare = if (tableImageCount > 0) MAX_TABLE_IMAGES_HEIGHT_PX / tableImageCount else blockShare
        return (minOf(blockShare, tableShare) - lineFloorPx).coerceAtLeast(1)
    }
}

/**
 * Total height, in pixels, the image placeholders of one top-level block (one lazily composed item:
 * a paragraph, heading, list, quote or table) may take together, so a block stays far within
 * Compose's largest layout size (16,777,215 px) however many images it holds.
 */
internal const val MAX_BLOCK_IMAGES_HEIGHT_PX = 4_000_000

/**
 * Total height, in pixels, the image boxes of one table may take together. The renderer measures a
 * table's header row at its intrinsic height, a fixed-height constraint that cannot exceed
 * 262,143 px, so tables get a far lower limit, leaving room for the text of their cells.
 */
internal const val MAX_TABLE_IMAGES_HEIGHT_PX = 200_000

/**
 * The height of the tallest text line an image occurrence can sit on (the largest heading, without
 * a fixed line height, with room to spare), which every occurrence takes at least.
 */
internal val MARKDOWN_IMAGE_LINE_FLOOR = 48.sp

/**
 * The size, in pixels, of the box an image occurrence takes in a text [area] wide (`width`) in a
 * preview whose visible area is [area] high (`height`):
 * - once the image is [MarkdownImageState.Ready], its decode target ([markdownImageTargetSize]):
 *   fitted into the text's width and the visible height, never the size its header claims;
 * - otherwise a row of [rowHeightPx] across the text.
 *
 * Each box is at most [maxHeightPx] high, its share of its block's height limit
 * ([MarkdownImageInlineKey.maxBoxHeightPx]; an image box is then scaled down keeping its aspect
 * ratio), and at least 1 px on each side.
 */
internal fun markdownImageBoxSize(
    state: MarkdownImageState,
    area: IntSize,
    maxDimension: Int,
    rowHeightPx: Int,
    maxHeightPx: Int,
): IntSize {
    val maxHeight = maxHeightPx.coerceAtLeast(1)
    if (state is MarkdownImageState.Ready) {
        val target = markdownImageTargetSize(state.width, state.height, area.width, area.height, maxDimension)
        if (target.height <= maxHeight) return target
        val width = (target.width.toLong() * maxHeight / target.height).coerceAtLeast(1)
        return IntSize(width.toInt(), maxHeight)
    }
    return IntSize(width = area.width.coerceAtLeast(1), height = rowHeightPx.coerceIn(1, maxHeight))
}
