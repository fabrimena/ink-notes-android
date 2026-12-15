package com.fabrimena.inknotes.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fabrimena.inknotes.ui.editor.EditorRoute
import com.fabrimena.inknotes.ui.library.LibraryRoute

private object Routes {
    const val ARG_ID = "id"
    const val LIBRARY = "library/{$ARG_ID}"
    const val EDITOR = "editor/{$ARG_ID}"

    /** Id de carpeta que representa la raíz de la biblioteca. */
    const val ROOT = -1L

    fun library(folderId: Long?) = "library/${folderId ?: ROOT}"
    fun editor(documentId: Long) = "editor/$documentId"
}

// Transiciones cortas: la navegación debe sentirse inmediata.
private const val ENTER_MS = 200
private const val EXIT_MS = 150

/**
 * @param documentToOpen documento que llegó desde otra app; se abre en cuanto aparece.
 */
@Composable
fun AppNavHost(
    documentToOpen: Long?,
    onDocumentOpened: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = Routes.library(null),
        enterTransition = { fadeIn(tween(ENTER_MS)) + slideInHorizontally(tween(ENTER_MS)) { it / 14 } },
        exitTransition = { fadeOut(tween(EXIT_MS)) },
        popEnterTransition = { fadeIn(tween(ENTER_MS)) },
        popExitTransition = { fadeOut(tween(EXIT_MS)) + slideOutHorizontally(tween(EXIT_MS)) { it / 14 } },
    ) {
        composable(
            route = Routes.LIBRARY,
            arguments = listOf(navArgument(Routes.ARG_ID) { type = NavType.LongType }),
        ) { entry ->
            val folderId = entry.idArgument().takeIf { it != Routes.ROOT }
            LibraryRoute(
                folderId = folderId,
                onOpenFolder = { id -> if (entry.isResumed()) navController.navigate(Routes.library(id)) },
                onOpenDocument = { id -> if (entry.isResumed()) navController.navigate(Routes.editor(id)) },
                onBack = { navController.popIfResumed(entry) },
            )
        }

        composable(
            route = Routes.EDITOR,
            arguments = listOf(navArgument(Routes.ARG_ID) { type = NavType.LongType }),
        ) { entry ->
            EditorRoute(
                documentId = entry.idArgument(),
                onBack = { navController.popIfResumed(entry) },
            )
        }
    }

    LaunchedEffect(documentToOpen) {
        val id = documentToOpen ?: return@LaunchedEffect
        navController.navigate(Routes.editor(id))
        onDocumentOpened()
    }
}

private fun NavBackStackEntry.idArgument(): Long = arguments?.getLong(Routes.ARG_ID) ?: Routes.ROOT

private fun NavBackStackEntry.isResumed(): Boolean = lifecycle.currentState == Lifecycle.State.RESUMED

// Evita dobles toques: solo se navega desde la pantalla que está activa.
private fun NavHostController.popIfResumed(entry: NavBackStackEntry): Boolean {
    if (!entry.isResumed()) return false
    return popBackStack()
}
