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

package me.proton.core.drive.base.data.provider

import android.content.ContentResolver
import android.net.Uri
import me.proton.core.drive.base.domain.provider.FileUriProvider
import java.io.File

class FileUriProviderImpl : FileUriProvider {

    override fun uriString(file: File): String = Uri.fromFile(file).toString()

    override fun file(uriString: String): File? = Uri.parse(uriString)
        .takeIf { uri -> uri.scheme == ContentResolver.SCHEME_FILE }
        ?.path
        ?.let(::File)
}
