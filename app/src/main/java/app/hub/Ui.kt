package app.hub

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File

@Composable
fun HubTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = if (Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else {
        if (dark) darkColorScheme() else lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun StatusPanel() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        if (Hub.busy > 0) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        if (Hub.progress.isNotBlank()) {
            Text(
                Hub.progress,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        for (line in Hub.log.takeLast(4)) {
            Text(line, style = MaterialTheme.typography.bodySmall)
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
    val folders = Folder.values()
    val labels = listOf("Inbox", "AI", "Answers", "Downloads", "Settings")
    val icons = listOf(Icons.Default.Email, Icons.Default.Build, Icons.Default.Check, Icons.Default.PlayArrow, Icons.Default.Settings)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            Hub.job(ctx, "Import") {
                val results = uris.map { Store.importUri(ctx.applicationContext, it) }
                val extracted = results.sumOf { it.derived.size }
                val suffix = if (extracted > 0) " (extracted $extracted file(s) to AI/Extracted)" else ""
                Hub.say("✓ Imported " + results.size + " item(s)" + suffix)
                results.mapNotNull { it.note }.forEach { Hub.say("• " + it) }
            }
        }
    }

    val files = remember(tab, Hub.rev) {
        if (tab < folders.size) Store.list(folders[tab]) else emptyList()
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Hub - " + labels[tab]) }) },
        bottomBar = {
            NavigationBar {
                labels.forEachIndexed { i, label ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = {
                            tab = i
                            selected.clear()
                        },
                        icon = { Icon(icons[i], contentDescription = label) },
                        label = { Text(label, maxLines = 1) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == 0) {
                FloatingActionButton(onClick = { picker.launch("*/*") }) {
                    Icon(Icons.Default.Add, contentDescription = "Add files")
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (tab >= folders.size) {
                Column(Modifier.weight(1f)) { SettingsPane() }
            } else {
                if (files.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextButton(onClick = {
                            selected.clear()
                            selected.addAll(files.map { it.absolutePath })
                        }) { Text("All") }
                        TextButton(onClick = { selected.clear() }) { Text("None") }
                        if (selected.isNotEmpty()) {
                            TextButton(onClick = {
                                Hub.makeAiReady(ctx, selected.map { File(it) })
                                selected.clear()
                            }) { Text("AI-ready") }
                            TextButton(onClick = {
                                Hub.ask(ctx, selected.map { File(it) })
                                selected.clear()
                            }) { Text("Ask AI") }
                            TextButton(onClick = { Hub.shareFiles(ctx, selected.map { File(it) }) }) { Text("Share") }
                            TextButton(onClick = {
                                Hub.saveToDevice(ctx, selected.map { File(it) })
                                selected.clear()
                            }) { Text("Save") }
                            TextButton(onClick = {
                                val targets = selected.map { File(it) }
                                val originals = targets.filter { Store.isOriginal(it) }
                                if (originals.isNotEmpty()) {
                                    Hub.say(
                                        "✘ Originals cannot be deleted: " +
                                            originals.joinToString { it.name },
                                    )
                                } else if (targets.isNotEmpty()) {
                                    pendingDelete = targets
                                }
                            }) { Text("Delete") }
                        }
                    }
                }
                if (files.isEmpty()) {
                    Text(
                        "Nothing here yet. Share a file or link to Hub from any app, or tap + in the Inbox tab.",
                        modifier = Modifier.padding(16.dp),
                    )
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(files, key = { it.absolutePath }) { f ->
                        FileRow(
                            name = Store.rel(folders[tab], f),
                            size = f.length(),
                            checked = f.absolutePath in selected,
                            onCheck = { c ->
                                if (c) selected.add(f.absolutePath) else selected.remove(f.absolutePath)
                            },
                            onOpen = {
                                if (Hub.isEditable(f)) viewing = f else Hub.open(ctx, f)
                            },
                        )
                    }
                }
            }
            StatusPanel()
        }
    }

    val v = viewing
    if (v != null) {
        Dialog(
            onDismissRequest = { viewing = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(Modifier.fillMaxSize()) {
                Editor(v, onClose = { viewing = null })
            }
        }
    }

    val deleting = pendingDelete
    if (deleting != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete derived files?") },
            text = {
                Text("${deleting.size} file(s) will be deleted. Originals are not affected.")
            },
            confirmButton = {
                TextButton(onClick = {
                    var deleted = 0
                    for (f in deleting) if (f.delete()) deleted++
                    selected.clear()
                    pendingDelete = null
                    Hub.say("Deleted $deleted file(s)")
                    Hub.bump()
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
fun FileRow(name: String, size: Long, checked: Boolean, onCheck: (Boolean) -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onOpen() }.padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheck)
        Column(Modifier.weight(1f)) {
            Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(formatSize(size), style = MaterialTheme.typography.bodySmall)
        }
    }
}

fun formatSize(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> (b / 1024).toString() + " KB"
    else -> (b / (1024 * 1024)).toString() + " MB"
}

@Composable
fun Editor(f: File, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var file by remember(f) { mutableStateOf(f) }
    var text by remember(file) {
        mutableStateOf(try { file.readText() } catch (e: Exception) { "" })
    }
    val original = Store.isOriginal(file)
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(file.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!original) {
                TextButton(onClick = {
                    Store.writeTextAtomic(file, text)
                    Hub.say("✓ Saved " + file.name)
                    Hub.bump()
                }) { Text("Save") }
            }
            TextButton(onClick = { Hub.copy(ctx, text) }) { Text("Copy") }
            TextButton(onClick = onClose) { Text("Close") }
        }
        if (original) {
            Text(
                "Original file - read-only. Editing creates a separate copy in AI/Prepared.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            TextButton(onClick = {
                try {
                    val copy = Store.derivedCopy(file)
                    file = copy
                    text = try { copy.readText() } catch (e: Exception) { "" }
                    Hub.say("✓ Created editable copy: " + copy.name)
                    Hub.bump()
                } catch (e: Throwable) {
                    Hub.say("✘ Could not create copy: " + (e.message ?: e.javaClass.simpleName))
                }
            }) { Text("Create editable copy") }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun SettingsPane() {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf(Prefs.apiKey) }
    var model by remember { mutableStateOf(Prefs.model) }
    var prompt by remember { mutableStateOf(Prefs.prompt) }
    var auto by remember { mutableStateOf(Prefs.autoSend) }
    Column(
        Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = key,
            onValueChange = {
                key = it
                Prefs.apiKey = it
            },
            label = { Text("OpenRouter API key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = model,
            onValueChange = {
                model = it
                Prefs.model = it
            },
            label = { Text("Model id (e.g. openrouter/auto)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = prompt,
            onValueChange = {
                prompt = it
                Prefs.prompt = it
            },
            label = { Text("Default instruction sent with your files") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = auto,
                onCheckedChange = {
                    auto = it
                    Prefs.autoSend = it
                },
            )
            Spacer(Modifier.width(12.dp))
            Text("Auto-send shared files to AI")
        }
        Text(
            "Off by default. When on, files you share are sent to OpenRouter immediately (about 200 KB of text at most).",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = {
            Hub.job(ctx, "yt-dlp update") {
                Hub.say("yt-dlp: " + Downloader.update(ctx.applicationContext))
            }
        }) { Text("Update yt-dlp (if downloads fail)") }
    }
}

@Composable
fun ShareScreen(url: String?, imported: List<File>, onOpen: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Hub", style = MaterialTheme.typography.headlineMedium)
            if (url != null) {
                Text(url, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Button(onClick = { Hub.link(ctx, url, LinkMode.VIDEO) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Download video (mp4, up to 1080p)")
                }
                Button(onClick = { Hub.link(ctx, url, LinkMode.AUDIO) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Download audio (mp3)")
                }
                Button(onClick = { Hub.link(ctx, url, LinkMode.ARTICLE) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Save article as Markdown")
                }
                Button(onClick = { Hub.link(ctx, url, LinkMode.SAVE) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Just save the link")
                }
            } else if (imported.isNotEmpty()) {
                for (f in imported) Text("• " + f.name)
                Button(onClick = { Hub.ask(ctx, imported) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Ask AI now")
                }
                Button(onClick = { Hub.makeAiReady(ctx, imported) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Make AI-ready (Markdown)")
                }
            } else {
                Text("Saving...")
            }
            StatusPanel()
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onOpen) { Text("Open Hub") }
                TextButton(onClick = onClose) { Text("Close") }
            }
        }
    }
}
