package com.example

import android.content.Intent
import android.graphics.Color
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.FolioApp
import com.example.ui.theme.FolioTheme
import com.example.ui.theme.isFolioDarkTheme
import com.example.viewmodel.FileManagerViewModel

class MainActivity : ComponentActivity() {

    private lateinit var fileManagerViewModel: FileManagerViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        fileManagerViewModel = ViewModelProvider(this)[FileManagerViewModel::class.java]
        handleIncomingIntent(intent)
        setContent {
            val state by fileManagerViewModel.uiState.collectAsStateWithLifecycle()
            val darkTheme = isFolioDarkTheme(state.themeConfig.themeMode)

            LaunchedEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
            }

            FolioTheme(themeConfig = state.themeConfig) {
                FolioApp(viewModel = fileManagerViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                fileManagerViewModel.onExternalUsbAttachIntent()
            }
            Intent.ACTION_VIEW -> {
                val dataUri = intent.data
                val hintPathOrUuid = dataUri?.let { uri ->
                    when (uri.scheme) {
                        "file" -> uri.path
                        "content" -> {
                            // Extracts volume UUID from URIs like
                            // content://com.android.externalstorage.documents/root/1234-5678
                            uri.lastPathSegment
                                ?.substringBefore(':')
                                ?.takeIf { it.isNotBlank() && !it.equals("primary", ignoreCase = true) }
                        }
                        else -> uri.path
                    }
                }
                fileManagerViewModel.onExternalFolderOpenIntent(hintPathOrUuid)
            }
        }
    }
}
