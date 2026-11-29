package com.sentinel.feature.search.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sentinel.core.designsystem.theme.LocalAppSpacing
import com.sentinel.data.network.LiveIntelFinding
import com.sentinel.domain.usecase.ResolvedSearchTarget
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.launch

@Immutable
data class IntelSearchUiModel(
    val query: String,
    val isProbing: Boolean,
    val resolvedTargets: ImmutableList<ResolvedSearchTarget>,
    val extractedMediaMetadata: ImmutableMap<String, String>,
    val synthesizedSummary: String?,
    val liveFindings: ImmutableList<LiveIntelFinding>,
)

sealed interface IntelSearchAction {
    data class QueryChanged(val value: String) : IntelSearchAction
    data object ExecuteSearch : IntelSearchAction
    data object ClearQuery : IntelSearchAction
    data class ImageSelected(val uri: Uri) : IntelSearchAction
    data class MediaFileSelected(val uri: Uri) : IntelSearchAction
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntelSearchScreen(
    state: IntelSearchUiModel,
    onAction: (IntelSearchAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalAppSpacing.current
    val focusManager = LocalFocusManager.current
    val uriHandler = LocalUriHandler.current
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { onAction(IntelSearchAction.ImageSelected(it)) }
    }
    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { onAction(IntelSearchAction.MediaFileSelected(it)) }
    }

    Scaffold(
        modifier = modifier.fillMaxSize().safeDrawingPadding().imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.md, vertical = spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = { onAction(IntelSearchAction.QueryChanged(it)) },
                        placeholder = { Text("Ask a question, @handle, +968 number, domain, or name…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.query.isNotEmpty()) {
                                IconButton(onClick = { onAction(IntelSearchAction.ClearQuery) }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "Clear search query")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            focusManager.clearFocus()
                            onAction(IntelSearchAction.ExecuteSearch)
                        }),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(spacing.xxs),
                    ) {
                        AssistChip(
                            onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            label = { Text("Image / Screenshot OCR + EXIF") },
                            leadingIcon = { Icon(Icons.Rounded.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        )
                        AssistChip(
                            onClick = { mediaPicker.launch("*/*") },
                            label = { Text("Voice / Video Meta") },
                            leadingIcon = { Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        )
                    }
                }
            }

            AnimatedVisibility(visible = state.isProbing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                if (state.query.isBlank() && state.liveFindings.isEmpty() && state.extractedMediaMetadata.isEmpty()) {
                    item(key = "empty_onboarding") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(spacing.md), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                Text("Unified Intelligence Search", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    "Type a username, +968 phone number, domain, or ask a question—or share any screenshot, voice note, or video directly into Sentinel.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                                    listOf("@qpaylb", "+968 91234567", "Who owns merqelo92.shop?").forEach { sample ->
                                        AssistChip(
                                            onClick = {
                                                onAction(IntelSearchAction.QueryChanged(sample))
                                                onAction(IntelSearchAction.ExecuteSearch)
                                            },
                                            label = { Text(sample) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.resolvedTargets.isNotEmpty()) {
                    item(key = "detected_targets") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                            state.resolvedTargets.forEach { target ->
                                FilterChip(selected = true, onClick = {}, label = { Text("${target.kind.name}: ${target.displayLabel}") })
                            }
                        }
                    }
                }

                if (state.extractedMediaMetadata.isNotEmpty()) {
                    item(key = "media_metadata") {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(spacing.md), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                                Text("File & EXIF Forensics", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                state.extractedMediaMetadata.forEach { (k, v) ->
                                    Text("$k: $v", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }

                state.synthesizedSummary?.let { summary ->
                    item(key = "synthesized_answer") {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(spacing.md))
                        }
                    }
                }

                items(items = state.liveFindings, key = { it.id }, contentType = { "live_finding" }) { finding ->
                    val hasUrl = finding.profileOrPivotUrl.isNotBlank()
                    Card(
                        onClick = {
                            if (hasUrl) runCatching { uriHandler.openUri(finding.profileOrPivotUrl) }
                            else {
                                clipboardManager.setText(AnnotatedString(finding.summary))
                                coroutineScope.launch { snackbarHostState.showSnackbar("Copied finding to clipboard") }
                            }
                        },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${finding.sourcePlatform} · ${finding.category}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(finding.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(
                                imageVector = if (hasUrl) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.ContentCopy,
                                contentDescription = if (hasUrl) "Open ${finding.sourcePlatform}" else "Copy finding",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
