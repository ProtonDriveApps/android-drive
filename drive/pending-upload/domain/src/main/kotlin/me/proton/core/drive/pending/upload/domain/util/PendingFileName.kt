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

package me.proton.core.drive.pending.upload.domain.util

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Base64

object PendingFileName {
    const val MAX_NAME_BYTES = 191
    const val INCOMING = ".incoming"

    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val base64UrlAlphabet = Regex("[A-Za-z0-9_-]+")

    fun encode(name: String): String = encoder.encodeToString(name.toUtf8().shortened())

    fun decode(fileName: String): Result<String> = runCatching {
        require(base64UrlAlphabet.matches(fileName)) { "Not a base64url name" }
        val bytes = Base64.getUrlDecoder().decode(fileName)
        require(encoder.encodeToString(bytes) == fileName) { "Not a canonical base64url name" }
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }

    fun shorten(name: String): String = String(name.toUtf8().shortened(), Charsets.UTF_8)

    private fun String.toUtf8(): ByteArray = toByteArray(Charsets.UTF_8)

    private fun ByteArray.shortened(): ByteArray {
        if (size <= MAX_NAME_BYTES) return this
        val dot = lastIndexOf('.'.code.toByte())
        if (dot > 0) {
            val baseEnd = codePointBoundary(MAX_NAME_BYTES - (size - dot))
            if (baseEnd > 0) return copyOfRange(0, baseEnd) + copyOfRange(dot, size)
        }
        return copyOfRange(0, codePointBoundary(MAX_NAME_BYTES))
    }

    private fun ByteArray.codePointBoundary(limit: Int): Int {
        var end = limit.coerceAtLeast(0)
        while (end > 0 && this[end].isContinuation) end--
        return end
    }

    private val Byte.isContinuation: Boolean get() = (toInt() and 0xC0) == 0x80
}
