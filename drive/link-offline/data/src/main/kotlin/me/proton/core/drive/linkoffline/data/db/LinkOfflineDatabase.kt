/*
 * Copyright (c) 2021-2023 Proton AG.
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
package me.proton.core.drive.linkoffline.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import me.proton.core.data.room.db.Database
import me.proton.core.data.room.db.migration.DatabaseMigration

interface LinkOfflineDatabase : Database {
    val linkOfflineDao: LinkOfflineDao

    companion object {
        /** Keys the offline mark on the volume. The `LinkEntity` cascade cannot be expressed on one. */
        val MIGRATION_0 = object : DatabaseMigration {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `LinkOfflineEntity_new` (
                    `user_id` TEXT NOT NULL, `volume_id` TEXT NOT NULL, `link_id` TEXT NOT NULL,
                    PRIMARY KEY(`user_id`, `volume_id`, `link_id`),
                    FOREIGN KEY(`user_id`) REFERENCES `AccountEntity`(`userId`)
                        ON UPDATE NO ACTION ON DELETE CASCADE )
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    INSERT OR IGNORE INTO `LinkOfflineEntity_new` (
                    `user_id`,`volume_id`,`link_id`
                    ) SELECT
                    `LinkOfflineEntity`.`user_id`,`ShareEntity`.`volume_id`,
                    `LinkOfflineEntity`.`link_id`
                    FROM `LinkOfflineEntity`
                    JOIN `ShareEntity` ON
                        `ShareEntity`.`user_id` = `LinkOfflineEntity`.`user_id` AND
                        `ShareEntity`.`id` = `LinkOfflineEntity`.`share_id`
                    """.trimIndent()
                )
                database.execSQL("DROP TABLE `LinkOfflineEntity`")
                database.execSQL("ALTER TABLE `LinkOfflineEntity_new` RENAME TO `LinkOfflineEntity`")
                listOf(
                    "CREATE INDEX IF NOT EXISTS `index_LinkOfflineEntity_user_id` ON `LinkOfflineEntity` (`user_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_LinkOfflineEntity_link_id` ON `LinkOfflineEntity` (`link_id`)",
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_LinkOfflineEntity_user_id_volume_id_link_id` ON `LinkOfflineEntity` (`user_id`, `volume_id`, `link_id`)",
                ).forEach(database::execSQL)
            }
        }
    }
}
