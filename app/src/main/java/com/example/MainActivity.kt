package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.detection.ScanSource
import com.example.ui.QRShieldNavGraph
import com.example.ui.QRShieldViewModel
import com.example.ui.theme.QRShieldTheme

class MainActivity : FragmentActivity() {

    private val viewModel: QRShieldViewModel by viewModels()
    private var openPasteImmediately by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            QRShieldTheme(darkTheme = prefs.isObsidianDark) {
                QRShieldNavGraph(
                    viewModel = viewModel,
                    openPasteImmediately = openPasteImmediately,
                )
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
            "com.example.action.OPEN_PASTE" -> {
                openPasteImmediately = true
            }
            Intent.ACTION_SEND -> {
                val mime = intent.type.orEmpty()
                if (mime.startsWith("text/")) {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.take(2048)
                    if (!sharedText.isNullOrBlank()) {
                        viewModel.analyzePayload(sharedText, ScanSource.SHARE_SHEET)
                    }
                } else if (mime.startsWith("image/")) {
                    val imageUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_STREAM)
                    }
                    if (imageUri != null) {
                        viewModel.analyzePickedImageUri(this, imageUri, userReportedSticker = false)
                    }
                }
            }
        }
    }
}
