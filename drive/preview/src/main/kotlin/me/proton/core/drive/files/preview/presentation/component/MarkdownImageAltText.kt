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

import com.mikepenz.markdown.utils.EntityConverter
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

/**
 * Emphasis and strikethrough nodes, with the number of delimiter tokens they always have on each
 * side (`*a*`, `**a**`, `~~a~~`): those are syntax, any other delimiter character is text.
 */
private val delimiterCounts = mapOf(
    MarkdownElementTypes.EMPH to 1,
    MarkdownElementTypes.STRONG to 2,
    GFMElementTypes.STRIKETHROUGH to 2,
)

/**
 * The alt text of a Markdown image node as plain text, or null when it has none: the image
 * description without its enclosing brackets, emphasis, strikethrough and code span delimiters,
 * with backslash escapes and entities resolved outside code spans and code kept as written
 * (`![**[draft]** a\_b `x*y`](x.png)` gives `[draft] a_b x*y`). Unpaired delimiter characters are
 * kept.
 */
internal fun ASTNode.imageAltText(content: String): String? =
    listOf(MarkdownElementTypes.LINK_TEXT, MarkdownElementTypes.LINK_LABEL)
        .firstNotNullOfOrNull { type -> findDescendant(type) }
        ?.let { description ->
            buildString {
                description.children.withoutEnclosing(MarkdownTokenTypes.LBRACKET, MarkdownTokenTypes.RBRACKET)
                    .forEach { child -> child.appendPlainText(content, this) }
            }
                .trim()
                .takeIf { altText -> altText.isNotEmpty() }
        }

private fun ASTNode.appendPlainText(content: String, builder: StringBuilder) {
    when {
        type == MarkdownElementTypes.CODE_SPAN ->
            children
                .withoutEnclosing(MarkdownTokenTypes.BACKTICK, MarkdownTokenTypes.BACKTICK)
                .forEach { child -> builder.append(child.getTextInNode(content)) }
        type in delimiterCounts ->
            children
                .withoutDelimiters(delimiterCounts.getValue(type))
                .forEach { child -> child.appendPlainText(content, builder) }
        children.isEmpty() -> builder.append(
            EntityConverter.replaceEntities(getTextInNode(content), processEntities = true, processEscapes = true)
        )
        else -> children.forEach { child -> child.appendPlainText(content, builder) }
    }
}

/**
 * These nodes without [count] delimiter tokens at each end, or unchanged when either end does not
 * start with that many delimiter tokens.
 */
private fun List<ASTNode>.withoutDelimiters(count: Int): List<ASTNode> {
    val isEnclosed = size >= 2 * count &&
        take(count).all(ASTNode::isDelimiter) &&
        takeLast(count).all(ASTNode::isDelimiter)
    return if (isEnclosed) subList(count, size - count) else this
}

private fun ASTNode.isDelimiter(): Boolean = type == MarkdownTokenTypes.EMPH || type == GFMTokenTypes.TILDE

/** These nodes without the first one if it is [opening] and the last one if it is [closing]. */
private fun List<ASTNode>.withoutEnclosing(opening: IElementType, closing: IElementType): List<ASTNode> =
    filterIndexed { index, node ->
        !(index == 0 && node.type == opening || index == lastIndex && node.type == closing)
    }

internal fun ASTNode.findDescendant(type: IElementType): ASTNode? = children.firstNotNullOfOrNull { child ->
    if (child.type == type) child else child.findDescendant(type)
}
