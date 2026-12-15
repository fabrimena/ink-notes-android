package com.fabrimena.inknotes

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.fabrimena.inknotes.data.repository.ImportResult
import com.fabrimena.inknotes.ui.navigation.AppNavHost
import com.fabrimena.inknotes.ui.theme.InkNotesTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** Documento que hay que abrir porque llegó un PDF desde otra app ("Abrir con"). */
    private val documentToOpen = MutableStateFlow<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        requestHighestRefreshRate()
        setContent {
            val openRequest by documentToOpen.collectAsStateWithLifecycle()
            InkNotesTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    AppNavHost(
                        documentToOpen = openRequest,
                        onDocumentOpened = { documentToOpen.value = null },
                    )
                }
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Importa el PDF que otra app pidió abrir con esta y lo abre en el editor. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        val repository = (application as InkNotesApp).container.libraryRepository
        lifecycleScope.launch {
            when (val result = repository.importPdf(folderId = null, uri = uri)) {
                is ImportResult.Success -> documentToOpen.value = result.documentId
                ImportResult.Unreadable ->
                    Toast.makeText(this@MainActivity, R.string.import_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * Pide la frecuencia de refresco más alta de la pantalla (por ejemplo 120 Hz) con la misma resolución.
     * Con más cuadros por segundo la tinta aparece antes bajo la punta del lápiz.
     */
    private fun requestHighestRefreshRate() {
        val screen: Display = currentDisplay() ?: return
        val current = screen.mode
        val best = screen.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        if (best.modeId != current.modeId) {
            window.attributes = window.attributes.also { it.preferredDisplayModeId = best.modeId }
        }
    }

    private fun currentDisplay(): Display? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay
        }
}
