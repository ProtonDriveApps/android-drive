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
import com.mikepenz.markdown.model.ReferenceLinkHandler
import com.mikepenz.markdown.utils.getUnescapedTextInNode
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import java.util.Locale

/**
 * An image of a Markdown document: its [source] as the renderer resolves it, the alt text of its
 * first occurrence, and how it may be shown.
 */
data class MarkdownImage(
    val source: String,
    val altText: String?,
    val kind: Kind,
) {
    enum class Kind {
        /** A base64 `data:image/…` URI, decoded without any request. */
        Embedded,

        /** An `http` or `https` URL with a host, loaded through the image proxy. */
        Remote,

        /** Anything else (other schemes, relative paths, other `data:` URIs): shown as its alt text. */
        Unsupported,
    }
}

/**
 * The distinct images of the document [root] parsed from [content], in document order, each with
 * the alt text of its first occurrence: images in paragraphs, headings, lists, quotes, tables and
 * link text. Images whose source does not resolve (an undefined reference) are left out, as the
 * renderer draws nothing for them.
 */
internal fun collectMarkdownImages(
    root: ASTNode,
    content: String,
    referenceLinkHandler: ReferenceLinkHandler?,
): List<MarkdownImage> {
    val images = LinkedHashMap<String, MarkdownImage>()
    root.forEachMarkdownImageNode { imageNode ->
        val source = imageNode.markdownImageSource(content, referenceLinkHandler) ?: return@forEachMarkdownImageNode
        if (source !in images) {
            images[source] = MarkdownImage(
                source = source,
                altText = imageNode.imageAltText(content),
                kind = markdownImageKind(source),
            )
        }
    }
    return images.values.toList()
}

/**
 * Calls [action] for every image node below this node, in document order. The description of an
 * image is its alt text, so images inside it are not visited.
 */
internal fun ASTNode.forEachMarkdownImageNode(action: (ASTNode) -> Unit) {
    children.forEach { child ->
        if (child.type == MarkdownElementTypes.IMAGE) {
            action(child)
        } else {
            child.forEachMarkdownImageNode(action)
        }
    }
}

/**
 * The source of this image node exactly as the renderer (0.41.0) resolves it: the first link
 * destination with backslash escapes processed, otherwise the label of a full or short reference
 * looked up in [referenceLinkHandler]; null when neither gives a non-empty source.
 */
internal fun ASTNode.markdownImageSource(content: String, referenceLinkHandler: ReferenceLinkHandler?): String? =
    findDescendant(MarkdownElementTypes.LINK_DESTINATION)?.getUnescapedTextInNode(content)
        ?: referenceLink()
            ?.findChildOfType(MarkdownElementTypes.LINK_LABEL)
            ?.getUnescapedTextInNode(content)
            ?.let { label -> referenceLinkHandler?.find(label) }
            ?.takeIf { source -> source.isNotEmpty() }

private fun ASTNode.referenceLink(): ASTNode? =
    findDescendant(MarkdownElementTypes.FULL_REFERENCE_LINK)
        ?: findDescendant(MarkdownElementTypes.SHORT_REFERENCE_LINK)

/**
 * How an image with [source] may be shown. Sources with control or invisible formatting characters
 * are [MarkdownImage.Kind.Unsupported], as such links are not opened either.
 */
internal fun markdownImageKind(source: String): MarkdownImage.Kind = when {
    source.hasControlOrFormat() -> MarkdownImage.Kind.Unsupported
    embeddedImagePrefix.containsMatchIn(source) -> MarkdownImage.Kind.Embedded
    source.isRemoteImageUrl() -> MarkdownImage.Kind.Remote
    else -> MarkdownImage.Kind.Unsupported
}

/** The base64 payload of an embedded image's [source], or null when it is not one. */
internal fun embeddedImagePayload(source: String): String? =
    embeddedImagePrefix.find(source)?.let { match -> source.substring(match.range.last + 1) }

/** `data:image/<subtype>`, optional parameters, then `;base64,` (case insensitive). */
private val embeddedImagePrefix = Regex("^data:image/[a-z0-9.+-]+(;[^;,]*)*;base64,", RegexOption.IGNORE_CASE)

private fun String.isRemoteImageUrl(): Boolean {
    val uri = Uri.parse(this)
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    return (scheme == "http" || scheme == "https") && !uri.host.isNullOrEmpty()
}
