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
package me.proton.core.drive.linktrash.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import me.proton.core.data.room.db.Database
import me.proton.core.data.room.db.migration.DatabaseMigration
import me.proton.core.drive.base.data.db.Column
import me.proton.core.drive.linktrash.data.db.dao.LinkTrashDao
import me.proton.core.drive.linktrash.data.db.dao.TrashMetadataDao
import me.proton.core.drive.linktrash.data.db.dao.TrashWorkDao

interface LinkTrashDatabase : Database {
    val linkTrashDao: LinkTrashDao
    val trashWorkDao: TrashWorkDao
    val trashMetadataDao: TrashMetadataDao

    companion object {
        val MIGRATION_0 = object : DatabaseMigration {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                        DROP TABLE `TrashMetadataEntity`
                    """.trimIndent()
                )
                database.execSQL(
                    """
                        CREATE TABLE `TrashMetadataEntity` (
                            `${Column.USER_ID}` TEXT NOT NULL,
                            `${Column.VOLUME_ID}` TEXT NOT NULL,
                            `${Column.LAST_FETCH_TRASH_TIMESTAMP}` INTEGER,
                            PRIMARY KEY(`${Column.USER_ID}`, `${Column.VOLUME_ID}`),
                            FOREIGN KEY(`${Column.USER_ID}`, `${Column.VOLUME_ID}`)
                                REFERENCES `VolumeEntity`(`${Column.USER_ID}`, `${Column.ID}`)
                                ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                    """.trimIndent())
            }
        }
        val MIGRATION_1 = object : DatabaseMigration {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                        DROP TABLE `LinkTrashStateEntity`
                    """.trimIndent()
                )
                database.execSQL(
                    """
                        CREATE TABLE IF NOT EXISTS `LinkTrashStateEntity` (
                            `${Column.USER_ID}` TEXT NOT NULL,
                            `${Column.VOLUME_ID}` TEXT NOT NULL,
                            `${Column.SHARE_ID}` TEXT NOT NULL,
                            `${Column.LINK_ID}` TEXT NOT NULL,
                            `${Column.STATE}` TEXT NOT NULL,
                            PRIMARY KEY(`${Column.USER_ID}`, `${Column.SHARE_ID}`, `${Column.LINK_ID}`),
                            FOREIGN KEY(`${Column.USER_ID}`, `${Column.SHARE_ID}`, `${Column.LINK_ID}`)
                                REFERENCES `LinkEntity`(`${Column.USER_ID}`, `${Column.SHARE_ID}`, `${Column.ID}`)
                                ON UPDATE NO ACTION ON DELETE CASCADE)
                    """.trimIndent())
                database.execSQL(
                    """
                        CREATE INDEX IF NOT EXISTS `index_LinkTrashStateEntity_user_id` ON `LinkTrashStateEntity` (`user_id`)
                    """.trimIndent()
                )
                database.execSQL(
                    """
                        CREATE INDEX IF NOT EXISTS `index_LinkTrashStateEntity_volume_id` ON `LinkTrashStateEntity` (`volume_id`)
                    """.trimIndent()
                )
                database.execSQL(
                    """
                        CREATE INDEX IF NOT EXISTS `index_LinkTrashStateEntity_share_id` ON `LinkTrashStateEntity` (`share_id`)
                    """.trimIndent()
                )
                database.execSQL(
                    """
                        CREATE INDEX IF NOT EXISTS `index_LinkTrashStateEntity_link_id` ON `LinkTrashStateEntity` (`link_id`)
                    """.trimIndent()
                )
                database.execSQL(
                    """
                        CREATE INDEX IF NOT EXISTS `index_LinkTrashStateEntity_state` ON `LinkTrashStateEntity` (`state`)
                    """.trimIndent()
                )
                database.execSQL(
                    """
                        CREATE INDEX IF NOT EXISTS `index_LinkTrashStateEntity_user_id_share_id_link_id` ON `LinkTrashStateEntity` (`user_id`, `share_id`, `link_id`)
                    """.trimIndent()
                )
            }
        }

        /**
         * Keys trash state on the volume. The `LinkEntity` cascade cannot be expressed on one.
         *
         * The `ShareEntity` join is where the volume comes from, not a filter, so a row whose share
         * is already gone cannot be carried over and is dropped. `ORDER BY` state keeps the copy
         * deterministic when several shares of one volume trashed the same link.
         */
        val MIGRATION_2 = object : DatabaseMigration {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `LinkTrashStateEntity_new` (
                    `user_id` TEXT NOT NULL, `volume_id` TEXT NOT NULL, `link_id` TEXT NOT NULL,
                    `state` TEXT NOT NULL,
                    PRIMARY KEY(`user_id`, `volume_id`, `link_id`),
                    FOREIGN KEY(`user_id`) REFERENCES `AccountEntity`(`userId`)
                        ON UPDATE NO ACTION ON DELETE CASCADE )
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    INSERT OR IGNORE INTO `LinkTrashStateEntity_new` (
                    `user_id`,`volume_id`,`link_id`,`state`
                    ) SELECT
                    `LinkTrashStateEntity`.`user_id`,`ShareEntity`.`volume_id`,
                    `LinkTrashStateEntity`.`link_id`,`LinkTrashStateEntity`.`state`
                    FROM `LinkTrashStateEntity`
                    JOIN `ShareEntity` ON
                        `ShareEntity`.`user_id` = `LinkTrashStateEntity`.`user_id` AND
                        `ShareEntity`.`id` = `LinkTrashStateEntity`.`share_id`
                    ORDER BY CASE `LinkTrashStateEntity`.`state`
                        WHEN 'TRASHED' THEN 0 ELSE 1 END
                    """.trimIndent()
                )
                database.execSQL("DROP TABLE `LinkTrashStateEntity`")
                database.execSQL(
                    "ALTER TABLE `LinkTrashStateEntity_new` RENAME TO `LinkTrashStateEntity`"
                )
                listOf(
                    "user_id" to "`user_id`",
                    "volume_id" to "`volume_id`",
                    "link_id" to "`link_id`",
                    "state" to "`state`",
                    "user_id_volume_id_link_id" to "`user_id`, `volume_id`, `link_id`",
                ).forEach { (suffix, columns) ->
                    database.execSQL(
                        """
                        CREATE INDEX IF NOT EXISTS `index_LinkTrashStateEntity_$suffix`
                        ON `LinkTrashStateEntity` ($columns)
                        """.trimIndent()
                    )
                }
            }
        }

    }
}
