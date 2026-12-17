package com.minimilo.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun GmailSettings(
    app: Milo,
    accessLabel: String,
    onAccess: () -> Unit,
    onSource: () -> Unit,
    onHome: () -> Unit
) {
    val gmail = app.gmail
    // Deliberately keep credentials out of saved-instance bundles and navigation history.
    var address by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var sound by remember { mutableStateOf(app.sound) }
    val main = Modifier.fillMaxWidth()
    val enabled = !gmail.busy
    val colors = darkColorScheme(primary = Color(MINT), onPrimary = Color(NIGHT),
        background = Color(NIGHT), surface = Color(CARD), onSurface = Color(TEXT),
        onSurfaceVariant = Color(SOFT), outline = Color(0xff646c8e))
    MaterialTheme(colorScheme = colors) {
        Column(Modifier.fillMaxSize().background(Color(NIGHT)).verticalScroll(rememberScrollState())
            .padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("MINI MILO   /   ONE PHONE", color = Color(MINT), style = MaterialTheme.typography.labelMedium)
            Text("Gmail Milo", color = Color(TEXT), style = MaterialTheme.typography.headlineLarge)
            Text("Double-tap Milo or tap the mic. Once you save your account, each dictation is emailed automatically to $MILO_EMAIL.",
                color = Color(SOFT))
            if (gmail.configured) {
                Button(onClick = onHome, modifier = main) { Text("Return to Milo") }
            }
            Card(modifier = main, colors = CardDefaults.cardColors(containerColor = Color(CARD))) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (gmail.configured) "Gmail account saved" else "Connect Gmail",
                        style = MaterialTheme.typography.titleLarge)
                    if (!gmail.configured) {
                        Text("Use a Google app password for Mini Milo. Never enter your normal password. Your details are encrypted on this phone.", color = Color(SOFT))
                        OutlinedTextField(address, { address = it }, modifier = main, enabled = enabled,
                            label = { Text("Gmail address") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                        OutlinedTextField(password, { password = it }, modifier = main, enabled = enabled,
                            label = { Text("16-character app password") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            visualTransformation = PasswordVisualTransformation())
                        Button(onClick = {
                            gmail.save(address, password)
                            password = ""
                        }, enabled = enabled && password.isNotBlank() && address.isNotBlank(), modifier = main) {
                            Text("Save and enable auto-send")
                        }
                    } else {
                        Text("A test sends “Hello Milo, can you hear me?” to $MILO_EMAIL.", color = Color(SOFT))
                        OutlinedButton(onClick = { gmail.send("Hello Milo, can you hear me?") },
                            modifier = main, enabled = enabled) { Text("Send test email") }
                        TextButton(onClick = { gmail.forget() }, enabled = enabled) { Text("Remove saved account") }
                    }
                    if (gmail.busy) LinearProgressIndicator(modifier = main)
                    if (gmail.status.isNotEmpty()) Text(gmail.status, color = Color(PEACH))
                }
            }
            Text("Spoken replies", style = MaterialTheme.typography.titleLarge, color = Color(TEXT))
            Text("Milo reads tagged Muse replies and falls back to the first line of a Gmail preview when the sender address is visible.",
                color = Color(SOFT))
            Text(accessLabel, color = Color(MINT), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onAccess, modifier = main) { Text("Notification access") }
            OutlinedButton(onClick = onSource, modifier = main) { Text("Choose Muse app") }
            Row(main, horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Sound and speech", color = Color(TEXT))
                Switch(checked = sound, onCheckedChange = {
                    sound = it
                    app.settings.edit().putBoolean("sound", it).apply()
                    if (!it) app.voice.clear()
                })
            }
            if (!gmail.configured) TextButton(onClick = onHome, modifier = main) { Text("Return to Milo") }
        }
    }
}
