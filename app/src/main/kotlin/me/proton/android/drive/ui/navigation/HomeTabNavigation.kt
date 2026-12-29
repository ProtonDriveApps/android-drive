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

package me.proton.android.drive.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination

/**
 * Selects the home tab at [route], keeping the start tab at the bottom of the back stack and saving
 * the state of the tab being left.
 *
 * The start tab is popped back to, never restored. A notification's deep link builds the start tab
 * with the linked tab on top without going through this function, and popping the linked tab then
 * saves its state for the start tab too, so restoring the start tab would open the linked tab
 * again. Popping up to the start tab while it is on top also leaves an empty saved state for it,
 * so restoring it would do nothing. If the start tab is not on the back stack, it is navigated to.
 */
fun NavController.navigateToHomeTab(route: String) {
    val startDestinationId = graph.findStartDestination().id
    val isStartTab = graph.findNode(route)?.id == startDestinationId
    if (isStartTab) {
        popBackStack(startDestinationId, inclusive = false, saveState = true)
        if (currentDestination?.id == startDestinationId) return
    }
    navigate(route) {
        popUpTo(startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = !isStartTab
    }
}

fun NavController.popHomeTabToRoot() {
    val tabDestinationId = currentDestination?.id ?: return
    while (previousBackStackEntry?.destination?.id == tabDestinationId) {
        if (!popBackStack()) return
    }
}

@Composable
fun rememberNavigateToHomeTab(homeNavController: NavController): (String) -> Unit {
    val currentHomeNavController by rememberUpdatedState(homeNavController)
    return remember { { route: String -> currentHomeNavController.navigateToHomeTab(route) } }
}

@Composable
fun rememberPopHomeTabToRoot(homeNavController: NavController): () -> Unit {
    val currentHomeNavController by rememberUpdatedState(homeNavController)
    return remember { { currentHomeNavController.popHomeTabToRoot() } }
}
