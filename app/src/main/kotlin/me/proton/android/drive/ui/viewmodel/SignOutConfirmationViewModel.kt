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

package me.proton.android.drive.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEmpty
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import me.proton.android.drive.auth.SignOutAuthorization
import me.proton.android.drive.extension.log
import me.proton.android.drive.ui.effect.SignOutConfirmationEffect
import me.proton.core.drive.base.domain.log.LogTag.VIEW_MODEL
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.pending.upload.domain.usecase.GetPendingUploadsCount
import me.proton.core.drive.user.presentation.user.SignOutPendingUploads
import javax.inject.Inject

@HiltViewModel
class SignOutConfirmationViewModel @Inject constructor(
    private val signOutAuthorization: SignOutAuthorization,
    private val getPendingUploadsCount: GetPendingUploadsCount,
    savedStateHandle: SavedStateHandle,
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {

    private val _pendingUploads = MutableStateFlow<SignOutPendingUploads?>(null)
    val pendingUploads: StateFlow<SignOutPendingUploads?> = _pendingUploads.asStateFlow()

    private val _effect = Channel<SignOutConfirmationEffect>(Channel.BUFFERED)
    val effect: Flow<SignOutConfirmationEffect> = _effect.receiveAsFlow()

    private var isConfirming = false

    init {
        viewModelScope.launch {
            _pendingUploads.compareAndSet(null, readPendingUploads())
        }
    }

    fun confirm(shown: SignOutPendingUploads) {
        if (isConfirming) return
        isConfirming = true
        viewModelScope.launch {
            if (shown == NO_PENDING_UPLOADS) confirmNoPendingUploads() else confirmSignOut()
            isConfirming = false
        }
    }

    fun grantSignOut() = signOutAuthorization.grant(userId)

    private suspend fun confirmNoPendingUploads() {
        val pendingUploads = readPendingUploads()
        if (pendingUploads == NO_PENDING_UPLOADS) {
            confirmSignOut()
        } else {
            _pendingUploads.value = pendingUploads
        }
    }

    private suspend fun confirmSignOut() = _effect.send(SignOutConfirmationEffect.SignOutConfirmed)

    private suspend fun readPendingUploads(): SignOutPendingUploads = getPendingUploadsCount(userId)
        .map<Int, SignOutPendingUploads> { count -> SignOutPendingUploads.Count(count) }
        .catch { error ->
            error.log(VIEW_MODEL, "Cannot get pending uploads count")
            emit(SignOutPendingUploads.Unknown)
        }
        .onEmpty { emit(SignOutPendingUploads.Unknown) }
        .first()

    private companion object {
        val NO_PENDING_UPLOADS = SignOutPendingUploads.Count(0)
    }
}
