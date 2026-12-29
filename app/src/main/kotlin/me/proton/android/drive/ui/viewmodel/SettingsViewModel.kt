/*
 * Copyright (c) 2023-2024 Proton AG.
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

package me.proton.android.drive.ui.viewmodel

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.proton.android.drive.BuildConfig
import me.proton.android.drive.extension.appVersionName
import me.proton.android.drive.extension.getDefaultMessage
import me.proton.android.drive.extension.log
import me.proton.android.drive.lock.domain.manager.AppLockManager
import me.proton.android.drive.lock.domain.usecase.GetAutoLockDuration
import me.proton.android.drive.lock.domain.usecase.HasEnableAppLockTimestamp
import me.proton.android.drive.photos.domain.usecase.IsPhotosEnabled
import me.proton.android.drive.settings.DebugSettings
import me.proton.android.drive.usecase.GetDefaultEnabledDynamicHomeTab
import me.proton.android.drive.usecase.SendDebugLog
import me.proton.core.drive.base.domain.log.LogTag.VIEW_MODEL
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.domain.usecase.ClearCacheFolder
import me.proton.core.drive.base.domain.usecase.GetCacheFolderSize
import me.proton.core.drive.base.domain.usecase.SignOutAndResetEnvironment
import me.proton.core.drive.base.domain.util.CacheFolderLock
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlag
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlag.State.NOT_FOUND
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidUserLogDisabled
import me.proton.core.drive.feature.flag.domain.extension.off
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlagFlow
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.pending.upload.domain.usecase.GetPendingUploadsCount
import me.proton.core.drive.settings.presentation.component.DebugSettingsStateAndEvent
import me.proton.core.drive.settings.presentation.event.DebugSettingsViewEvent
import me.proton.core.drive.settings.presentation.event.SettingsViewEvent
import me.proton.core.drive.settings.presentation.state.DebugSettingsViewState
import me.proton.core.drive.settings.presentation.state.LegalLink
import me.proton.core.drive.settings.presentation.state.LocalCacheSize
import me.proton.core.drive.settings.presentation.state.SettingsViewState
import me.proton.drive.android.settings.domain.entity.ThemeStyle
import me.proton.drive.android.settings.domain.usecase.GetThemeStyle
import me.proton.drive.android.settings.domain.usecase.UpdateThemeStyle
import javax.inject.Inject
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidMarkdownPreview
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.remote.image.domain.usecase.GetLoadRemoteImagesAutomaticallyFlow
import me.proton.core.drive.remote.image.domain.usecase.SetLoadRemoteImagesAutomatically
import me.proton.core.drive.base.domain.extension.combine as baseCombine
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@HiltViewModel
@Suppress("StaticFieldLeak", "LongParameterList")
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val debugSettings: DebugSettings,
    getThemeStyle: GetThemeStyle,
    getDefaultEnabledDynamicHomeTab: GetDefaultEnabledDynamicHomeTab,
    private val updateThemeStyle: UpdateThemeStyle,
    savedStateHandle: SavedStateHandle,
    appLockManager: AppLockManager,
    getAutoLockDuration: GetAutoLockDuration,
    private val hasEnableAppLockTimestamp: HasEnableAppLockTimestamp,
    private val clearCacheFolder: ClearCacheFolder,
    private val getCacheFolderSize: GetCacheFolderSize,
    private val cacheFolderLock: CacheFolderLock,
    private val signOutAndResetEnvironment: SignOutAndResetEnvironment,
    private val broadcastMessages: BroadcastMessages,
    private val configurationProvider: ConfigurationProvider,
    private val sendDebugLog: SendDebugLog,
    getFeatureFlagFlow: GetFeatureFlagFlow,
    isPhotosEnabled: IsPhotosEnabled,
    getLoadRemoteImagesAutomaticallyFlow: GetLoadRemoteImagesAutomaticallyFlow,
    private val setLoadRemoteImagesAutomatically: SetLoadRemoteImagesAutomatically,
    getPendingUploadsCount: GetPendingUploadsCount
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {

    private val _errorMessage = MutableSharedFlow<String>()
    val errorMessage: SharedFlow<String> = _errorMessage
    private val userLogKillSwitch = getFeatureFlagFlow(
        featureFlagId = driveAndroidUserLogDisabled(userId),
        emitNotFoundInitially = false,
    ).stateIn(viewModelScope, SharingStarted.Eagerly, FeatureFlag(driveAndroidUserLogDisabled(userId), NOT_FOUND))

    private val cacheFolderSize = MutableStateFlow<LocalCacheSize>(LocalCacheSize.Calculating)
    private var cacheFolderSizeJob: Job? = null

    /** The Markdown preview's remote image setting, `null` (hidden) while the preview is off. */
    private val loadRemoteImagesAutomatically: Flow<Boolean?> = getFeatureFlagFlow(
        driveAndroidMarkdownPreview(userId),
    ).map { featureFlag -> featureFlag.on }
        .distinctUntilChanged()
        .flatMapLatest { isMarkdownPreviewEnabled ->
            if (isMarkdownPreviewEnabled) getLoadRemoteImagesAutomaticallyFlow(userId) else flowOf(null)
        }

    private val pendingUploadsCount: Flow<Int> = getPendingUploadsCount(userId)
        .catch { error ->
            error.log(VIEW_MODEL, "Cannot get pending uploads count")
            emit(0)
        }

    private val debugSettingsViewEvent = object : DebugSettingsViewEvent {
        override val onUpdateAppVersionHeader = { header: String -> debugSettings.appVersionHeader = header }
        override val onToggleUseExceptionMessage = { useExceptionMessage: Boolean ->
            debugSettings.useExceptionMessage = useExceptionMessage
        }
        override val onToggleLogToFileEnabled = { logToFileEnabled: Boolean ->
            debugSettings.logToFileInDebugEnabled = logToFileEnabled
        }
        override val onToggleAllowBackupDeletedFile = { logToFileEnabled: Boolean ->
            debugSettings.allowBackupDeletedFilesEnabled = logToFileEnabled
        }
        override val sendDebugLog = { context: Context ->
            viewModelScope.launch {
                sendDebugLog(context)
                    .onFailure { error ->
                        error.log(VIEW_MODEL)
                        broadcastMessages(
                            userId = userId,
                            message = error.getDefaultMessage(
                                context = context,
                                useExceptionMessage = true,
                            ),
                            type = BroadcastMessage.Type.ERROR,
                        )
                    }
            }
            Unit
        }
        override val onReset = { debugSettings.reset(viewModelScope) }
        override val onApplyEnvironmentChange = { host: String, baseUrl: String ->
            viewModelScope.launch {
                coRunCatchingException {
                    signOutAndResetEnvironment(userId)
                    debugSettings.host = host
                    debugSettings.baseUrl = baseUrl
                    restartApp()
                }.onFailure { error ->
                    error.log(VIEW_MODEL)
                    broadcastMessages(
                        userId = userId,
                        message = error.getDefaultMessage(
                            context = context,
                            useExceptionMessage = true,
                        ),
                        type = BroadcastMessage.Type.ERROR,
                    )
                }
            }
            Unit
        }
        override val onUpdateFeatureFlagFreshDuration = { featureFlagFreshDuration: String ->
            debugSettings.featureFlagFreshDuration = (featureFlagFreshDuration.toLong()).minutes
        }
        override val onToggleSendPhotoTagsInCommit = { sendPhotoTagsInCommit: Boolean ->
            debugSettings.sendPhotoTagsInCommit = sendPhotoTagsInCommit
        }
        override val onUpdateThumbnailBatchTimeout = { thumbnailBatchTimeout: String ->
            val millis = thumbnailBatchTimeout.toLongOrNull()
            if (millis != null && millis > 0) {
                debugSettings.thumbnailBatchTimeout = millis.milliseconds
            }
        }
        override val onToggleUpgradeHintSimulateSuggested = { simulate: Boolean ->
            debugSettings.upgradeHintSimulateSuggested = simulate
        }
        override val onToggleUpgradeHintSimulateRequired = { simulate: Boolean ->
            debugSettings.upgradeHintSimulateRequired = simulate
        }
        override val onToggleUpgradeHintSimulateFeature = { simulate: Boolean ->
            debugSettings.upgradeHintSimulateFeature = simulate
        }
    }

    private val debugSettingsFlow = baseCombine(debugSettings.baseUrlFlow,
        debugSettings.hostFlow,
        debugSettings.appVersionHeaderFlow,
        debugSettings.useExceptionMessageFlow,
        debugSettings.logToFileEnabledFlow,
        debugSettings.allowBackupDeletedFilesEnabledFlow,
        debugSettings.featureFlagFreshDurationFlow,
        debugSettings.sendPhotoTagsInCommitFlow,
        debugSettings.thumbnailBatchTimeoutFlow,
        debugSettings.upgradeHintSimulateSuggestedFlow,
        debugSettings.upgradeHintSimulateRequiredFlow,
        debugSettings.upgradeHintSimulateFeatureFlow
    ) {
            baseUrl,
            host,
            appVersionHeader,
            useExceptionMessage,
            logToFileEnabled,
            allowBackupDeletedFilesEnabled,
            featureFlagFreshDuration,
            sendPhotoTagsInCommit,
            thumbnailBatchTimeout,
            upgradeHintSimulateSuggested,
            upgradeHintSimulateRequired,
            upgradeHintSimulateFeature
        ->
        getDebugSettings(
            host = host,
            baseUrl = baseUrl,
            appVersionHeader = appVersionHeader,
            useExceptionMessage = useExceptionMessage,
            logToFileEnabled = logToFileEnabled,
            allowBackupDeletedFilesEnabled = allowBackupDeletedFilesEnabled,
            featureFlagFreshDuration = featureFlagFreshDuration.toString(),
            sendPhotoTagsInCommit = sendPhotoTagsInCommit,
            thumbnailBatchTimeout = thumbnailBatchTimeout.toString(),
            upgradeHintSimulateSuggested = upgradeHintSimulateSuggested,
            upgradeHintSimulateRequired = upgradeHintSimulateRequired,
            upgradeHintSimulateFeature = upgradeHintSimulateFeature
        )
    }

    val viewState: Flow<SettingsViewState> = baseCombine(
        debugSettingsFlow,
        getThemeStyle(userId),
        appLockManager.enabled,
        getAutoLockDuration(),
        isPhotosEnabled(userId),
        getDefaultEnabledDynamicHomeTab(userId),
        userLogKillSwitch,
        cacheFolderSize.onStart { updateCacheFolderSize() },
        loadRemoteImagesAutomatically,
        pendingUploadsCount
    ) {
            debugSettings,
            themeStyle,
            enabled,
            autoLockDuration,
            isBackupEnabled,
            dynamicHomeTab,
            userLogKillSwitch,
            cacheFolderSize,
            loadRemoteImagesAutomatically,
            pendingUploadsCount
        ->
        SettingsViewState(
            navigationIcon = CorePresentation.drawable.ic_arrow_back,
            navigationContentDescription = context.getString(I18N.string.common_back_action),
            appNameResId = I18N.string.app_name,
            appVersion = context.appVersionName,
            legalLinks = listOf(
                LegalLink.External(
                    text = I18N.string.settings_about_links_privacy_policy_title,
                    url = I18N.string.settings_about_links_privacy_policy_url,
                ),
                LegalLink.External(
                    text = I18N.string.settings_about_links_terms_of_service_title,
                    url = I18N.string.settings_about_links_terms_of_service_url,
                ),
            ),
            availableStyles = enumValues<ThemeStyle>().map { style -> style.resId },
            currentStyle = themeStyle.resId,
            debugSettingsStateAndEvent = debugSettings,
            appAccessSubtitleResId = getAppAccessSubtitleResId(enabled),
            isAutoLockDurationsVisible = enabled,
            autoLockDuration = autoLockDuration,
            isPhotosSettingsVisible = true,
            photosBackupSubtitleResId = getPhotosBackupSubtitleResId(isBackupEnabled),
            defaultHomeTabResId = dynamicHomeTab.titleResId,
            isLogSettingVisible = userLogKillSwitch.off,
            pendingUploadsCount = pendingUploadsCount,
            localCacheSize = cacheFolderSize,
            loadRemoteImagesAutomatically = loadRemoteImagesAutomatically,
        )
    }.shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    fun viewEvent(
        navigateBack: () -> Unit,
        navigateToAccountSettings: () -> Unit,
        navigateToAppAccess: () -> Unit,
        navigateToAutoLockDurations: () -> Unit,
        navigateToPhotosBackup: () -> Unit,
        navigateToDefaultHomeTab: () -> Unit,
        navigateToLog: () -> Unit,
        navigateToPendingUploads: () -> Unit
    ) = SettingsViewEvent(
        navigateBack = navigateBack,
        onLinkClicked = { link ->
            when (link) {
                is LegalLink.External -> onExternalLinkClicked(link)
            }
        },
        onThemeStyleChanged = { newStyle ->
            viewModelScope.launch {
                updateThemeStyle(
                    userId = userId,
                    themeStyle = enumValues<ThemeStyle>().first { style -> style.resId == newStyle }
                ).onFailure { error ->
                    error.log(VIEW_MODEL, "Failed to update theme style")
                }
            }
        },
        onAccountSettings = {
            navigateToAccountSettings()
        },
        onAppAccess = {
            navigateToAppAccess()
        },
        onAutoLockDurations = {
            navigateToAutoLockDurations()
        },
        onPendingUploads = {
            navigateToPendingUploads()
        },
        onClearLocalCache = {
            cacheFolderSizeJob?.cancel()
            cacheFolderSize.value = LocalCacheSize.Calculating
            viewModelScope.launch {
                // Once tapped, the clear and its message happen even if Settings is closed meanwhile:
                // withContext(NonCancellable) keeps the dispatcher, so it is not cancelled on exit either.
                withContext(NonCancellable) { cacheFolderLock.withLock { clearCacheFolder() } }
                    .onSuccess {
                        broadcastMessages(
                            userId = userId,
                            message = context.getString(I18N.string.in_app_notification_clear_local_cache_success),
                            type = BroadcastMessage.Type.INFO,
                        )
                    }
                    .onFailure { error ->
                        error.log(VIEW_MODEL)
                        broadcastMessages(
                            userId = userId,
                            message = error.getDefaultMessage(context, configurationProvider.useExceptionMessage),
                            type = BroadcastMessage.Type.ERROR,
                        )
                    }
                updateCacheFolderSize()
            }
        },
        onPhotosBackup = {
            navigateToPhotosBackup()
        },
        onDefaultHomeTab = {
            navigateToDefaultHomeTab()
        },
        onShowLog = {
            navigateToLog()
        },
        onLoadRemoteImagesAutomatically = ::onLoadRemoteImagesAutomatically,
    )

    private fun updateCacheFolderSize() {
        cacheFolderSizeJob?.cancel()
        cacheFolderSize.value = LocalCacheSize.Calculating
        cacheFolderSizeJob = viewModelScope.launch {
            cacheFolderSize.value = cacheFolderLock.withLock { getCacheFolderSize() }.fold(
                onSuccess = { size -> LocalCacheSize.Known(size) },
                onFailure = { error ->
                    error.log(VIEW_MODEL, "Failed to get cache folder size")
                    LocalCacheSize.Unknown
                }
            )
        }
    }

    private fun onLoadRemoteImagesAutomatically(value: Boolean) {
        viewModelScope.launch {
            setLoadRemoteImagesAutomatically(userId, value).onFailure { error ->
                error.log(VIEW_MODEL, "Failed to update the remote image setting")
                broadcastMessages(
                    userId = userId,
                    message = error.getDefaultMessage(context, configurationProvider.useExceptionMessage),
                    type = BroadcastMessage.Type.ERROR,
                )
            }
        }
    }

    private suspend fun getAppAccessSubtitleResId(isAppLockEnabled: Boolean): Int = when {
        isAppLockEnabled -> I18N.string.app_lock_option_system
        hasEnableAppLockTimestamp().not() -> I18N.string.app_lock_option_never_set
        else -> I18N.string.app_lock_option_none
    }

    private fun getPhotosBackupSubtitleResId(isBackupEnabled: Boolean): Int =
        if (isBackupEnabled) {
            I18N.string.common_on
        } else {
            I18N.string.common_off
        }

    private fun onExternalLinkClicked(link: LegalLink.External) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(context.getString(link.url)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (ignored: ActivityNotFoundException) {
            viewModelScope.launch {
                _errorMessage.emit(context.getString(I18N.string.common_error_no_browser_available))
            }
        }
    }

    private fun getDebugSettings(
        host: String,
        baseUrl: String,
        appVersionHeader: String,
        useExceptionMessage: Boolean,
        logToFileEnabled: Boolean,
        allowBackupDeletedFilesEnabled: Boolean,
        featureFlagFreshDuration: String,
        sendPhotoTagsInCommit: Boolean,
        thumbnailBatchTimeout: String,
        upgradeHintSimulateSuggested: Boolean,
        upgradeHintSimulateRequired: Boolean,
        upgradeHintSimulateFeature: Boolean
    ): DebugSettingsStateAndEvent? =
        BuildConfig.DEBUG_TOOLS
            .takeIf { isDebug -> isDebug }
            ?.let {
                DebugSettingsStateAndEvent(
                    viewState = DebugSettingsViewState(
                        host = host,
                        baseUrl = baseUrl,
                        appVersionHeader = appVersionHeader,
                        useExceptionMessage = useExceptionMessage,
                        logToFileEnabled = logToFileEnabled,
                        allowBackupDeletedFiles = allowBackupDeletedFilesEnabled,
                        featureFlagFreshDuration = featureFlagFreshDuration,
                        sendPhotoTagsInCommit = sendPhotoTagsInCommit,
                        thumbnailBatchTimeout = thumbnailBatchTimeout,
                        upgradeHintSimulateSuggested = upgradeHintSimulateSuggested,
                        upgradeHintSimulateRequired = upgradeHintSimulateRequired,
                        upgradeHintSimulateFeature = upgradeHintSimulateFeature
                    ),
                    viewEvent = debugSettingsViewEvent
                )
            }

    private val ThemeStyle.resId: Int get() = when (this) {
        ThemeStyle.SYSTEM -> I18N.string.settings_theme_system_default
        ThemeStyle.DARK -> I18N.string.settings_theme_dark
        ThemeStyle.LIGHT -> I18N.string.settings_theme_light
    }

    private fun restartApp() {
        val launchIntent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        context.startActivity(Intent.makeRestartActivityTask(launchIntent.component))
        exitProcess(0)
    }
}
