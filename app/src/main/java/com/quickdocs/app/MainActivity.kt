package com.quickdocs.app

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.quickdocs.app.ui.navigation.QuickDocsAppRoot
import com.quickdocs.app.ui.theme.QuickDocsTheme

class MainActivity : ComponentActivity() {

    private var pendingFolderCallback: ((Uri) -> Unit)? = null
    private var pendingFilesCallback: ((List<Uri>) -> Unit)? = null
    private var sharedIncomingText by mutableStateOf<String?>(null)

    private val openDocumentTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        val callback = pendingFolderCallback
        pendingFolderCallback = null
        if (uri != null) {
            callback?.invoke(uri)
        }
    }

    private val openMultipleDocumentsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        val callback = pendingFilesCallback
        pendingFilesCallback = null
        if (uris.isNotEmpty()) {
            callback?.invoke(uris)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        sharedIncomingText = extractSharedText(intent)

        val container = (application as QuickDocsApplication).container

        setContent {
            val isDark = isSystemInDarkTheme()
            SideEffect {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }
            QuickDocsTheme(darkTheme = isDark) {
                QuickDocsAppRoot(
                    repository = container.documentRepository,
                    savedLinkRepository = container.savedLinkRepository,
                    hybridSearchEngine = container.hybridSearchEngine,
                    sharedIncomingText = sharedIncomingText,
                    onConsumeSharedText = { sharedIncomingText = null },
                    onPickFolder = { onPicked ->
                        pendingFolderCallback = onPicked
                        openDocumentTreeLauncher.launch(null)
                    },
                    onPickFiles = { onPicked ->
                        pendingFilesCallback = onPicked
                        openMultipleDocumentsLauncher.launch(arrayOf("*/*"))
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedText(intent)?.let { incoming ->
            sharedIncomingText = incoming
        }
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        if (intent.type?.startsWith("text/") != true) return null
        return intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.ifBlank { null }
    }
}
