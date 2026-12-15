package com.fabrimena.inknotes.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fabrimena.inknotes.AppContainer
import com.fabrimena.inknotes.InkNotesApp

/**
 * Crea (o recupera) un ViewModel con acceso al [AppContainer]. El ViewModel queda ligado al
 * destino de navegación actual, así que se destruye cuando la pantalla sale de la pila.
 */
@Composable
inline fun <reified VM : ViewModel> appViewModel(crossinline create: (AppContainer) -> VM): VM {
    val container = (LocalContext.current.applicationContext as InkNotesApp).container
    return viewModel(factory = viewModelFactory { initializer { create(container) } })
}

/** Acceso directo al contenedor desde un composable. */
@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as InkNotesApp).container
