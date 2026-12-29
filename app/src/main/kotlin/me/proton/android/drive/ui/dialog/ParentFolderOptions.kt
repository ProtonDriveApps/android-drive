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

package me.proton.android.drive.ui.dialog

import android.Manifest
import android.content.Intent
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import me.proton.android.drive.document.scanner.domain.entity.ScannerOptions
import me.proton.android.drive.document.scanner.presentation.component.rememberDocumentScannerLauncher
import me.proton.android.drive.ui.viewmodel.ParentFolderOptionsViewModel
import me.proton.core.compose.activity.rememberCameraLauncher
import me.proton.core.drive.base.presentation.component.RunAction
import me.proton.core.drive.base.presentation.component.rememberFilePickerLauncher
import me.proton.core.drive.base.presentation.component.rememberFolderPickerLauncher
import me.proton.core.drive.base.presentation.extension.launchWithNotFound
import me.proton.core.drive.base.presentation.extension.rememberPermissionCameraLauncher
import me.proton.core.drive.files.presentation.component.folder.ParentFolderOptions
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.notification.presentation.component.NotificationPermission

/**
 * This method is split into two because we want to decouple the retrieval of the view model from the content.
 * As the composable could be dismissed (removed from backstack) at the same time of a recomposition.
 * This results in an:
 * IllegalStateException: You cannot access the NavBackStackEntry's ViewModels after theNavBackStackEntry is destroyed.
 * To alleviate this problem, we moved the recomposition into a sub composable which doesn't trigger the re-fetching
 * of the ViewModel
 */

@Composable
fun ParentFolderOptions(
    runAction: RunAction,
    navigateToCreateFolder: (folderId: FolderId) -> Unit,
    navigateToStorageFull: () -> Unit,
    navigateToPreview: (FileId) -> Unit,
    navigateToNotificationPermissionRationale: () -> Unit,
    navigateToScanDocumentName: (FolderId, Long, String) -> Unit,
    navigateToRecordAudio: (FolderId) -> Unit,
    modifier: Modifier = Modifier,
    dismiss: () -> Unit,
) = ParentFolderOptions(
    viewModel = hiltViewModel(),
    runAction = runAction,
    navigateToCreateFolder = navigateToCreateFolder,
    navigateToStorageFull = navigateToStorageFull,
    navigateToPreview = navigateToPreview,
    navigateToNotificationPermissionRationale = navigateToNotificationPermissionRationale,
    navigateToScanDocumentName = navigateToScanDocumentName,
    navigateToRecordAudio = navigateToRecordAudio,
    modifier = modifier
        .testTag(ParentFolderOptionsDialogTestTag.contextMenu),
    dismiss = dismiss,
)

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun ParentFolderOptions(
    viewModel: ParentFolderOptionsViewModel,
    runAction: RunAction,
    navigateToCreateFolder: (folderId: FolderId) -> Unit,
    navigateToStorageFull: () -> Unit,
    navigateToPreview: (FileId) -> Unit,
    navigateToNotificationPermissionRationale: () -> Unit,
    navigateToScanDocumentName: (FolderId, Long, String) -> Unit,
    navigateToRecordAudio: (FolderId) -> Unit,
    modifier: Modifier = Modifier,
    dismiss: () -> Unit,
) {
    val driveLink by viewModel.driveLink.collectAsStateWithLifecycle(initialValue = null)
    val folder = driveLink ?: return

    val scanDocumentLauncher = rememberDocumentScannerLauncher(
        scannerOptions = ScannerOptions.default,
        onResult = { result ->
            viewModel.onScanDocumentResult(
                result = result,
                navigateToScanDocumentName = navigateToScanDocumentName,
                dismiss = dismiss,
            )
        },
        onError = { error ->
            viewModel.onScanDocumentError(error)
        },
    )

    val filePickerLauncher = rememberFilePickerLauncher(
        onFilesPicked = { filesUri ->
            viewModel.onAddFileResult(
                uriStrings = filesUri.map { fileUri -> fileUri.toString() },
                navigateToStorageFull = navigateToStorageFull,
                dismiss = dismiss
            )
        },
        modifyIntent = { intent -> intent.addCategory(Intent.CATEGORY_OPENABLE) }
    )
    val folderPickerLauncher = rememberFolderPickerLauncher(
        onFolderPicked = { folderUri ->
            folderUri?.let {
                viewModel.onAddFolderResult(
                    uriString = folderUri.toString(),
                    dismiss = dismiss,
                )
            }
        },
    )
    val cameraLauncher = rememberCameraLauncher(
        onCaptured = { isTaken ->
            viewModel.onCameraResult(
                isTaken = isTaken,
                navigateToStorageFull = navigateToStorageFull,
                dismiss = dismiss,
            )
        }
    )
    val permissionCameraLauncher = rememberPermissionCameraLauncher(cameraLauncher) { result ->
        viewModel.onCameraPermissionResult(isGranted = result)
    }
    val microphonePermission = rememberPermissionState(Manifest.permission.RECORD_AUDIO) { isGranted ->
        viewModel.onMicrophonePermissionResult(isGranted, navigateToRecordAudio)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val entries by remember(viewModel, lifecycle) {
        viewModel.entries(
            runAction = runAction,
            navigateToCreateFolder = navigateToCreateFolder,
            navigateToPreview = navigateToPreview,
            showFilePicker = { onNotFound -> filePickerLauncher.launchWithNotFound(onNotFound) },
            takeAPhoto = { uri, onNotFound -> permissionCameraLauncher.capture(uri, onNotFound) },
            showFolderPicker = { onNotFound -> folderPickerLauncher.launchWithNotFound(onNotFound) },
            scanDocument = { onNotFound -> scanDocumentLauncher.launchWithNotFound(onNotFound) },
            recordAudio = {
                viewModel.onRecordAudio(
                    isMicrophonePermissionGranted = microphonePermission.status.isGranted,
                    requestMicrophonePermission = { microphonePermission.launchPermissionRequest() },
                    navigateToRecordAudio = navigateToRecordAudio
                )
            },
            dismiss = dismiss,
        ).flowWithLifecycle(
            lifecycle = lifecycle,
            minActiveState = Lifecycle.State.STARTED
        )
    }.collectAsState(initial = null)
    val parentFolderEntries = entries ?: return
    ParentFolderOptions(
        folder = folder,
        entries = parentFolderEntries,
        modifier = modifier.navigationBarsPadding(),
    )
    NotificationPermission(
        shouldShowRationale = false,
        navigateToNotificationPermissionRationale = navigateToNotificationPermissionRationale,
    )
}

object ParentFolderOptionsDialogTestTag {
    const val contextMenu = "parent folder options context menu"
}
