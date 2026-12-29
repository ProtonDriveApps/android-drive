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

package me.proton.android.drive.ui.screen

import android.os.Bundle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import me.proton.android.drive.ui.navigation.HomeNavGraph
import me.proton.android.drive.ui.navigation.PagerType
import me.proton.android.drive.ui.navigation.rememberNavigateToHomeTab
import me.proton.android.drive.ui.navigation.rememberPopHomeTabToRoot
import me.proton.android.drive.ui.provider.setLocalSnackbarPadding
import me.proton.android.drive.ui.viewevent.HomeViewEvent
import me.proton.android.drive.ui.viewmodel.HomeViewModel
import me.proton.android.drive.ui.viewstate.HomeViewState
import me.proton.android.drive.ui.viewstate.rememberHomeScaffoldState
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.drive.base.presentation.component.BottomNavigation
import me.proton.core.drive.base.presentation.component.BottomNavigationHeight
import me.proton.core.drive.base.presentation.component.DeferredCircularProgressIndicator
import me.proton.core.drive.base.presentation.component.ModalBottomSheet
import me.proton.core.drive.base.presentation.component.ModalBottomSheetViewState
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHost
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHostState
import me.proton.core.drive.base.presentation.component.ProtonSnackbarType
import me.proton.core.drive.base.presentation.component.ProvideContentDrawnGate
import me.proton.core.drive.base.presentation.component.RunOnFirstLifecycleStateLaunchedEffect
import me.proton.core.drive.base.presentation.extension.LocalContentFadeIn
import me.proton.core.drive.device.domain.entity.DeviceId
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.domain.entity.PhotoTag
import me.proton.core.drive.link.selection.domain.entity.SelectionId
import me.proton.core.drive.navigationdrawer.presentation.NavigationDrawer
import me.proton.core.drive.sorting.domain.entity.Sorting
import me.proton.core.drive.upgrade.hint.presentation.component.UpgradeHintBanner
import me.proton.drive.android.settings.domain.entity.WhatsNewKey

@Composable
@ExperimentalAnimationApi
@ExperimentalCoroutinesApi
fun HomeScreen(
    homeNavController: NavHostController,
    deepLinkBaseUrl: String,
    startDestination: String,
    arguments: Bundle,
    navigateToBugReport: () -> Unit,
    onDrawerStateChanged: (Boolean) -> Unit,
    navigateToSigningOut: () -> Unit,
    navigateToTrash: () -> Unit,
    navigateToOffline: () -> Unit,
    navigateToPreview: (fileId: FileId, pagerType: PagerType) -> Unit,
    navigateToPreviewWithTag: (fileId: FileId, pagerType: PagerType, photoTag: PhotoTag) -> Unit,
    navigateToSorting: (sorting: Sorting) -> Unit,
    navigateToSettings: () -> Unit,
    navigateToFileOrFolderOptions: (LinkId, SelectionId?) -> Unit,
    navigateToMultipleFileOrFolderOptions: (selectionId: SelectionId) -> Unit,
    navigateToParentFolderOptions: (folderId: FolderId) -> Unit,
    navigateToSubscription: () -> Unit,
    navigateToPhotosIssues: (FolderId) -> Unit,
    navigateToPhotosUpsell: () -> Unit,
    navigateToBackupSettings: () -> Unit,
    navigateToEnableBackupDialog: () -> Unit,
    navigateToPhotosPermissionRationale: () -> Unit,
    navigateToComputerOptions: (deviceId: DeviceId) -> Unit,
    navigateToGetMoreFreeStorage: () -> Unit,
    navigateToOnboarding: () -> Unit,
    navigateToWhatsNew: (WhatsNewKey) -> Unit,
    navigateToNotificationPermissionRationale: () -> Unit,
    navigateToUserInvitation: (Boolean) -> Unit,
    navigateToCreateNewAlbum: () -> Unit,
    navigateToAlbum: (AlbumId) -> Unit,
    navigateToBlackFriday2026Promo: () -> Unit,
    navigateToUpsellPromo: () -> Unit,
    navigateToAppPromo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    setLocalSnackbarPadding(BottomNavigationHeight)
    val homeViewModel = hiltViewModel<HomeViewModel>()
    DisposableEffect(homeNavController) {
        homeViewModel.setCurrentDestination(homeNavController.currentDestination?.route ?: startDestination)
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            homeViewModel.setCurrentDestination(destination.route ?: startDestination)
        }
        homeNavController.addOnDestinationChangedListener(listener)
        onDispose {
            homeNavController.removeOnDestinationChangedListener(listener)
        }
    }
    val viewState by homeViewModel.viewState.collectAsStateWithLifecycle(initialValue = null)
    val navigateToHomeTab = rememberNavigateToHomeTab(homeNavController)
    val popHomeTabToRoot = rememberPopHomeTabToRoot(homeNavController)
    val viewEvent = remember(homeViewModel) {
        homeViewModel.viewEvent(
            navigateToSigningOut = navigateToSigningOut,
            navigateToTrash = navigateToTrash,
            navigateToTab = navigateToHomeTab,
            navigateToTabRoot = popHomeTabToRoot,
            navigateToOffline = navigateToOffline,
            navigateToSettings = navigateToSettings,
            navigateToBugReport = navigateToBugReport,
            navigateToSubscription = navigateToSubscription,
            navigateToGetMoreFreeStorage = navigateToGetMoreFreeStorage,
            navigateToOnboarding = navigateToOnboarding,
            navigateToWhatsNew = navigateToWhatsNew,
            navigateToBlackFriday2026Promo = navigateToBlackFriday2026Promo,
            navigateToAppPromo = navigateToAppPromo,
        )
    }
    viewState?.let { currentViewState ->
        Home(
            homeNavController = homeNavController,
            deepLinkBaseUrl = deepLinkBaseUrl,
            startDestination = startDestination,
            onDrawerStateChanged = onDrawerStateChanged,
            navigateToPreview = navigateToPreview,
            navigateToPreviewWithTag = navigateToPreviewWithTag,
            navigateToSorting = navigateToSorting,
            navigateToFileOrFolderOptions = navigateToFileOrFolderOptions,
            navigateToMultipleFileOrFolderOptions = navigateToMultipleFileOrFolderOptions,
            navigateToParentFolderOptions = navigateToParentFolderOptions,
            navigateToPhotosPermissionRationale = navigateToPhotosPermissionRationale,
            navigateToPhotosIssues = navigateToPhotosIssues,
            navigateToPhotosUpsell = navigateToPhotosUpsell,
            navigateToBackupSettings = navigateToBackupSettings,
            navigateToEnableBackupDialog = navigateToEnableBackupDialog,
            navigateToComputerOptions = navigateToComputerOptions,
            navigateToNotificationPermissionRationale = navigateToNotificationPermissionRationale,
            navigateToUserInvitation = navigateToUserInvitation,
            navigateToCreateNewAlbum = navigateToCreateNewAlbum,
            navigateToAlbum = navigateToAlbum,
            navigateToBlackFriday2026Promo = navigateToBlackFriday2026Promo,
            navigateToUpsellPromo = navigateToUpsellPromo,
            arguments = arguments,
            viewState = currentViewState,
            viewEvent = viewEvent,
            modifier = modifier
                .navigationBarsPadding()
                .testTag(HomeScreenTestTag.screen),
        )
        RunOnFirstLifecycleStateLaunchedEffect {
            viewEvent.onFirstLaunch(currentViewState.selectedTab)
        }
    } ?: DeferredCircularProgressIndicator(modifier)
}

@Composable
@ExperimentalCoroutinesApi
@ExperimentalAnimationApi
internal fun Home(
    homeNavController: NavHostController,
    deepLinkBaseUrl: String,
    startDestination: String,
    onDrawerStateChanged: (Boolean) -> Unit,
    navigateToPreview: (fileId: FileId, pagerType: PagerType) -> Unit,
    navigateToPreviewWithTag: (fileId: FileId, pagerType: PagerType, photoTag: PhotoTag) -> Unit,
    navigateToSorting: (sorting: Sorting) -> Unit,
    navigateToFileOrFolderOptions: (LinkId, SelectionId?) -> Unit,
    navigateToMultipleFileOrFolderOptions: (selectionId: SelectionId) -> Unit,
    navigateToParentFolderOptions: (folderId: FolderId) -> Unit,
    arguments: Bundle,
    viewState: HomeViewState,
    viewEvent: HomeViewEvent,
    modifier: Modifier = Modifier,
    navigateToPhotosPermissionRationale: () -> Unit,
    navigateToPhotosIssues: (FolderId) -> Unit,
    navigateToPhotosUpsell: () -> Unit,
    navigateToBackupSettings: () -> Unit,
    navigateToEnableBackupDialog: () -> Unit,
    navigateToComputerOptions: (deviceId: DeviceId) -> Unit,
    navigateToNotificationPermissionRationale: () -> Unit,
    navigateToUserInvitation: (Boolean) -> Unit,
    navigateToCreateNewAlbum: () -> Unit,
    navigateToAlbum: (AlbumId) -> Unit,
    navigateToBlackFriday2026Promo: () -> Unit,
    navigateToUpsellPromo: () -> Unit,
) {
    val homeScaffoldState = rememberHomeScaffoldState()
    val isDrawerOpen = with(homeScaffoldState.drawerState) {
        (isOpen && !isAnimationRunning) || (isClosed && isAnimationRunning)
    }
    LaunchedEffect(isDrawerOpen) {
        onDrawerStateChanged(isDrawerOpen)
    }
    val drawerGesturesEnabled by homeScaffoldState.drawerGesturesEnabled
    ModalBottomSheet(
        sheetState = homeScaffoldState.modalBottomSheetContentState.sheetState,
        sheetContent = homeScaffoldState.modalBottomSheetContentState.sheetContent.value,
        viewState = remember { ModalBottomSheetViewState() },
    ) {
        var beforeActionGesturesEnabled by remember { mutableStateOf(drawerGesturesEnabled) }
        val currentTabRoutes by rememberUpdatedState(viewState.tabRoutes)
        val tabRoutes = remember { { currentTabRoutes } }
        val snackbarHostState = remember(homeScaffoldState.snackbarHostState) {
            ProtonSnackbarHostState(
                homeScaffoldState.snackbarHostState,
                ProtonSnackbarType.ERROR
            )
        }
        ModalNavigationDrawer(
            modifier = modifier,
            drawerState = homeScaffoldState.drawerState,
            drawerContent = {
                BoxWithConstraints {
                    Box(
                        modifier = Modifier
                            .width(maxWidth - DrawerEndPadding)
                            .fillMaxHeight()
                    ) {
                        NavigationDrawer(
                            drawerState = homeScaffoldState.drawerState,
                            viewState = viewState.navigationDrawerViewState,
                            viewEvent = viewEvent.navigationDrawerViewEvent,
                            modifier = Modifier
                                .testTag(HomeScreenTestTag.sidebar)
                                .statusBarsPadding()
                                .navigationBarsPadding(),
                            onCloseOnActionStarted = {
                                beforeActionGesturesEnabled = drawerGesturesEnabled
                                // tapping outside of drawer closes it, once action is selected we
                                // prevent gestures so that cancellation of action is not possible
                                homeScaffoldState.drawerGesturesEnabled.value = false
                            },
                            onCloseOnActionCompleted = {
                                // restore gestures as were before action
                                homeScaffoldState.drawerGesturesEnabled.value = beforeActionGesturesEnabled
                            },
                        )
                    }
                }
            },
            gesturesEnabled = drawerGesturesEnabled,
            scrimColor = ProtonTheme.colors.blenderNorm,
        ) {
            Scaffold(
                topBar = {
                    Box(
                        modifier = Modifier
                            .statusBarsPadding()
                    ) {
                        homeScaffoldState.topAppBar.value()
                    }
                },
                bottomBar = {
                    AnimatedVisibility(
                        visible = homeScaffoldState.bottomNavigationEnabled.value,
                        enter = slideInVertically(initialOffsetY = { fullHeight: Int -> fullHeight }),
                        exit = slideOutVertically(targetOffsetY = { fullHeight: Int -> fullHeight }),
                    ) {
                        BottomNavigation(
                            modifier = Modifier
                                .testTag(HomeScreenTestTag.bottomBar),
                            selectedTab = viewState.selectedTab,
                            tabs = viewState.tabs,
                            onSelectedTab = { tab -> viewEvent.onTab(tab) },
                        )
                    }
                },
                snackbarHost = {
                    ProtonSnackbarHost(snackbarHostState)
                },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
            ) { contentPadding ->
                Column(Modifier.padding(contentPadding)) {
                    UpgradeHintBanner(
                        modifier = Modifier.padding(
                            horizontal = ProtonDimens.DefaultSpacing,
                            vertical = ProtonDimens.SmallSpacing
                        )
                    )
                    Box(Modifier.weight(1F)) {
                        ProvideContentDrawnGate {
                            CompositionLocalProvider(LocalContentFadeIn provides true) {
                                HomeNavGraph(
                                    homeNavController,
                                    deepLinkBaseUrl,
                                    arguments,
                                    startDestination,
                                    homeScaffoldState,
                                    navigateToPreview,
                                    navigateToPreviewWithTag,
                                    navigateToSorting,
                                    navigateToFileOrFolderOptions,
                                    navigateToMultipleFileOrFolderOptions,
                                    navigateToParentFolderOptions,
                                    navigateToPhotosPermissionRationale,
                                    navigateToPhotosIssues,
                                    navigateToPhotosUpsell,
                                    navigateToBackupSettings,
                                    navigateToEnableBackupDialog,
                                    navigateToComputerOptions,
                                    navigateToNotificationPermissionRationale,
                                    navigateToUserInvitation,
                                    navigateToCreateNewAlbum,
                                    navigateToAlbum,
                                    navigateToBlackFriday2026Promo,
                                    navigateToUpsellPromo,
                                    tabRoutes = tabRoutes
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val DrawerEndPadding = 56.dp

object HomeScreenTestTag {
    const val screen = "home screen"
    const val sidebar = "home sidebar"
    const val bottomBar = "home bottom bar"
}
