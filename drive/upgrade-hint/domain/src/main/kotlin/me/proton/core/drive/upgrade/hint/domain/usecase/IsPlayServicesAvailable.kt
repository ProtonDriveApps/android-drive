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

package me.proton.core.drive.upgrade.hint.domain.usecase

import me.proton.core.drive.upgrade.hint.domain.provider.PlayServicesProvider
import javax.inject.Inject

/** Decides whether the app is updated through the Play Store rather than the download page. */
class IsPlayServicesAvailable @Inject constructor(
    private val playServicesProvider: PlayServicesProvider
) {

    operator fun invoke(): Boolean = playServicesProvider.isAvailable()
}
