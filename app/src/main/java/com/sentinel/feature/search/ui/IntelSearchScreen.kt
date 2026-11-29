package com.sentinel.feature.search.ui

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sentinel.core.designsystem.theme.LocalAppSpacing
import com.sentinel.data.network.Confidence
import com.sentinel.data.network.LiveIntelFinding
import com.sentinel.domain.usecase.ResolvedSearchTarget
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.launch

@Immutable
data class IntelSearchUiModel(
    val query: String,
    val isProbing: Boolean,
    val hasSearched: Boolean,
    val resolvedTargets: ImmutableList<ResolvedSearchTarget>,
    val extractedMediaMetadata: ImmutableMap<String, String>,
    val synthesizedSummary: String?,
    val liveFindings: ImmutableList<LiveIntelFinding>,
    val recentQueries: ImmutableList<String>,
    val suggestedPivots: ImmutableList<String>,
)

sealed interface IntelSearchAction {
    data class QueryChanged(val value: String) : IntelSearchAction
    data object ExecuteSearch : IntelSearchAction
    data object ClearQuery : IntelSearchAction
    data object ClearHistory : IntelSearchAction
    data class ImageSelected(val uri: Uri) : IntelSearchAction
    data class MediaFileSelected(val uri: Uri) : IntelSearchAction
}

private fun buildReport(state: IntelSearchUiModel): String = buildString {
    appendLine("Sentinel report: ${state.query}")
    state.synthesizedSummary?.let { appendLine(it) }
    appendLine()
    state.liveFindings.forEach { f ->
        appendLine("[${f.confidence}] ${f.sourcePlatform} - ${f.summary}")
        f.details.forEach { (k, v) -> appendLine("  $k: $v") }
        if (f.profileOrPivotUrl.isNotBlank()) appendLine("  ${f.profileOrPivotUrl}")
    }
}

private fun LazyListScope.findingSection(
    title: String,
    findings: List<LiveIntelFinding>,
    card: @Composable (LiveIntelFinding) -> Unit,
) {
    if (findings.isEmpty()) return
    item(key = "hdr_$title", contentType = "header") {
        Text(
            text = "$title (${findings.size})",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    items(items = findings, key = { it.id }, contentType = { "finding" }) { card(it) }
}

@Composable
private fun ConfidenceBadge(finding: LiveIntelFinding) {
    val (label, color) = when {
        finding.category == "History" -> "SAVED" to MaterialTheme.colorScheme.secondary
        finding.confidence == Confidence.VERIFIED -> "VERIFIED" to MaterialTheme.colorScheme.primary
        finding.confidence == Confidence.LIKELY -> "LIKELY" to MaterialTheme.colorScheme.tertiary
        else -> "CHECK MANUALLY" to MaterialTheme.colorScheme.outline
    }
    Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = color)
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
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { onAction(IntelSearchAction.ImageSelected(it)) }
    }
    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { onAction(IntelSearchAction.MediaFileSelected(it)) }
    }

    val current = state.liveFindings.filter { it.category != "History" }
    val verified = current.filter { it.confidence == Confidence.VERIFIED }
    val likely = current.filter { it.confidence == Confidence.LIKELY }
    val manual = current.filter { it.confidence == Confidence.UNVERIFIED }
    val history = state.liveFindings.filter { it.category == "History" }

    val findingCard: @Composable (LiveIntelFinding) -> Unit = { finding ->
        val hasUrl = finding.profileOrPivotUrl.isNotBlank()
        Card(
            onClick = {
                if (hasUrl) {
                    runCatching { uriHandler.openUri(finding.profileOrPivotUrl) }
                } else {
                    val text = buildString {
                        append(finding.summary)
                        finding.details.forEach { (k, v) -> append("\n$k: $v") }
                    }
                    clipboardManager.setText(AnnotatedString(text))
                    coroutineScope.launch { snackbarHostState.showSnackbar("Copied to clipboard") }
                }
            },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(spacing.md),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${finding.sourcePlatform} · ${finding.category}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        ConfidenceBadge(finding)
                    }
                    Text(
                        finding.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    finding.details.forEach { (k, v) ->
                        Text(
                            "$k: $v",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Sentinel", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                "Public-source lookup for usernames, emails, domains and numbers",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.liveFindings.isNotEmpty()) {
                            IconButton(onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, buildReport(state))
                                }
                                context.startActivity(Intent.createChooser(send, "Share report"))
                            }) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share report")
                            }
                        }
                    }
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = { onAction(IntelSearchAction.QueryChanged(it)) },
                        placeholder = { Text("@handle, email, domain, +number or name", maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                            label = { Text("Screenshot OCR + EXIF") },
                            leadingIcon = { Icon(Icons.Rounded.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        )
                        AssistChip(
                            onClick = { mediaPicker.launch("*/*") },
                            label = { Text("Audio / Video metadata") },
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
                if (!state.hasSearched && state.liveFindings.isEmpty() && state.extractedMediaMetadata.isEmpty()) {
                    item(key = "empty_onboarding") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(spacing.md), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                Text("Start a lookup", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    "Username checks use the community WhatsMyName site list. Verified results come from live public APIs. Sites that block automated checks appear as links to check manually. You can also share text, screenshots or media into Sentinel from any app.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                                    AssistChip(
                                        onClick = { runCatching { uriHandler.openUri("https://osintframework.com") } },
                                        label = { Text("OSINT Framework") },
                                    )
                                    listOf("@torvalds", "kernel.org", "+968 91234567").forEach { sample ->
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
                    if (state.recentQueries.isNotEmpty()) {
                        item(key = "recent") {
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Recent searches",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = { onAction(IntelSearchAction.ClearHistory) }) { Text("Clear history") }
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                                    state.recentQueries.forEach { q ->
                                        AssistChip(
                                            onClick = {
                                                onAction(IntelSearchAction.QueryChanged(q))
                                                onAction(IntelSearchAction.ExecuteSearch)
                                            },
                                            label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                                FilterChip(selected = true, onClick = {}, label = { Text("${target.kind.name.replace('_', ' ')}: ${target.displayLabel}") })
                            }
                        }
                    }
                }

                if (state.extractedMediaMetadata.isNotEmpty()) {
                    item(key = "media_metadata") {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(spacing.md), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                                Text("File & EXIF metadata", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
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

                if (state.suggestedPivots.isNotEmpty()) {
                    item(key = "related_identifiers") {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                            Text(
                                "Related identifiers (tap to search)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                                state.suggestedPivots.forEach { q ->
                                    AssistChip(
                                        onClick = {
                                            onAction(IntelSearchAction.QueryChanged(q))
                                            onAction(IntelSearchAction.ExecuteSearch)
                                        },
                                        label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    )
                                }
                            }
                        }
                    }
                }

                findingSection("Verified", verified, findingCard)
                findingSection("Likely", likely, findingCard)
                findingSection("Check manually", manual, findingCard)
                findingSection("From earlier searches", history, findingCard)

                if (state.hasSearched && !state.isProbing && verified.isEmpty() && likely.isEmpty()) {
                    item(key = "no_verified") {
                        Text(
                            "No verified matches. That can mean the target isn't public, or the sources don't cover it. Try the manual links above or another identifier.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
