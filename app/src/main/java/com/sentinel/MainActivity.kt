package com.sentinel

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sentinel.core.designsystem.theme.SentinelTheme
import com.sentinel.feature.search.IntelSearchViewModel
import com.sentinel.feature.search.ui.IntelSearchAction
import com.sentinel.feature.search.ui.IntelSearchScreen
import dagger.hilt.android.AndroidEntryPoint

sealed interface IncomingSharePayload {
    data class Text(val content: String) : IncomingSharePayload
    data class Image(val uri: Uri) : IncomingSharePayload
    data class AudioOrVideo(val uri: Uri) : IncomingSharePayload
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private var pendingShare by mutableStateOf<IncomingSharePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        pendingShare = parseIntent(intent)

        setContent {
            SentinelTheme {
                val viewModel: IntelSearchViewModel = hiltViewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(pendingShare) {
                    val share = pendingShare ?: return@LaunchedEffect
                    when (share) {
                        is IncomingSharePayload.Text -> {
                            viewModel.onAction(IntelSearchAction.QueryChanged(share.content))
                            viewModel.onAction(IntelSearchAction.ExecuteSearch)
                        }
                        is IncomingSharePayload.Image -> viewModel.onAction(IntelSearchAction.ImageSelected(share.uri))
                        is IncomingSharePayload.AudioOrVideo -> viewModel.onAction(IntelSearchAction.MediaFileSelected(share.uri))
                    }
                    pendingShare = null
                }

                IntelSearchScreen(state = uiState, onAction = viewModel::onAction)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIntent(intent)?.let { pendingShare = it }
    }

    private fun parseIntent(intent: Intent?): IncomingSharePayload? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val mime = intent.type.orEmpty()
        return when {
            mime.startsWith("text/") -> {
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
                val body = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                listOf(subject, body).filter { it.isNotBlank() }.joinToString("\n").takeIf { it.isNotBlank() }?.let { IncomingSharePayload.Text(it) }
            }
            mime.startsWith("image/") -> extractUri(intent)?.let { IncomingSharePayload.Image(it) }
            mime.startsWith("audio/") || mime.startsWith("video/") -> extractUri(intent)?.let { IncomingSharePayload.AudioOrVideo(it) }
            else -> null
        }
    }

    private fun extractUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
}
