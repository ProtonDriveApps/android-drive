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

package me.proton.core.drive.pending.upload.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import me.proton.core.data.room.db.Database
import me.proton.core.data.room.db.migration.DatabaseMigration
import me.proton.core.drive.pending.upload.data.db.dao.DocumentsProviderSavedFileDao
import me.proton.core.drive.pending.upload.data.db.dao.PendingUploadDao

interface PendingUploadDatabase : Database {
    val pendingUploadDao: PendingUploadDao
    val documentsProviderSavedFileDao: DocumentsProviderSavedFileDao

    companion object {
        val MIGRATION_0 = object : DatabaseMigration {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `PendingUploadEntity` (
                    `user_id` TEXT NOT NULL,
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `mime_type` TEXT NOT NULL,
                    `size` INTEGER NOT NULL,
                    `origin` TEXT NOT NULL,
                    `destination_share_id` TEXT,
                    `destination_folder_id` TEXT,
                    `created_at` INTEGER NOT NULL,
                    `is_complete` INTEGER NOT NULL,
                    `last_outcome` TEXT,
                    `last_reason` TEXT,

                    PRIMARY KEY(`user_id`, `id`),
                    FOREIGN KEY(`user_id`) REFERENCES `AccountEntity`(`userId`)
                    ON UPDATE NO ACTION ON DELETE CASCADE )
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `DocumentsProviderSavedFileEntity` (
                    `user_id` TEXT NOT NULL,
                    `pending_upload_id` TEXT NOT NULL,
                    `share_id` TEXT NOT NULL,
                    `link_id` TEXT NOT NULL,
                    PRIMARY KEY(`user_id`, `pending_upload_id`),
                    FOREIGN KEY(`user_id`) REFERENCES `AccountEntity`(`userId`)
                    ON UPDATE NO ACTION ON DELETE CASCADE )
                    """.trimIndent()
                )
            }
        }
    }
}
