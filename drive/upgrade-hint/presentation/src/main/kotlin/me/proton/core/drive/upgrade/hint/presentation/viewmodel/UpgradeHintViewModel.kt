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

package me.proton.core.drive.upgrade.hint.presentation.viewmodel

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.upgrade.hint.domain.entity.UpgradeHint
import me.proton.core.drive.upgrade.hint.domain.extension.snoozeBanner
import me.proton.core.drive.upgrade.hint.domain.usecase.GetUpgradeHint
import me.proton.core.drive.upgrade.hint.domain.usecase.IsPlayServicesAvailable
import me.proton.core.drive.upgrade.hint.domain.usecase.ReportUpgradeHintBannerDismissed
import me.proton.core.drive.upgrade.hint.domain.usecase.ReportUpgradeHintBannerShown
import me.proton.core.drive.upgrade.hint.domain.usecase.SnoozeUpgradeHint
import me.proton.core.drive.upgrade.hint.presentation.viewevent.UpgradeHintViewEvent
import me.proton.core.drive.upgrade.hint.presentation.viewstate.UpgradeHintViewState
import javax.inject.Inject
import me.proton.core.drive.i18n.R as I18N

@HiltViewModel
class UpgradeHintViewModel internal constructor(
    getUpgradeHint: GetUpgradeHint,
    savedStateHandle: SavedStateHandle,
    private val snoozeUpgradeHint: SnoozeUpgradeHint,
    private val isPlayServicesAvailable: IsPlayServicesAvailable,
    private val configurationProvider: ConfigurationProvider,
    private val reportUpgradeHintBannerShown: ReportUpgradeHintBannerShown,
    private val reportUpgradeHintBannerDismissed: ReportUpgradeHintBannerDismissed,
    private val uptimeMillis: () -> Long
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {

    /**
     * `null` until the first hint is known. Computed only while the banner collects it, so a banner
     * that comes back on screen checks again whether the snooze has ended.
     */
    private val upgradeHint: StateFlow<UpgradeHint?> = getUpgradeHint(userId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    /**
     * Emits once the hint is known: `null` when there is no banner to show. Collected only while the
     * banner is on screen, so it reports each banner type it shows, once per app session.
     */
    val viewState: Flow<UpgradeHintViewState?> = upgradeHint
        .filterNotNull()
        .onEach { upgradeHint -> viewModelScope.launch { reportUpgradeHintBannerShown(upgradeHint) } }
        .map { upgradeHint -> upgradeHint.toViewState() }

    /** When "Not now" was last tapped, in [uptimeMillis]. */
    private var lastCloseAt: Long? = null

    @Inject
    constructor(
        getUpgradeHint: GetUpgradeHint,
        savedStateHandle: SavedStateHandle,
        snoozeUpgradeHint: SnoozeUpgradeHint,
        isPlayServicesAvailable: IsPlayServicesAvailable,
        configurationProvider: ConfigurationProvider,
        reportUpgradeHintBannerShown: ReportUpgradeHintBannerShown,
        reportUpgradeHintBannerDismissed: ReportUpgradeHintBannerDismissed
    ) : this(
        getUpgradeHint = getUpgradeHint,
        savedStateHandle = savedStateHandle,
        snoozeUpgradeHint = snoozeUpgradeHint,
        isPlayServicesAvailable = isPlayServicesAvailable,
        configurationProvider = configurationProvider,
        reportUpgradeHintBannerShown = reportUpgradeHintBannerShown,
        reportUpgradeHintBannerDismissed = reportUpgradeHintBannerDismissed,
        uptimeMillis = SystemClock::uptimeMillis
    )

    /**
     * Without Play services, "Update" opens the download page through [openUrl]. Updating does not
     * hide the banner: it goes away once the updated app no longer gets a hint. "Not now" snoozes the
     * banner on screen, and the banners below it, and counts the dismissal: a snooze that could not be
     * stored leaves the banner on screen and is not counted.
     */
    fun viewEvent(openPlayStore: () -> Unit, openUrl: (String) -> Unit): UpgradeHintViewEvent =
        object : UpgradeHintViewEvent {
            override val onUpdate: () -> Unit = {
                if (isPlayServicesAvailable()) openPlayStore() else openUrl(DOWNLOAD_PAGE_URL)
            }
            override val onClose: () -> Unit = ::onClose
        }

    /**
     * The snooze is stored asynchronously, so the banner stays on screen for a moment after "Not now":
     * a tap within the double-tap window of the previous one is the same gesture, so it does not
     * snooze again or count a second dismissal.
     */
    private fun onClose() {
        val now = uptimeMillis()
        val previous = lastCloseAt
        lastCloseAt = now
        val window = configurationProvider.upgradeHintDoubleTapWindow.inWholeMilliseconds
        if (previous != null && now - previous < window) return
        val upgradeHint = upgradeHint.value ?: return
        val banner = upgradeHint.snoozeBanner ?: return
        viewModelScope.launch {
            if (snoozeUpgradeHint(userId, banner).isSuccess) reportUpgradeHintBannerDismissed(upgradeHint)
        }
    }

    private fun UpgradeHint.toViewState(): UpgradeHintViewState? = when (this) {
        UpgradeHint.None -> null
        is UpgradeHint.Suggested -> UpgradeHintViewState(
            level = UpgradeHintViewState.Level.SUGGESTED,
            titleResId = I18N.string.upgrade_hint_suggested_title,
            canClose = true
        )
        is UpgradeHint.Feature -> UpgradeHintViewState(
            level = UpgradeHintViewState.Level.FEATURE,
            titleResId = I18N.string.upgrade_hint_feature_title,
            canClose = true
        )
        is UpgradeHint.Required -> UpgradeHintViewState(
            level = UpgradeHintViewState.Level.REQUIRED,
            titleResId = I18N.string.upgrade_hint_required_title,
            canClose = false
        )
    }

    private companion object {
        const val DOWNLOAD_PAGE_URL = "https://proton.me/drive/download"
    }
}
