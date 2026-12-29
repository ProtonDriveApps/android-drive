/*
 * Copyright (c) 2023 Proton AG.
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

package me.proton.android.drive.extension

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.ContextCompat
import androidx.core.os.UserManagerCompat
import me.proton.android.drive.BuildConfig
import me.proton.android.drive.R
import me.proton.core.drive.i18n.R as I18N

val Context.deepLinkBaseUrl: String get() = getString(
    I18N.string.deeplink_url,
    getString(I18N.string.deeplink_scheme),
    getString(I18N.string.deeplink_host),
)

val Context.appVersionName: String get() = when (BuildConfig.FLAVOR) {
    BuildConfig.FLAVOR_DEVELOPMENT -> "${BuildConfig.VERSION_NAME} (${getString(R.string.git_hash)})"
    else -> BuildConfig.VERSION_NAME
}

fun Context.hasConnectivity(): Boolean {
    val connectivityManager =
        getSystemService(ConnectivityManager::class.java) as ConnectivityManager
    val activeNetwork = connectivityManager.activeNetwork ?: return false
    val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false

    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

fun Context.runWhenUserUnlocked(block: () -> Unit) {
    if (UserManagerCompat.isUserUnlocked(this)) {
        block()
        return
    }
    val receiver = object : BroadcastReceiver() {
        private var hasRun = false

        override fun onReceive(context: Context, intent: Intent) = runOnce()

        fun runOnce() {
            if (hasRun) return
            hasRun = true
            this@runWhenUserUnlocked.unregisterReceiver(this)
            block()
        }
    }
    ContextCompat.registerReceiver(
        this,
        receiver,
        IntentFilter(Intent.ACTION_USER_UNLOCKED),
        ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    if (UserManagerCompat.isUserUnlocked(this)) {
        receiver.runOnce()
    }
}
