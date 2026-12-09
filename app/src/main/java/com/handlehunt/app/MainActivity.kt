package com.handlehunt.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider

private val Teal = Color(0xFF55D6BE)
private val Base = Color(0xFF121617)
private val Panel = Color(0xFF1C2324)
private val Muted = Color(0xFFA7B4B5)
private val Scheme = darkColorScheme(
    primary = Teal, onPrimary = Color(0xFF062C25), background = Base, onBackground = Color.White,
    surface = Panel, onSurface = Color.White, surfaceVariant = Color(0xFF273131), onSurfaceVariant = Muted,
    outline = Color(0xFF526163)
)
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val model = ViewModelProvider(this)[SearchViewModel::class.java]
        setContent { MaterialTheme(colorScheme = Scheme) { HandleHunt(model) } }
    }
}

@Composable
private fun HandleHunt(model: SearchViewModel) {
    val state by model.state.collectAsState()
    var input by rememberSaveable { mutableStateOf("") }
    var all by rememberSaveable { mutableStateOf(false) }
    var authorized by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val found = remember(state.results) { state.results.filter { it.status == Status.FOUND } }
    val visible = remember(state.results, all) {
        if (all) state.results.filter { it.status == Status.FOUND } +
            state.results.filter { it.status != Status.FOUND } else found
    }
    val unknown = state.results.count { it.status == Status.UNKNOWN }
    fun start() {
        if (!authorized || state.running) return
        focus.clearFocus()
        model.search(input)
        authorized = false
    }
    fun open(result: CheckResult) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(result.url))) }
        catch (_: ActivityNotFoundException) { Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show() }
    }
    fun share() {
        if (found.isEmpty()) return
        val content = buildString {
            appendLine("HandleHunt — best-effort profile links; verify manually")
            found.forEach { appendLine("${it.site.name}: ${it.url}") }
        }
        try {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_TEXT, content)
            }, "Share found links"))
        } catch (_: ActivityNotFoundException) { Toast.makeText(context, "No sharing app available", Toast.LENGTH_SHORT).show() }
    }
    Scaffold(containerColor = Base) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(12.dp))
            Text("HandleHunt", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text("Public handle check · on-device", color = Muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(input, { input = it; authorized = false }, modifier = Modifier.weight(1f),
                    enabled = !state.running, label = { Text("Username") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { start() }))
                Button(onClick = { start() }, enabled = !state.running && authorized && input.isNotBlank()) {
                    Text("Search")
                }
            }
            if (!state.running) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = authorized, onCheckedChange = { authorized = it })
                    Text("This is my handle or I have permission to check it.", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (state.running || state.total > 0) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (state.total == 0) "Loading sites…" else "Checked ${state.results.size}/${state.total}" +
                        if (state.cancelled) " · cancelled" else "", style = MaterialTheme.typography.bodyMedium)
                    if (state.running) TextButton(onClick = model::cancel) { Text("Cancel") }
                }
                if (state.running && state.total == 0) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Teal)
                else LinearProgressIndicator(progress = { if (state.total == 0) 0f else state.results.size.toFloat()/state.total },
                    modifier = Modifier.fillMaxWidth(), color = Teal, trackColor = Panel)
                Spacer(Modifier.height(6.dp))
                Text("${found.size} found · $unknown couldn't verify", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Show all results", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = all, onCheckedChange = { all = it })
                TextButton(onClick = { share() }, enabled = found.isNotEmpty()) { Text("Share") }
            }
            HorizontalDivider(color = Color(0xFF303B3B))
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (visible.isEmpty()) item {
                    Text(when {
                        state.running -> "Checking public profile pages…"
                        state.total == 0 -> "Check a handle to see possible public profile matches."
                        found.isEmpty() -> "No confirmed matches in the completed checks."
                        else -> "No results."
                    }, color = Muted, modifier = Modifier.padding(10.dp))
                }
                items(visible, key = { it.site.name }) { result -> ResultCard(result, onOpen = { open(result) }) }
            }
            Text("Results are best-effort. A 'found' result means a page responded like a real profile — verify before trusting it.",
                style = MaterialTheme.typography.labelSmall, color = Muted,
                modifier = Modifier.padding(vertical = 8.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ResultCard(result: CheckResult, onOpen: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    Card(colors = CardDefaults.cardColors(containerColor = Panel),
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = {
            clipboard.setText(AnnotatedString(result.url))
            Toast.makeText(context, "URL copied", Toast.LENGTH_SHORT).show()
        })) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(result.site.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(result.status.label, color = if (result.status == Status.FOUND) Teal else Muted,
                    style = MaterialTheme.typography.labelMedium)
            }
            Text(result.url, color = Muted, style = MaterialTheme.typography.bodySmall)
            Text(result.reason, color = Muted, style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = onOpen, modifier = Modifier.align(Alignment.End)) { Text("Open") }
        }
    }
}
