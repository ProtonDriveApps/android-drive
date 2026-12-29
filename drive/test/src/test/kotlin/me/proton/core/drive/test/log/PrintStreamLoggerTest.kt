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

package me.proton.core.drive.test.log

import me.proton.core.drive.test.log.PrintStreamLogger.LoggedMessage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream

class PrintStreamLoggerTest {

    private val logger = PrintStreamLogger(PrintStream(ByteArrayOutputStream()), PrintStream(ByteArrayOutputStream()))

    @Test
    fun `each message without a throwable is recorded with its tag and level`() {
        logger.v("tag-v", "verbose")
        logger.d("tag-d", "debug")
        logger.i("tag-i", "info")
        logger.w("tag-w", "warning")
        logger.e("tag-e", "error")

        assertEquals(
            listOf(
                LoggedMessage("tag-v", "verbose", 'v'),
                LoggedMessage("tag-d", "debug", 'd'),
                LoggedMessage("tag-i", "info", 'i'),
                LoggedMessage("tag-w", "warning", 'w'),
                LoggedMessage("tag-e", "error", 'e'),
            ),
            logger.loggedMessages,
        )
        assertEquals(emptyList<PrintStreamLogger.LoggedThrowable>(), logger.loggedThrowables)
    }

    @Test
    fun `a message logged with a throwable is not recorded as a message`() {
        logger.w("tag", IllegalStateException("error"), "warning")

        assertEquals(emptyList<LoggedMessage>(), logger.loggedMessages)
        assertEquals(1, logger.loggedThrowables.size)
    }
}
