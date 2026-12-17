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

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.icu.text.IDNA
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.defaultSmallWeak
import me.proton.core.drive.base.presentation.component.ProtonAlertDialog
import me.proton.core.drive.base.presentation.component.ProtonAlertDialogButton
import me.proton.core.drive.base.presentation.component.ProtonAlertDialogText
import me.proton.core.drive.base.presentation.theme.DriveTheme
import java.util.Locale
import me.proton.core.drive.i18n.R as I18N

private const val SCHEME_HTTP = "http"
private const val SCHEME_HTTPS = "https"
private const val SCHEME_MAILTO = "mailto"
private val mailtoRecipientFields = setOf("to", "cc", "bcc")

/**
 * A link tapped in a Markdown file that may be opened after confirmation.
 *
 * @property destination what is opened, and shown in full in the confirmation.
 * @property target what the confirmation names as the place the link goes to: the host of a web
 * link, or every recipient of a `mailto` link, with domains in ASCII (punycode) so lookalike letters
 * cannot pass for another domain.
 */
internal data class MarkdownLink(val destination: String, val target: String)

/**
 * The [MarkdownLink] for a tapped [destination], or null when it must not be opened.
 *
 * Only absolute `http` and `https` destinations with a host, and `mailto` destinations with at
 * least one recipient, every recipient a valid address, and no fragment (scheme case insensitive)
 * are opened. Any other scheme, relative links (including `www.…` written as an inline link
 * destination), in-document anchors, empty destinations, destinations containing control or
 * invisible formatting characters (such as bidirectional overrides, which could make the
 * confirmation show a different destination than the one opened), and domains that cannot be
 * converted to ASCII the way browsers do are not.
 */
internal fun markdownLink(destination: String): MarkdownLink? {
    if (destination.isBlank() || destination.hasControlOrFormat()) return null
    val uri = Uri.parse(destination)
    val target = when (uri.scheme?.lowercase(Locale.ROOT)) {
        SCHEME_HTTP, SCHEME_HTTPS -> uri.host?.toAsciiDomain()
        SCHEME_MAILTO -> uri.takeIf { it.encodedFragment == null }
            ?.encodedSchemeSpecificPart
            ?.mailtoRecipients()
            ?.joinToString(", ")
        else -> null
    } ?: return null
    return MarkdownLink(destination = destination, target = target)
}

internal fun isOpenableMarkdownLink(destination: String): Boolean = markdownLink(destination) != null

/** The GFM autolink destination for a `www.…` autolink's [text]: GFM opens it over `http`. */
internal fun wwwAutolinkDestination(text: String): String = "$SCHEME_HTTP://$text"

/**
 * The recipients of a `mailto` link from its encoded scheme-specific part: the addresses before `?`
 * and in `to`, `cc` and `bcc` fields, each with its domain in ASCII. Null when there is none, or one
 * is not a valid address.
 *
 * Mail apps read the fields in two ways: as RFC 6068 defines (split the encoded query, then decode
 * each field name and value), or as `android.net.MailTo` does (decode the whole query, then split
 * it, so an encoded `%26bcc%3D…` inside another field becomes a field of its own). The recipients
 * of both readings are named. A `mailto` link with a fragment is not opened: it has no meaning in
 * `mailto`, and both readings ignore it, so a mail app reading the raw link could find recipients
 * in it that the confirmation did not name.
 */
private fun String.mailtoRecipients(): List<String>? {
    val encodedQuery = substringAfter('?', missingDelimiterValue = "")
    val fieldValues = encodedQuery.recipientFieldValues() + Uri.decode(encodedQuery).recipientFieldValues()
    return (listOf(Uri.decode(substringBefore('?'))) + fieldValues)
        .flatMap { addresses -> addresses.split(',') }
        .map { address -> address.trim() }
        .filter { address -> address.isNotEmpty() }
        .map { address -> address.toAsciiAddress() ?: return null }
        .distinct()
        .takeIf { recipients -> recipients.isNotEmpty() }
}

/** The decoded values of the `to`, `cc` and `bcc` fields (names decoded, case insensitive). */
private fun String.recipientFieldValues(): List<String> = split('&')
    .filter { field -> Uri.decode(field.substringBefore('=')).lowercase(Locale.ROOT) in mailtoRecipientFields }
    .map { field -> Uri.decode(field.substringAfter('=', missingDelimiterValue = "")) }

private fun String.toAsciiAddress(): String? {
    val local = substringBeforeLast('@', missingDelimiterValue = "")
    val domain = substringAfterLast('@', missingDelimiterValue = "")
    if (local.isEmpty() || hasControlOrFormat()) return null
    return domain.toAsciiDomain()?.let { asciiDomain -> "$local@$asciiDomain" }
}

/**
 * This domain in ASCII as browsers resolve it (UTS #46, non-transitional, as the WHATWG URL
 * standard), or null when it is empty or cannot be converted. `java.net.IDN` is not used: its
 * IDNA2003 mapping turns `ß` into `ss`, naming a different domain than the one opened.
 */
private fun String.toAsciiDomain(): String? {
    if (isEmpty() || hasControlOrFormat()) return null
    val info = IDNA.Info()
    val ascii = StringBuilder()
    uts46.nameToASCII(this, ascii, info)
    val hasErrors = info.errors.any { error -> error !in browserIgnoredErrors }
    return ascii.toString().lowercase(Locale.ROOT).takeIf { domain -> !hasErrors && domain.isNotEmpty() }
}

/**
 * Errors ICU always reports that browsers ignore (the WHATWG URL standard runs UTS #46 with
 * CheckHyphens and VerifyDnsLength off), so links to such hosts are still opened.
 */
private val browserIgnoredErrors = setOf(
    IDNA.Error.LEADING_HYPHEN,
    IDNA.Error.TRAILING_HYPHEN,
    IDNA.Error.HYPHEN_3_4,
    IDNA.Error.EMPTY_LABEL,
    IDNA.Error.LABEL_TOO_LONG,
    IDNA.Error.DOMAIN_NAME_TOO_LONG,
)

private val uts46: IDNA = IDNA.getUTS46Instance(
    IDNA.NONTRANSITIONAL_TO_ASCII or IDNA.CHECK_BIDI or IDNA.CHECK_CONTEXTJ,
)

internal fun String.hasControlOrFormat(): Boolean = codePoints().anyMatch(::isControlOrFormat)

private fun isControlOrFormat(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
    Character.CONTROL,
    Character.FORMAT,
    Character.LINE_SEPARATOR,
    Character.PARAGRAPH_SEPARATOR,
    -> true
    else -> false
}

/**
 * Opens [destination] in another app with a browsable `ACTION_VIEW`. Returns false when no app can
 * open it.
 */
internal fun Context.openMarkdownLink(destination: String): Boolean = try {
    startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(destination).normalizeScheme())
            .addCategory(Intent.CATEGORY_BROWSABLE)
    )
    true
} catch (_: ActivityNotFoundException) {
    false
}

/**
 * Asks to confirm opening [link]. It names the link's target first, then shows the full
 * destination, left to right and scrollable, so no part of a long destination is hidden.
 */
@Composable
internal fun MarkdownOpenLinkDialog(
    link: MarkdownLink,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ProtonAlertDialog(
        onDismissRequest = onDismiss,
        titleResId = I18N.string.preview_markdown_open_link_title,
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .testTag(MarkdownPreviewTestTag.openLinkText),
            ) {
                ProtonAlertDialogText(
                    text = stringResource(I18N.string.preview_markdown_open_link_message, link.target),
                )
                Text(
                    text = link.destination,
                    style = ProtonTheme.typography.defaultSmallWeak.copy(textDirection = TextDirection.Ltr),
                    modifier = Modifier.padding(top = ProtonDimens.SmallSpacing),
                )
            }
        },
        confirmButton = {
            ProtonAlertDialogButton(
                titleResId = I18N.string.preview_markdown_open_link_action,
                onClick = onConfirm,
                modifier = Modifier.testTag(MarkdownPreviewTestTag.openLinkConfirm),
            )
        },
        dismissButton = {
            ProtonAlertDialogButton(
                titleResId = I18N.string.common_cancel_action,
                onClick = onDismiss,
                modifier = Modifier.testTag(MarkdownPreviewTestTag.openLinkCancel),
            )
        },
        modifier = modifier.testTag(MarkdownPreviewTestTag.openLinkDialog),
    )
}

@Preview
@Composable
fun PreviewMarkdownOpenLinkDialogLight() {
    DriveTheme(isDark = false) {
        Surface {
            MarkdownOpenLinkDialog(
                link = MarkdownLink(destination = "https://example.com/page", target = "example.com"),
                onConfirm = {},
                onDismiss = {},
            )
        }
    }
}

@Preview
@Composable
fun PreviewMarkdownOpenLinkDialogDark() {
    DriveTheme(isDark = true) {
        Surface {
            MarkdownOpenLinkDialog(
                link = MarkdownLink(destination = "https://example.com/page", target = "example.com"),
                onConfirm = {},
                onDismiss = {},
            )
        }
    }
}
