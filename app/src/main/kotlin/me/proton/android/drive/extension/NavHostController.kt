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

package me.proton.android.drive.extension

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.navigation.NavController
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import me.proton.core.drive.base.domain.util.coRunCatchingException

fun NavHostController.runFromRoute(route: String, block: () -> Unit) = takeIf {
    currentDestination?.route == route
}?.let {
    block()
}

@Composable
fun NavHostController.isCurrentDestination(route: String): State<Boolean> = remember(this, route) {
    currentBackStackEntryFlow.map { entry -> entry.destination.route == route }
}.collectAsState(initial = false)

/**
 * The routes on the back stack, comma separated, for debug logging. Navigation 2.7.7 has no public
 * API for the whole back stack: `currentBackStack` is restricted to its library group.
 */
@get:SuppressLint("RestrictedApi")
val NavController.backStackRoutes: Flow<String>
    get() = currentBackStack.map { entries -> entries.map { entry -> entry.destination.route }.joinToString() }

val NavHostController.graphFlow: Flow<NavGraph?> get() = flow {
    while (true) {
        coRunCatchingException { this@graphFlow.graph }
            .getOrNull()
            .let { graph ->
                emit(graph)
                if (graph == null) delay(50) else return@flow
            }
    }
}

suspend fun NavHostController.ensureNavGraphSet(): NavHostController = graphFlow
    .distinctUntilChanged()
    .filterNotNull()
    .first()
    .let { this }
