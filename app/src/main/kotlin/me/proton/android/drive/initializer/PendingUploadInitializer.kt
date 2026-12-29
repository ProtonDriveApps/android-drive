/*
 * Copyright (c) 2026 Proton AG.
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

package me.proton.android.drive.initializer

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.startup.Initializer
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch
import me.proton.core.accountmanager.domain.AccountManager
import me.proton.core.accountmanager.presentation.observe
import me.proton.core.accountmanager.presentation.onAccountReady
import me.proton.core.accountmanager.presentation.onAccountRemoved
import me.proton.core.drive.base.domain.coroutines.UserSupervisorIOScopes
import me.proton.core.drive.base.domain.log.LogTag.PENDING_UPLOAD
import me.proton.core.drive.base.domain.log.LogTag.UPLOAD
import me.proton.core.drive.linkupload.domain.usecase.RemoveUploadFileLinksWithoutUri
import me.proton.core.drive.pending.upload.domain.usecase.ReconcilePendingUploads
import me.proton.core.presentation.app.AppLifecycleProvider
import me.proton.core.util.kotlin.CoreLogger

class PendingUploadInitializer : Initializer<Unit> {

    private val scopes = UserSupervisorIOScopes(PENDING_UPLOAD)

    override fun create(context: Context) {
        with(
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                PendingUploadInitializerEntryPoint::class.java
            )
        ) {
            accountManager.observe(appLifecycleProvider.lifecycle, Lifecycle.State.CREATED)
                .onAccountReady { account ->
                    scopes[account.userId].launch {
                        removeUploadFileLinksWithoutUri(account.userId)
                            .onSuccess { count ->
                                if (count > 0) {
                                    CoreLogger.i(UPLOAD, "Removed $count upload rows without a uri")
                                }
                            }
                            .onFailure { error ->
                                CoreLogger.e(
                                    UPLOAD,
                                    "Removing upload rows without a uri failed, error: ${error.javaClass.simpleName}"
                                )
                            }
                        reconcilePendingUploads(account.userId).onFailure { error ->
                            CoreLogger.e(
                                PENDING_UPLOAD,
                                "Pending upload clean-up failed, error: ${error.javaClass.simpleName}"
                            )
                        }
                    }
                }
                .onAccountRemoved { account ->
                    scopes.remove(account.userId)
                }
        }
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = listOf(
        AccountStateHandlerInitializer::class.java,
        LoggerInitializer::class.java
    )

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface PendingUploadInitializerEntryPoint {
        val accountManager: AccountManager
        val appLifecycleProvider: AppLifecycleProvider
        val reconcilePendingUploads: ReconcilePendingUploads
        val removeUploadFileLinksWithoutUri: RemoveUploadFileLinksWithoutUri
    }
}
