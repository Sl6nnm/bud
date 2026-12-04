package app.hub

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File

private val HubBg = Color(0xFFF7F8F5)
private val HubSurface = Color(0xFFFFFFFF)
private val HubSurface2 = Color(0xFFE9EEE9)
private val HubMint = Color(0xFF1F5D52)
private val HubText = Color(0xFF17201B)
private val HubMuted = Color(0xFF53635A)
private val HubLine = Color(0xFFD8E0DA)

@Composable
fun HubTheme(content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = HubMint,
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF426B8A),
        onSecondary = Color(0xFFFFFFFF),
        background = HubBg,
        onBackground = HubText,
        surface = HubSurface,
        onSurface = HubText,
        surfaceVariant = HubSurface2,
        onSurfaceVariant = HubMuted,
        outline = HubLine,
        error = Color(0xFFB3261E),
    )
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
fun StatusPanel() {
    if (Hub.busy > 0 || Hub.progress.isNotBlank() || Hub.log.isNotEmpty()) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            colors = CardDefaults.cardColors(containerColor = HubSurface),
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, HubLine),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(if (Hub.busy > 0) HubMint else HubMuted, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(if (Hub.busy > 0) "WORK IN PROGRESS" else "RECENT ACTIVITY",
                        style = MaterialTheme.typography.labelSmall, color = HubMuted, letterSpacing = 1.sp)
                    Spacer(Modifier.weight(1f))
                    if (Hub.busy > 0) Text("${Hub.busy} active", color = HubMint, style = MaterialTheme.typography.labelSmall)
                }
                if (Hub.busy > 0) LinearProgressIndicator(Modifier.fillMaxWidth(), color = HubMint)
                if (Hub.progress.isNotBlank()) Text(Hub.progress, color = HubText, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Hub.log.takeLast(2).forEach { Text(it, color = HubMuted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    val selected = remember { mutableStateListOf<String>() }
    var viewing by remember { mutableStateOf<File?>(null) }
    var pendingDelete by remember { mutableStateOf<List<File>?>(null) }
    var downloadUrl by remember { mutableStateOf("") }
    var downloadMode by remember { mutableStateOf(LinkMode.VIDEO) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) Hub.job(ctx, "Import") {
            val results = uris.map { Store.importUri(ctx.applicationContext, it) }
            val extracted = results.sumOf { it.derived.size }
            Hub.say("Imported ${results.size} item(s)" + if (extracted > 0) " · extracted $extracted file(s)" else "")
            results.mapNotNull { it.note }.forEach { Hub.say(it) }
        }
    }

    val inboxFiles = remember(Hub.rev) { Store.list(Folder.INBOX) }
    val downloadFiles = remember(Hub.rev) { Store.list(Folder.DOWNLOADS) }
    val outputFiles = remember(Hub.rev) {
        Store.list(Folder.AI).map { it to ("AI/" + Store.rel(Folder.AI, it)) } +
            Store.list(Folder.ANSWERS).map { it to ("Answers/" + Store.rel(Folder.ANSWERS, it)) }
    }
    val totalItems = remember(Hub.rev) { Folder.values().sumOf { Store.list(it).size } }
    val totalBytes = remember(Hub.rev) { Folder.values().sumOf { folder -> Store.list(folder).sumOf { it.length() } } }
    val labels = listOf("Inbox", "AI", "Downloads", "Settings")
    val icons = listOf(Icons.Default.Email, Icons.Default.Build, Icons.Default.PlayArrow, Icons.Default.Settings)
    val visibleFiles = when (tab) { 0, 1 -> inboxFiles; 2 -> downloadFiles; else -> emptyList() }

    Scaffold(
        containerColor = HubBg,
        topBar = {
            TopAppBar(
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("PHONE HUB", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, color = HubMint)
                        Text(labels[tab], fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = HubText)
                    }
                },
                actions = {
                    if (tab == 0) IconButton(onClick = { picker.launch("*/*") }) {
                        Icon(Icons.Default.Add, contentDescription = "Import files", tint = HubMint, modifier = Modifier.size(27.dp))
                    }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = HubBg),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = HubSurface, contentColor = HubText) {
                labels.forEachIndexed { i, label ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i; selected.clear() },
                        icon = { Icon(icons[i], contentDescription = label) },
                        label = { Text(label, maxLines = 1, softWrap = false) },
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Card(colors = CardDefaults.cardColors(containerColor = HubSurface), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, HubLine)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("PERSONAL WORKSPACE", color = HubMint, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.2.sp)
                                Text("Your files, in one place.", color = HubText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                Text("Import and organize content. Original files remain unchanged.", color = HubMuted, style = MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    MetricPill("ITEMS", totalItems.toString())
                                    MetricPill("STORAGE", formatSize(totalBytes))
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Inbox", color = HubText, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                                Text("${inboxFiles.size} original item(s)", color = HubMuted, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { picker.launch("*/*") }) { Text("Import", color = HubMint) }
                        }
                    }
                    if (inboxFiles.isEmpty()) EmptyState("Your inbox is clear", "Share something from another app or import a file to get started.")
                    else FileList(inboxFiles, Folder.INBOX, selected, selectable = false, onViewing = { viewing = it })
                }
                1 -> {
                    Column(Modifier.weight(1f)) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Prepare compact, clean context from your files. Preview the result, then optionally send it to an AI model.", color = HubMuted, style = MaterialTheme.typography.bodyMedium)
                            Text("SOURCE FILES · ${inboxFiles.size}", color = HubText, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium, letterSpacing = 0.5.sp)
                        }
                        if (inboxFiles.isEmpty()) EmptyState("No source files yet", "Import files into Inbox. Select them here to create a token-efficient bundle.")
                        else FileList(inboxFiles, Folder.INBOX, selected, selectable = true, onViewing = { viewing = it })
                        if (selected.isNotEmpty()) {
                            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = HubSurface2), shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, HubLine)) {
                                Column(Modifier.padding(10.dp)) {
                                    Text("${selected.size} source file(s) selected", color = HubMint, fontWeight = FontWeight.SemiBold)
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(onClick = { Hub.makeAiReady(ctx, selected.map { File(it) }) }) { Text("Prepare compact bundle") }
                                        TextButton(onClick = { Hub.ask(ctx, selected.map { File(it) }) }) { Text("Prepare + ask AI") }
                                        TextButton(onClick = { selected.clear() }) { Text("Clear") }
                                    }
                                }
                            }
                        }
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text("PREPARED FILES & ANSWERS · ${outputFiles.size}", color = HubText, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium, letterSpacing = 0.5.sp)
                            Text("Both outputs stay here. Open a prepared bundle to review or copy it; open an answer to read the response.", color = HubMuted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (outputFiles.isEmpty()) {
                            Text("Nothing prepared yet", color = HubMuted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        } else {
                            LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                items(outputFiles, key = { it.first.absolutePath }) { (f, display) ->
                                    FileRow(display, f.length(), false, {}, onOpen = { if (Hub.isEditable(f)) viewing = f else Hub.open(ctx, f) }, showCheck = false)
                                }
                            }
                        }
                    }
                }
                2 -> DownloadsPane(
                    files = downloadFiles,
                    url = downloadUrl,
                    onUrlChange = { downloadUrl = it },
                    mode = downloadMode,
                    onModeChange = { downloadMode = it },
                    onDownload = {
                        val value = downloadUrl.trim()
                        if (!value.startsWith("https://") && !value.startsWith("http://")) Hub.say("Enter a valid http(s) URL")
                        else Hub.link(ctx, value, downloadMode)
                    },
                    onViewing = { viewing = it },
                )
                else -> SettingsPane()
            }
            StatusPanel()
        }
    }

    if (selected.isNotEmpty() && tab == 0) {
        // Inbox selection is intentionally limited to safe, non-destructive actions in this tab.
        // AI preparation and optional model submission live together in the AI workspace.
    }

    viewing?.let { file ->
        Dialog(onDismissRequest = { viewing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = HubBg) { Editor(file, onClose = { viewing = null }) }
        }
    }

    pendingDelete?.let { deleting ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete derived files?") },
            text = { Text("${deleting.size} file(s) will be deleted. Original Inbox files are protected.") },
            confirmButton = {
                TextButton(onClick = {
                    val deleted = deleting.count { f -> !Store.isOriginal(f) && f.delete() }
                    selected.clear(); pendingDelete = null
                    Hub.say("Deleted $deleted derived file(s)"); Hub.bump()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
            containerColor = HubSurface,
        )
    }
}

@Composable
private fun EmptyState(title: String, message: String) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = HubSurface), shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, HubLine)) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = HubText, fontWeight = FontWeight.SemiBold)
            Text(message, color = HubMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ColumnScope.FileList(files: List<File>, folder: Folder, selected: MutableList<String>, selectable: Boolean, onViewing: (File) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        items(files, key = { it.absolutePath }) { f ->
            FileRow(Store.rel(folder, f), f.length(), f.absolutePath in selected,
                onCheck = { checked -> if (selectable) { if (checked) { if (f.absolutePath !in selected) selected.add(f.absolutePath) } else selected.remove(f.absolutePath) } },
                onOpen = { onViewing(f) }, showCheck = selectable)
        }
    }
}

@Composable
private fun DownloadsPane(files: List<File>, url: String, onUrlChange: (String) -> Unit, mode: LinkMode, onModeChange: (LinkMode) -> Unit, onDownload: () -> Unit, onViewing: (File) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Paste a media URL to download with yt-dlp, or extract a readable article.", color = HubMuted, style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(value = url, onValueChange = onUrlChange, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Video or article URL") }, placeholder = { Text("https://…") })
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { onModeChange(LinkMode.VIDEO) }) { Text(if (mode == LinkMode.VIDEO) "✓ Video" else "Video") }
                TextButton(onClick = { onModeChange(LinkMode.AUDIO) }) { Text(if (mode == LinkMode.AUDIO) "✓ Audio" else "Audio") }
                TextButton(onClick = { onModeChange(LinkMode.ARTICLE) }) { Text(if (mode == LinkMode.ARTICLE) "✓ Article" else "Article") }
            }
            Button(onClick = onDownload, enabled = url.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text(when (mode) { LinkMode.VIDEO -> "Download video"; LinkMode.AUDIO -> "Download audio"; else -> "Extract article" })
            }
            Text("SAVED DOWNLOADS · ${files.size}", color = HubText, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
        }
        if (files.isEmpty()) EmptyState("No downloads yet", "Downloads from the URL field will appear here.")
        else LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(files, key = { it.absolutePath }) { f -> FileRow(Store.rel(Folder.DOWNLOADS, f), f.length(), false, {}, onOpen = { onViewing(f) }, showCheck = false) }
        }
    }
}

@Composable
private fun MetricPill(label: String, value: String) {
    Surface(color = HubSurface, shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(label, color = HubMuted, fontSize = 9.sp, letterSpacing = 1.sp)
            Text(value, color = HubText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

@Composable
fun FileRow(name: String, size: Long, checked: Boolean, onCheck: (Boolean) -> Unit, onOpen: () -> Unit, showCheck: Boolean = true) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = HubSurface),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, HubLine),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { onOpen() }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).background(HubSurface2, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Text(name.substringAfterLast('.', "FILE").take(4).uppercase(), color = HubMint, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(name, color = HubText, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(formatSize(size), color = HubMuted, style = MaterialTheme.typography.bodySmall)
            }
            if (showCheck) Checkbox(checked = checked, onCheckedChange = onCheck)
        }
    }
}

fun formatSize(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> (b / 1024).toString() + " KB"
    else -> String.format(java.util.Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
}

@Composable
fun Editor(f: File, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var file by remember(f) { mutableStateOf(f) }
    var text by remember(file) { mutableStateOf(try { file.readText() } catch (e: Exception) { "" }) }
    val original = Store.isOriginal(file)
    Column(Modifier.fillMaxSize().background(HubBg).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(file.name, color = HubText, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            if (!original) TextButton(onClick = {
                try { Store.writeTextAtomic(file, text); Hub.say("Saved " + file.name); Hub.bump() }
                catch (e: Exception) { Hub.say("Save failed: " + (e.message ?: "unknown error")) }
            }) { Text("Save", color = HubMint) }
            TextButton(onClick = { Hub.copy(ctx, text) }) { Text("Copy", color = HubMint) }
            TextButton(onClick = onClose) { Text("Close", color = HubMuted) }
        }
        if (original) {
            Text("Original file · read-only. Create a separate editable copy to make changes.", color = HubMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
            TextButton(onClick = {
                try {
                    val copy = Store.derivedCopy(file)
                    file = copy
                    text = try { copy.readText() } catch (e: Exception) { "" }
                    Hub.say("Created editable copy: " + copy.name)
                    Hub.bump()
                } catch (e: Throwable) { Hub.say("Could not create copy: " + (e.message ?: e.javaClass.simpleName)) }
            }) { Text("Create editable copy", color = HubMint) }
        }
        OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxSize(), label = { Text("Content") })
    }
}

@Composable
fun SettingsPane() {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf(Prefs.apiKey) }
    var model by remember { mutableStateOf(Prefs.model) }
    var prompt by remember { mutableStateOf(Prefs.prompt) }
    var auto by remember { mutableStateOf(Prefs.autoSend) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = HubSurface), shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, HubLine)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("AI CONNECTION", color = HubMint, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.3.sp)
                Text("OpenRouter", color = HubText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("Your key stays in this app's private preferences. Nothing is sent until you start an AI action or enable auto-send.", color = HubMuted, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = key, onValueChange = { key = it; Prefs.apiKey = it }, label = { Text("API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = model, onValueChange = { model = it; Prefs.model = it }, label = { Text("Model ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = prompt, onValueChange = { prompt = it; Prefs.prompt = it }, label = { Text("Default instruction") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = HubSurface), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("AUTOMATION", color = HubMint, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.3.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-send shared files", color = HubText, fontWeight = FontWeight.Medium)
                        Text("Sends imported content to your selected AI model automatically.", color = HubMuted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = auto, onCheckedChange = { auto = it; Prefs.autoSend = it })
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = HubSurface), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("DOWNLOAD ENGINE", color = HubMint, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.3.sp)
                Text("yt-dlp and FFmpeg", color = HubText, fontWeight = FontWeight.SemiBold)
                Text("Update the downloader components if media downloads stop working.", color = HubMuted, style = MaterialTheme.typography.bodySmall)
                Button(onClick = { Hub.job(ctx, "yt-dlp update") { Hub.say("yt-dlp: " + Downloader.update(ctx.applicationContext)) } }) { Text("Update yt-dlp") }
            }
        }
    }
}

@Composable
fun ShareScreen(url: String?, imported: List<File>, onOpen: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    Surface(Modifier.fillMaxSize(), color = HubBg) {
        Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("HUB", color = HubMint, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Text("Quick actions", color = HubText, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            if (url != null) {
                Card(colors = CardDefaults.cardColors(containerColor = HubSurface), shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, HubLine)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(url, color = HubMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Button(onClick = { Hub.link(ctx, url, LinkMode.VIDEO) }, modifier = Modifier.fillMaxWidth()) { Text("Download video · MP4") }
                        Button(onClick = { Hub.link(ctx, url, LinkMode.AUDIO) }, modifier = Modifier.fillMaxWidth()) { Text("Download audio · MP3") }
                        Button(onClick = { Hub.link(ctx, url, LinkMode.ARTICLE) }, modifier = Modifier.fillMaxWidth()) { Text("Save article as Markdown") }
                        TextButton(onClick = { Hub.link(ctx, url, LinkMode.SAVE) }, modifier = Modifier.fillMaxWidth()) { Text("Save link only") }
                    }
                }
            } else if (imported.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = HubSurface), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Saved to Inbox", color = HubMint, fontWeight = FontWeight.SemiBold)
                        imported.forEach { Text("• " + it.name, color = HubText, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        Button(onClick = { Hub.ask(ctx, imported) }, modifier = Modifier.fillMaxWidth()) { Text("Ask AI now") }
                        Button(onClick = { Hub.makeAiReady(ctx, imported) }, modifier = Modifier.fillMaxWidth()) { Text("Make AI-ready") }
                    }
                }
            } else {
                Text("Receiving shared content…", color = HubMuted)
            }
            StatusPanel()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onOpen) { Text("Open Hub", color = HubMint) }
                TextButton(onClick = onClose) { Text("Close", color = HubMuted) }
            }
        }
    }
}
