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

package me.proton.core.drive.pending.upload.presentation.viewstate

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

enum class PendingUploadsAction(
    @DrawableRes val iconResId: Int,
    @StringRes val contentDescriptionResId: Int,
) {
    UPLOAD(
        iconResId = CorePresentation.drawable.ic_proton_arrow_up_line,
        contentDescriptionResId = I18N.string.pending_uploads_action_upload,
    ),
    EXPORT(
        iconResId = CorePresentation.drawable.ic_proton_arrow_down_line,
        contentDescriptionResId = I18N.string.pending_uploads_action_export,
    ),
    DELETE(
        iconResId = CorePresentation.drawable.ic_proton_trash,
        contentDescriptionResId = I18N.string.pending_uploads_action_delete,
    ),
}
