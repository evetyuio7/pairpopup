package dev.luma.router.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.luma.router.*
import dev.luma.router.data.*
import dev.luma.router.domain.*
import dev.luma.router.providers.*
import java.util.UUID

@Composable fun Avatar(text:String,tint:Color) {
    Box(Modifier.size(42.dp).background(tint,CircleShape),contentAlignment=Alignment.Center) {
        Text(text.take(1).uppercase(),color=Color(0xff101624),style=type.titleMedium)
    }
}
@Composable fun Accounts(vm:RouterViewModel,s:Snapshot,go:(Int)->Unit) {
    var editing by remember { mutableStateOf<Slot?>(null) }
    var removing by remember { mutableStateOf<Slot?>(null) }
    var connection by remember { mutableStateOf<Link?>(null) }
    var disconnect by remember { mutableStateOf<Link?>(null) }
    var full by remember { mutableStateOf(false) }
    Screen {
        Spread {
            Label("${s.slots.size} / 2 PROFILES")
            OutlinedButton({
                val n=Slots.free(s.slots.map { it.number })
                if(n==null) full=true else editing=Slot(n,"Account $n",color=n-1)
            }) { Text("Add account") }
        }
        Hint("Profiles label your own models and server connections. Plan labels are for budgeting only.")
        for(n in 1..2) {
            val slot=s.slots.find { it.number==n }
            Glass(accent=palette[slot?.color ?: n-1]) {
                if(slot==null) {
                    Label("ACCOUNT $n")
                    Title("Available slot")
                    Hint("Add a local profile to manage its own connections.")
                    if(n==Slots.free(s.slots.map { it.number })) Button({editing=Slot(n,"Account $n",color=n-1)}){Text("Set up account $n")}
                } else {
                    Spread {
                        Avatar(slot.label,palette[slot.color])
                        Column(Modifier.weight(1f).padding(start=12.dp)) {
                            Label("ACCOUNT $n");Title(slot.label); if(slot.email.isNotBlank()) Hint(slot.email)
                        }
                        Action(Icons.Rounded.Edit,"Edit account $n"){editing=slot}
                        Action(Icons.Rounded.DeleteOutline,"Delete account $n"){removing=slot}
                    }
                    Catalog.all.forEach { p ->
                        val l=s.links.find { it.slot==n && it.provider==p.id }
                        HorizontalDivider(color=colors.outline.copy(alpha=.25f))
                        Spread {
                            Column(Modifier.weight(1f)) {
                                Text(p.name,style=type.titleSmall)
                                Hint(when {
                                    !p.active -> "Catalog only · hosted access unavailable"
                                    l==null -> "Disconnected"
                                    else -> "${l.plan} · "+(l.problem.ifBlank { if(l.verified)"Verified" else "Configured · untested" })
                                })
                            }
                            if(p.active) TextButton({
                                if(s.models.none { it.provider==p.id && it.enabled }) {
                                    vm.say("Add an enabled model first.");go(3)
                                } else connection=l ?: Link("$n:${p.id}",n,p.id)
                            }) { Text(if(l==null)"Connect" else "Edit") }
                        }
                        if(l!=null) {
                            UsageSummary(l)
                            Strip {
                                TextButton({vm.background {
                                    val model=s.models.firstOrNull { it.provider==p.id && it.enabled } ?: throw Rejected("Enable a model first.")
                                    if(l.blocked>System.currentTimeMillis() && l.blocked!=Long.MAX_VALUE) throw Rejected("Still cooling down.")
                                    vm.say("Testing ${model.name}…")
                                    vm.r.adapter(l).test(model)
                                    vm.store.link(l.id)?.let { vm.store.save(it.copy(verified=true,blocked=0,problem="",failures=0)) }
                                    vm.say("Verified ${model.name}")
                                }}){ Text("Test connection") }
                                TextButton({disconnect=l}){ Text("Disconnect",color=colors.error) }
                            }
                        }
                    }
                }
            }
        }
        TryLab(vm,go)
    }
    if(full) Modal("Account limit",{full=false}){Text(Slots.full)}
    editing?.let { slot ->
        var name by remember { mutableStateOf(slot.label) }
        var email by remember { mutableStateOf(slot.email) }
        var color by remember { mutableIntStateOf(slot.color) }
        Modal("Account ${slot.number}",{editing=null}) {
            Field("Name",name){name=it.take(45)}
            Field("Email label · optional",email){email=it.take(180)}
            OptionsRow("Avatar",listOf("Mint","Iris","Gold","Sky"),listOf("Mint","Iris","Gold","Sky")[color]) {
                color=listOf("Mint","Iris","Gold","Sky").indexOf(it)
            }
            Button({
                vm.run {
                    if(s.slots.none { it.number==slot.number }) vm.r.addSlot(name,email,color)
                    else vm.store.save(slot.copy(label=name,email=email,color=color))
                }
                editing=null
            },enabled=name.isNotBlank() && (email.isBlank() || android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches())) { Text("Save profile") }
        }
    }
    removing?.let { a -> Confirm("Delete ${a.label}?","This removes its connections, credentials and usage records. Chats remain on this device.",{removing=null}) {
        vm.run { vm.r.deleteSlot(a.number) }
    } }
    disconnect?.let { l -> Confirm("Disconnect provider?","The saved key and its local counters will be erased.",{disconnect=null}) {
        vm.run { vm.r.disconnect(l.id) }
    } }
    connection?.let { l -> LinkEditor(vm,l){connection=null} }
}
@Composable fun UsageSummary(l:Link) {
    val percent=(l.used*100L/l.cap).coerceAtMost(100).toInt()
    MeterBar(percent,l.threshold)
    Hint("$percent% · ${l.used}/${l.cap} local requests · switch at ${l.threshold}%")
}
@Composable fun LinkEditor(vm:RouterViewModel,l:Link,close:()->Unit) {
    var url by remember { mutableStateOf(l.endpoint) }
    var secret by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf(l.plan) }
    var cap by remember { mutableStateOf(l.cap.toString()) }
    var window by remember { mutableStateOf(l.window.name) }
    var threshold by remember { mutableStateOf(l.threshold.toString()) }
    Modal(Catalog[l.provider].name,close) {
        if(l.provider=="lan") {
            Hint("Only a trusted self-hosted model. Use a private IP with a valid HTTPS certificate and /v1. Never paste a cloud provider key.")
            Field("Private HTTPS base URL",url){url=it}
            OutlinedTextField(secret,{secret=it},label={Text("Server token · blank keeps current")},
                visualTransformation=PasswordVisualTransformation(),singleLine=true)
        }
        OptionsRow("Plan label",plans,plan){plan=it}
        Field("Local requests per window",cap){cap=it.filter(Char::isDigit).take(6)}
        OptionsRow("Usage window",Window.entries.map { it.name },window){window=it}
        Threshold(threshold){threshold=it}
        Button({
            val token=secret.takeIf { it.isNotBlank() }
            vm.run {
                vm.r.connect(l.copy(plan=plan,window=Window.valueOf(window),cap=cap.toInt(),threshold=threshold.toInt(),endpoint=url),token)
                vm.set("simOnly",l.provider=="lab")
                vm.say("Connection saved. Use Test connection to verify.")
            }
            secret=""; close()
        },enabled=(cap.toIntOrNull() ?: 0)>0 && (threshold.toIntOrNull() ?: 0) in 10..100 &&
            (l.provider!="lan" || runCatching { PrivateServer.endpoint(url) }.isSuccess)) { Text("Save connection") }
    }
}

@Composable fun Providers(vm:RouterViewModel,s:Snapshot) {
    var editor by remember { mutableStateOf<Model?>(null) }
    var removing by remember { mutableStateOf<Model?>(null) }
    val progress by vm.r.progress.collectAsStateWithLifecycle()
    val pick=rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let { vm.background { vm.r.importModel(it); vm.say("Model imported. Connect On device in Accounts.") } } }
    val browser=LocalUriHandler.current
    Screen {
        Label("MODEL LIBRARY")
        Hint("Capability labels are provider-level hints. Check each model’s documentation. Hosted entries are reference only in this edition because account, age and developer terms vary.")
        if(progress.isNotBlank()) { LinearProgressIndicator(Modifier.fillMaxWidth());Text(progress) }
        Catalog.all.forEach { p ->
            val models=s.models.filter { it.provider==p.id }
            Glass(accent=Color(p.color)) {
                Spread {
                    Avatar(p.icon,Color(p.color))
                    Column(Modifier.weight(1f).padding(start=12.dp)) { Title(p.name);Hint(p.method) }
                    if(p.docs.isNotBlank()) Action(Icons.Rounded.OpenInNew,"Documentation for ${p.name}") {
                        runCatching { browser.openUri(p.docs) }.onFailure { vm.say("No browser found.") }
                    }
                }
                Hint(listOfNotNull(if(p.streaming)"Streaming" else null,if(p.vision)"Vision" else null,
                    if(p.files)"Files" else null,if(p.tools)"Tools" else null).joinToString("  ·  "))
                if(p.id=="device") {
                    Hint("Only import trusted .litertlm files. The optional Qwen3 starter is about 614 MB and runs on the phone.")
                    Strip {
                        Button({pick.launch(arrayOf("*/*"))},enabled=progress.isEmpty()) { Text("Import model") }
                        TextButton({runCatching { browser.openUri("https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm") }.onFailure {vm.say("No browser found.")}}){Text("Get Qwen3")}
                    }
                }
                models.forEachIndexed { i,m ->
                    HorizontalDivider(color=colors.outline.copy(alpha=.25f))
                    Spread {
                        Text(m.name,Modifier.weight(1f),style=type.bodyMedium)
                        Switch(m.enabled,{vm.run { vm.store.save(m.copy(enabled=it)) }})
                    }
                    Strip {
                        Action(Icons.Rounded.Edit,"Edit model"){editor=m}
                        fun swap(j:Int) { vm.run {
                            models.toMutableList().apply { add(j,removeAt(i)) }.forEachIndexed { n,item -> vm.store.save(item.copy(rank=n)) }
                        } }
                        Action(Icons.Rounded.ArrowUpward,"Move up",i>0){swap(i-1)}
                        Action(Icons.Rounded.ArrowDownward,"Move down",i<models.lastIndex){swap(i+1)}
                        Action(Icons.Rounded.DeleteOutline,"Delete model"){removing=m}
                    }
                }
                if(p.id!="device") TextButton({editor=Model(UUID.randomUUID().toString(),p.id,"",models.size)}) {Text("Add model")}
                if(p.id=="lan") s.links.filter { it.provider=="lan" }.forEach { link ->
                    TextButton({vm.background {
                        val names=vm.r.adapter(link).listModels()
                        names.filter { n -> models.none { it.name==n } }.take(100).forEachIndexed { i,n ->
                            vm.store.save(Model(UUID.randomUUID().toString(),p.id,n,models.size+i))
                        }
                        vm.say("Server listed ${names.size} models.")
                    }}) { Text("Sync Account ${link.slot} models") }
                }
            }
        }
    }
    removing?.let { m -> Confirm("Delete ${m.name}?","This removes the model and any imported weights.",{removing=null}) {
        vm.run { vm.store.removeModel(m.id); if(m.file.isNotBlank()) java.io.File(vm.r.ctx.filesDir,m.file).delete() }
    } }
    editor?.let { m ->
        var name by remember { mutableStateOf(m.name) }
        var count by remember { mutableStateOf(m.context.toString()) }
        var q by remember { mutableIntStateOf(m.quality) }
        var speed by remember { mutableIntStateOf(m.speed) }
        var cost by remember { mutableIntStateOf(m.cost) }
        var vision by remember { mutableStateOf(m.vision) }
        Modal("Model settings",{editor=null}) {
            Field("Model name",name){name=it}
            Field("Context · tokens",count){count=it.filter(Char::isDigit).take(7)}
            val scale=(1..5).map { it.toString() }
            OptionsRow("Quality tier",scale,q.toString()){q=it.toInt()}
            OptionsRow("Speed tier",scale,speed.toString()){speed=it.toInt()}
            OptionsRow("Relative cost · 0 is free",listOf("0")+scale,cost.toString()){cost=it.toInt()}
            if(Catalog[m.provider].vision) Toggle("Vision model",vision){vision=it}
            Button({vm.run {vm.store.save(m.copy(name=name.trim(),context=count.toInt(),quality=q,speed=speed,cost=cost,vision=vision))};editor=null},
                enabled=name.isNotBlank() && (count.toIntOrNull() ?: 0) in 1024..2000000) {Text("Save model")}
        }
    }
}
