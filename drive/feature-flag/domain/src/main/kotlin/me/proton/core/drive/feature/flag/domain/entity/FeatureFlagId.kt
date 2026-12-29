/*
 * Copyright (c) 2023-2024 Proton AG.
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

package me.proton.core.drive.feature.flag.domain.entity

import me.proton.core.domain.entity.UserId

sealed class FeatureFlagId(open val userId: UserId, open val id: String) {

    data class Unleash(override val userId: UserId, override val id: String) : FeatureFlagId(userId, id)
    data class Legacy(override val userId: UserId, override val id: String) : FeatureFlagId(userId, id)

    @Suppress("TooManyFunctions")
    companion object {
        const val DRIVE_PHOTOS_UPLOAD_DISABLED = "DrivePhotosUploadDisabled"
        const val DRIVE_SHARING_DEVELOPMENT = "DriveSharingDevelopment"
        const val DRIVE_SHARING_DISABLED = "DriveSharingDisabled"
        const val DRIVE_SHARING_EXTERNAL_INVITATIONS_DISABLED = "DriveSharingExternalInvitationsDisabled"
        const val DRIVE_ANDROID_WHATS_NEW = "DriveAndroidWhatsNew"
        const val DRIVE_ANDROID_USER_LOG_DISABLED = "DriveAndroidUserLogDisabled"
        const val DRIVE_PUBLIC_SHARE_EDIT_MODE_DISABLED = "DrivePublicShareEditModeDisabled"
        const val DRIVE_DYNAMIC_ENTITLEMENT_CONFIGURATION = "DriveDynamicEntitlementConfiguration"
        const val RATING_ANDROID_DRIVE = "RatingAndroidDrive"
        const val DRIVE_ANDROID_ALBUMS_PUBLIC_SHARE = "DriveAndroidAlbumsPublicShare"
        const val DOCS_SHEETS_ENABLED = "DocsSheetsEnabled"
        const val DOCS_CREATE_NEW_SHEET_ON_MOBILE_ENABLED = "DocsCreateNewSheetOnMobileEnabled"
        const val DOCS_SHEETS_DISABLED = "DocsSheetsDisabled"
        const val DRIVE_PHOTOS_TAGS_MIGRATION_DISABLED = "DrivePhotosTagsMigrationDisabled"
        const val DRIVE_DOWNLOAD_VERIFICATION_DISABLED = "DriveDownloadVerificationDisabled"
        const val DRIVE_UPLOAD_VERIFICATION_DISABLED = "DriveUploadVerificationDisabled"
        const val DRIVE_ANDROID_DOWNLOAD_FILE_PROGRESS_NOTIFICATION_DISABLED = "DriveAndroidDownloadFileProgressNotificationDisabled"
        const val DRIVE_MOBILE_UPSELL_PLAN = "DriveMobileUpsellPlan"
        const val DRIVE_ANDROID_SDK_UPDATE_PHOTOS = "DriveAndroidSDKUpdatePhotos"
        const val DRIVE_ANDROID_SDK_MOVE = "DriveAndroidSDKMove"
        const val DRIVE_ANDROID_SDK_GET_NODE = "DriveAndroidSDKGetNode"
        const val DRIVE_ANDROID_SDK_QUEUE_FULL_CONSTRAINT = "DriveAndroidSDKQueueFullConstraint"
        const val DRIVE_ANDROID_SDK_PHOTOS_CREATE_ALBUM = "DriveAndroidSDKPhotosCreateAlbum"
        const val DRIVE_ANDROID_SDK_PHOTOS_UPDATE_ALBUM = "DriveAndroidSDKPhotosUpdateAlbum"
        const val DRIVE_ANDROID_SDK_PHOTOS_SAVE_TO_TIMELINE = "DriveAndroidSDKPhotosSaveToTimeline"
        const val DRIVE_ANDROID_SDK_PHOTOS_DELETE_ALBUM = "DriveAndroidSDKPhotosDeleteAlbum"
        const val DRIVE_ANDROID_SDK_PHOTOS_ADD_TO_ALBUM = "DriveAndroidSDKPhotosAddToAlbum"
        const val DRIVE_ANDROID_SDK_PHOTOS_REMOVE_FROM_ALBUM = "DriveAndroidSDKPhotosRemoveFromAlbum"
        const val DRIVE_ANDROID_SDK_PHOTOS_DUPLICITIES = "DriveAndroidSDKPhotosDuplicities"
        const val DRIVE_ANDROID_PHOTOS_SEPARATOR_SELECTION_DISABLED = "DriveAndroidPhotosSeparatorSelectionDisabled"
        const val DRIVE_ANDROID_BLACK_FRIDAY_2026 = "DriveAndroidBlackFriday2026"
        const val DRIVE_ANDROID_BLACK_FRIDAY_2026_UPGRADE = "DriveAndroidBlackFriday2026Upgrade"
        const val DRIVE_ANDROID_BLACK_FRIDAY_UPGRADE_OPT_OUT = "DriveAndroidBlackFridayUpgradeOptOut"
        const val DRIVE_ANDROID_OPEN_WITH = "DriveAndroidOpenWith"
        const val DRIVE_ANDROID_MARKDOWN_PREVIEW = "DriveAndroidMarkdownPreview"
        const val DRIVE_ANDROID_DOCUMENTS_PROVIDER_UPLOAD_DISABLED = "DriveAndroidDocumentsProviderUploadDisabled"
        const val DRIVE_ANDROID_AUDIO_RECORDING = "DriveAndroidAudioRecording"
        const val DRIVE_ANDROID_UPGRADE_HINTS_DISABLED = "DriveAndroidUpgradeHintsDisabled"
        const val DRIVE_ANDROID_PENDING_UPLOAD_FAILED_NOTIFICATION = "DriveAndroidPendingUploadFailedNotification"

        internal var developments : List<String> = listOf(
        )

        fun drivePhotosUploadDisabled(userId: UserId) = Unleash(userId, DRIVE_PHOTOS_UPLOAD_DISABLED)
        fun driveSharingDevelopment(userId: UserId) = Unleash(userId, DRIVE_SHARING_DEVELOPMENT)
        fun driveSharingDisabled(userId: UserId) = Unleash(userId, DRIVE_SHARING_DISABLED)
        fun driveSharingExternalInvitationsDisabled(userId: UserId) = Unleash(userId, DRIVE_SHARING_EXTERNAL_INVITATIONS_DISABLED)
        fun driveAndroidWhatsNew(userId: UserId) = Unleash(userId, DRIVE_ANDROID_WHATS_NEW)
        fun driveAndroidUserLogDisabled(userId: UserId) = Unleash(userId, DRIVE_ANDROID_USER_LOG_DISABLED)
        fun drivePublicShareEditModeDisabled(userId: UserId) = Unleash(userId, DRIVE_PUBLIC_SHARE_EDIT_MODE_DISABLED)
        fun driveDynamicEntitlementConfiguration(userId: UserId) = Unleash(userId, DRIVE_DYNAMIC_ENTITLEMENT_CONFIGURATION)
        fun ratingAndroidDrive(userId: UserId) = Legacy(userId, RATING_ANDROID_DRIVE)
        fun driveAndroidAlbumsPublicShare(userId: UserId) = Unleash(userId, DRIVE_ANDROID_ALBUMS_PUBLIC_SHARE)
        fun docsSheetsEnabled(userId: UserId) = Unleash(userId, DOCS_SHEETS_ENABLED)
        fun docsCreateNewSheetOnMobileEnabled(userId: UserId) = Unleash(userId, DOCS_CREATE_NEW_SHEET_ON_MOBILE_ENABLED)
        fun docsSheetsDisabled(userId: UserId) = Unleash(userId, DOCS_SHEETS_DISABLED)
        fun drivePhotosTagsMigrationDisabled(userId: UserId) = Unleash(userId, DRIVE_PHOTOS_TAGS_MIGRATION_DISABLED)
        fun driveAndroidSDKUpdatePhotos(userId: UserId) = Unleash(userId, DRIVE_ANDROID_SDK_UPDATE_PHOTOS)
        fun driveAndroidSDKMove(userId: UserId) = Unleash(userId, DRIVE_ANDROID_SDK_MOVE)
        fun driveAndroidSDKGetNode(userId: UserId) = Unleash(userId, DRIVE_ANDROID_SDK_GET_NODE)
        fun driveAndroidSDKQueueFullConstraint(userId: UserId) =
            Unleash(userId, DRIVE_ANDROID_SDK_QUEUE_FULL_CONSTRAINT)
        fun driveAndroidSDKPhotosCreateAlbum(userId: UserId) = Unleash(userId, DRIVE_ANDROID_SDK_PHOTOS_CREATE_ALBUM)
        fun driveAndroidSDKPhotosUpdateAlbum(userId: UserId) = Unleash(userId, DRIVE_ANDROID_SDK_PHOTOS_UPDATE_ALBUM)
        fun driveAndroidSDKPhotosSaveToTimeline(userId: UserId) =
            Unleash(userId, DRIVE_ANDROID_SDK_PHOTOS_SAVE_TO_TIMELINE)
        fun driveAndroidSDKPhotosDeleteAlbum(userId: UserId) = Unleash(userId, DRIVE_ANDROID_SDK_PHOTOS_DELETE_ALBUM)
        fun driveAndroidSDKPhotosAddToAlbum(userId: UserId) = Unleash(userId, DRIVE_ANDROID_SDK_PHOTOS_ADD_TO_ALBUM)
        fun driveAndroidSDKPhotosRemoveFromAlbum(userId: UserId) =
            Unleash(userId, DRIVE_ANDROID_SDK_PHOTOS_REMOVE_FROM_ALBUM)
        fun driveAndroidSDKPhotosDuplicities(userId: UserId) = Unleash(userId, DRIVE_ANDROID_SDK_PHOTOS_DUPLICITIES)
        fun driveDownloadVerificationDisabled(userId: UserId) = Unleash(userId, DRIVE_DOWNLOAD_VERIFICATION_DISABLED)
        fun driveUploadVerificationDisabled(userId: UserId) = Unleash(userId, DRIVE_UPLOAD_VERIFICATION_DISABLED)
        fun driveAndroidDownloadFileProgressNotificationDisabled(userId: UserId) = Unleash(userId, DRIVE_ANDROID_DOWNLOAD_FILE_PROGRESS_NOTIFICATION_DISABLED)
        fun driveMobileUpsellPlan(userId: UserId) = Unleash(userId, DRIVE_MOBILE_UPSELL_PLAN)
        fun driveAndroidPhotosSeparatorSelectionDisabled(userId: UserId) = Unleash(userId, DRIVE_ANDROID_PHOTOS_SEPARATOR_SELECTION_DISABLED)
        fun driveAndroidBlackFriday2026(userId: UserId) = Unleash(userId, DRIVE_ANDROID_BLACK_FRIDAY_2026)
        fun driveAndroidBlackFriday2026Upgrade(userId: UserId) = Unleash(userId, DRIVE_ANDROID_BLACK_FRIDAY_2026_UPGRADE)
        fun driveAndroidBlackFridayUpgradeOptOut(userId: UserId) = Legacy(userId, DRIVE_ANDROID_BLACK_FRIDAY_UPGRADE_OPT_OUT)
        fun driveAndroidOpenWith(userId: UserId) = Unleash(userId, DRIVE_ANDROID_OPEN_WITH)
        fun driveAndroidMarkdownPreview(userId: UserId) = Unleash(userId, DRIVE_ANDROID_MARKDOWN_PREVIEW)
        fun driveAndroidDocumentsProviderUploadDisabled(userId: UserId) =
            Unleash(userId, DRIVE_ANDROID_DOCUMENTS_PROVIDER_UPLOAD_DISABLED)
        fun driveAndroidAudioRecording(userId: UserId) = Unleash(userId, DRIVE_ANDROID_AUDIO_RECORDING)
        fun driveAndroidUpgradeHintsDisabled(userId: UserId) = Unleash(userId, DRIVE_ANDROID_UPGRADE_HINTS_DISABLED)
        fun driveAndroidPendingUploadFailedNotification(userId: UserId) =
            Unleash(userId, DRIVE_ANDROID_PENDING_UPLOAD_FAILED_NOTIFICATION)
    }
}
