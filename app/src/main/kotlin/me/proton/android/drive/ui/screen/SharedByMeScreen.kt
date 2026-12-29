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

package me.proton.android.drive.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import me.proton.android.drive.ui.effect.HandleHomeEffect
import me.proton.android.drive.ui.viewmodel.SharedByMeViewModel
import me.proton.android.drive.ui.viewstate.HomeScaffoldState
import me.proton.core.drive.drivelink.shared.presentation.component.Shared
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.LinkId

@Composable
fun SharedByMeScreen(
    homeScaffoldState: HomeScaffoldState,
    navigateToFiles: (FolderId, String?) -> Unit,
    navigateToPreview: (FileId) -> Unit,
    navigateToAlbum: (AlbumId) -> Unit,
    navigateToFileOrFolderOptions: (linkId: LinkId) -> Unit,
    modifier: Modifier = Modifier
) {
    val viewModel = hiltViewModel<SharedByMeViewModel>()
    val viewState by viewModel.viewState.collectAsStateWithLifecycle(initialValue = viewModel.initialViewState)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val viewEvent = remember(lifecycle) {
        viewModel.viewEvent(
            navigateToFiles = navigateToFiles,
            navigateToPreview = navigateToPreview,
            navigateToAlbum = navigateToAlbum,
            navigateToFileOrFolderOptions = navigateToFileOrFolderOptions,
            navigateToUserInvitation = {},
            lifecycle = lifecycle,
        )
    }
    viewModel.HandleHomeEffect(homeScaffoldState)
    val sharedItems = remember(viewModel.driveLinks, lifecycle) { viewModel.driveLinks.flowWithLifecycle(lifecycle) }
    val listEffect = remember(viewModel.listEffect, lifecycle) { viewModel.listEffect.flowWithLifecycle(lifecycle) }
    Shared(
        viewState = viewState,
        viewEvent = viewEvent,
        sharedItems = sharedItems,
        listEffect = listEffect,
        driveLinksFlow = viewModel.driveLinksMap,
        modifier = modifier
            .testTag(SharedByMeTestTag.content),
    )
}

object SharedByMeTestTag {
    const val content = "files content"
}
