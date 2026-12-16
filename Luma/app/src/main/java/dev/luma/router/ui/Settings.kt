package dev.luma.router.ui

import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.*
import com.google.android.libraries.identity.googleid.*
import dev.luma.router.*
import dev.luma.router.data.*
import kotlinx.coroutines.launch

@Composable fun Alerts(vm:RouterViewModel,s:Snapshot) {
    val ask=rememberLauncherForActivityResult(RequestPermission()){allowed ->
        vm.set("notify",allowed)
        if(!allowed)vm.say("Notifications are off. You can enable them in Android settings.")
    }
    Toggle("Threshold, low capacity and reset alerts",s.prefs.flag("notify")) {
        if(it && Build.VERSION.SDK_INT>=33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else vm.set("notify",it)
    }
}
private suspend fun googleIdentity(context:Context):String {
    val option=GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_ID).build()
    val request=GetCredentialRequest.Builder().addCredentialOption(option).build()
    val credential=CredentialManager.create(context).getCredential(context,request).credential
    require(credential is CustomCredential && credential.type==GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
    // Local identity selection only. Never persist or forward the ID token.
    return GoogleIdTokenCredential.createFrom(credential.data).id
}
@Composable fun SettingsPage(vm:RouterViewModel,s:Snapshot) {
    val p=s.prefs
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var wipe by remember { mutableStateOf(false) }
    var privacy by remember { mutableStateOf(false) }
    val save=rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri->
        uri?.let { vm.background {vm.r.export(it,null,false);vm.say("Settings exported.")} }
    }
    Screen {
        Glass {
            Label("APP IDENTITY")
            Title(p["identity"].ifBlank { "Local profile" })
            Hint("This is a single-user device workspace. Signing out leaves chats on the phone. A Google identity does not connect any AI service.")
            if(BuildConfig.GOOGLE_ID.isBlank()) Hint("Google sign-in unavailable · this build has no registered OAuth client.")
            else if(p["identity"].isBlank()) Button({scope.launch {
                try { vm.set("identity",googleIdentity(ctx)) }
                catch(e:Exception){vm.say("Sign-in cancelled or Google client not configured for this signature.")}
            }}) {Text("Sign in with Google")}
            else TextButton({scope.launch {
                runCatching { CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest()) }
                vm.set("identity","")
            }}) { Text("Sign out") }
        }
        Glass {
            Label("EXPERIENCE")
            OptionsRow("Appearance",listOf("Dark","Light"),p["theme"].ifBlank { "Dark" }){vm.set("theme",it)}
            if(Build.VERSION.SDK_INT>=31) Toggle("Use device colours",p.flag("dynamic")){vm.set("dynamic",it)}
            Toggle("Show character and token estimates",p.flag("counts")){vm.set("counts",it)}
            Alerts(vm,s)
        }
        Glass {
            Label("HANDOFF")
            var budget by remember(p.budget){ mutableFloatStateOf(p.budget.toFloat()) }
            Text("${budget.toInt()} tokens · estimated budget")
            Slider(budget,{budget=it},valueRange=256f..4096f,steps=14,onValueChangeFinished={vm.set("budget",budget.toInt())})
            Toggle("Ask the outgoing on-device model to summarise",p.flag("summarize")){vm.set("summarize",it)}
            Hint("Uses one extra local request when available. The default extractive summary keeps recent lines. Both methods can miss context.")
            var facts by remember(p["facts"]){ mutableStateOf(p["facts"]) }
            Field("Always include · one fact per line",facts,7){facts=it.take(350)}
            Hint("Use Name: Kai for simple contradiction checks. Check the packet before important switches.")
            Button({vm.run {vm.r.prefs.put("facts",vm.r.vault.redact(facts));vm.say("Facts saved.")}}){Text("Save facts")}
        }
        Glass {
            Label("PRIVACY & DATA")
            TextButton({privacy=true}){Text("How your data is used")}
            TextButton({save.launch("Luma-settings.txt")}){Text("Export redacted settings")}
            TextButton({wipe=true}){Text("Wipe all credentials",color=colors.error)}
            TextButton({vm.set("intro",false)}){Text("Replay introduction")}
            Hint("Luma ${BuildConfig.VERSION_NAME} · Independent Android client. No analytics or crash reporting SDK.")
        }
    }
    if(wipe) Confirm("Wipe all credentials?","Removes private connections, encrypted tokens and the local Google identity. Provider-side permissions and chat history remain.",{wipe=false}) {
        vm.run {vm.r.wipe();vm.say("Local credentials removed.")}
    }
    if(privacy) Modal("Privacy",{privacy=false}) {
        Text("Use only accounts, servers and models you own or have permission to use. Luma creates no accounts and does not unlock paid plans or bypass service limits.")
        Text("Keys stay encrypted with Android Keystore. Chats, summaries, labels, drafts and local images use the Android app sandbox and are not separately encrypted. Do not put passwords in chat.")
        Text("On-device and simulated replies stay here. A private route sends your prompt, relevant history, pinned facts, attachments and handoff directly to your configured server, including automatic fallbacks. Connect only servers you trust.")
        Text("Voice input and speech output use Android services that may send data off the phone. Opening links and downloading models uses an external browser.")
        Text("Limits, model names, eligibility, plans and API access can change. Follow each provider’s terms. Usage percentages refer to local request budgets. Token counts and runtime can be estimates.")
        Text("Check exported text before sharing. Redaction removes saved keys and common credential patterns but cannot identify every secret.")
    }
}
