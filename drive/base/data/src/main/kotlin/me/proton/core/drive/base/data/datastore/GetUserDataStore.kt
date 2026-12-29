/*
 * Copyright (c) 2024 Proton AG.
 * This file is part of Proton Drive.
 *
 * Proton Drive is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Drive is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Drive.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.core.drive.base.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.provider.StorageLocationProvider
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GetUserDataStore @Inject constructor(
    private val storageLocationProvider: StorageLocationProvider,
) {
    private val mutex = Mutex()
    private val userDataStore = mutableMapOf<UserId, DataStore<Preferences>>()

    suspend operator fun invoke(userId: UserId): DataStore<Preferences> = mutex.withLock {
        userDataStore.getOrPut(userId) {
            val parent = storageLocationProvider.getPermanentFolder(userId, DATASTORE_ROOT)
            val file = File(parent, DATASTORE_USER_PREFERENCES_FILE)
            PreferenceDataStoreFactory.create(
                produceFile = { file }
            )
        }
    }

    /**
     * Every key ever written to the user DataStore. Never remove or rename an entry, even when
     * it is no longer used: existing installs still have the value on disk, and reusing the
     * name later would read an old, unrelated value.
     * Keys must be plain string literals — no interpolation or computed names — so the full
     * set is visible here at a glance.
     */
    companion object {
        private const val DATASTORE_ROOT = "datastore"
        private const val DATASTORE_USER_PREFERENCES_FILE = "user.preferences_pb"
        private const val KEY_MIGRATION_KEY_PACKET_LAST_UPDATE = "migration_key_packet_last_update"
        private const val KEY_CREATE_DOCUMENT_ACTION_INVOKED = "create_document_action_invoked"
        private const val KEY_NOTIFICATION_PERMISSION_RATIONALE_REJECTED = "notification_permission_rationale_rejected"
        private const val KEY_NEW_ALBUM_NAME = "new_album_name"
        private const val KEY_PHOTOS_MIGRATION_TAGS_LAST_FINISHED_UPDATE = "key_photos_migration_tags_last_finished_update"
        private const val KEY_DOWNLOAD_WORK_MANAGER_CANCELLED_ALL = "key_download_work_manager_cancelled_all"
        private const val KEY_UPLOAD_FOLDER_ACTION_INVOKED = "upload_folder_action_invoked"
        private const val KEY_SCAN_DOCUMENT_ACTION_INVOKED = "scan_document_action_invoked"
        private const val KEY_SPRING_SALE_PROMO_2026_LAST_SHOWN = "spring_sale_promo_2026_last_shown"
        // Retired (Q3 2026 promo); kept so the key name is never reused for a different type.
        @Suppress("UnusedPrivateProperty")
        private const val KEY_Q3_CAMPAIGN_PROMO_2026_LAST_SHOWN = "q3_campaign_promo_2026_last_shown"
        private const val KEY_NEW_EDITOR_PERMISSIONS_DISMISSED = "new_editor_permissions_dismissed"
        private const val KEY_NEW_EDITOR_PERMISSIONS_FIRST_SHOWN = "new_editor_permissions_first_shown"
        private const val KEY_BLACK_FRIDAY_2026_FREE_PROMO_LAST_SHOWN = "black_friday_2026_free_last_shown"
        private const val KEY_BLACK_FRIDAY_2026_UPGRADE_PROMO_LAST_SHOWN = "black_friday_2026_upgrade_last_shown"
        private const val KEY_MARKDOWN_PREVIEW_LOAD_REMOTE_IMAGES = "markdown_preview_load_remote_images"
        private const val KEY_AUDIO_RECORDING_TRANSCRIPTION_LANGUAGE = "audio_recording_transcription_language"
        private const val KEY_UPGRADE_HINT_SNOOZED_AT = "upgrade_hint_snoozed_at"
        private const val KEY_UPGRADE_HINT_SNOOZED_BANNER = "upgrade_hint_snoozed_banner"
    }

    data object Keys {
        val migrationKeyPacketLastUpdate get() = longPreferencesKey(KEY_MIGRATION_KEY_PACKET_LAST_UPDATE)
        val createDocumentActionInvoked get() = booleanPreferencesKey(KEY_CREATE_DOCUMENT_ACTION_INVOKED)
        val notificationPermissionRationaleRejected get() = booleanPreferencesKey(
            KEY_NOTIFICATION_PERMISSION_RATIONALE_REJECTED
        )
        val newAlbumName get() = stringPreferencesKey(KEY_NEW_ALBUM_NAME)
        val photosMigrationTagsLastFinishedUpdate get() = longPreferencesKey(KEY_PHOTOS_MIGRATION_TAGS_LAST_FINISHED_UPDATE)
        val scanDocumentActionInvoked get() = booleanPreferencesKey(KEY_SCAN_DOCUMENT_ACTION_INVOKED)
        val newEditorPermissionsDismissed get() = booleanPreferencesKey(KEY_NEW_EDITOR_PERMISSIONS_DISMISSED)
        val newEditorPermissionsFirstShown get() = longPreferencesKey(KEY_NEW_EDITOR_PERMISSIONS_FIRST_SHOWN)
        val blackFriday2026FreePromoLastShown get() = longPreferencesKey(KEY_BLACK_FRIDAY_2026_FREE_PROMO_LAST_SHOWN)
        val blackFriday2026UpgradePromoLastShown get() = longPreferencesKey(
            KEY_BLACK_FRIDAY_2026_UPGRADE_PROMO_LAST_SHOWN
        )
        val markdownPreviewLoadRemoteImages get() = booleanPreferencesKey(KEY_MARKDOWN_PREVIEW_LOAD_REMOTE_IMAGES)
        val audioRecordingTranscriptionLanguage get() = stringPreferencesKey(KEY_AUDIO_RECORDING_TRANSCRIPTION_LANGUAGE)
        val upgradeHintSnoozedAt get() = longPreferencesKey(KEY_UPGRADE_HINT_SNOOZED_AT)
        val upgradeHintSnoozedBanner get() = stringPreferencesKey(KEY_UPGRADE_HINT_SNOOZED_BANNER)
    }
}
