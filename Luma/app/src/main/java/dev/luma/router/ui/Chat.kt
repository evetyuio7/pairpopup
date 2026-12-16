package dev.luma.router.ui

import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.*
import dev.luma.router.*
import dev.luma.router.data.*
import dev.luma.router.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@Composable fun ChatScreen(vm:RouterViewModel,s:Snapshot,c:Chat,go:(Int)->Unit) {
    val messages=vm.messages.collectAsLazyPagingItems()
    val pending by vm.waiting.collectAsStateWithLifecycle()
    val run by vm.r.dispatcher.running.collectAsStateWithLifecycle()
    val active=run!=0L && run==pending?.id
    val list=rememberLazyListState(c.position)
    var text by remember { mutableStateOf(c.draft) }
    var model by remember { mutableStateOf(false) }
    var task by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    val context=LocalContext.current
    val speech=remember { TextToSpeech(context.applicationContext){ status -> if(status==TextToSpeech.ERROR)vm.say("Speech output unavailable.") } }
    DisposableEffect(Unit) { onDispose { speech.stop();speech.shutdown() } }
    val speak:(String)->Unit={body ->
        speech.stop()
        body.chunked(3000).forEachIndexed { i,part ->
            if(speech.speak(part,TextToSpeech.QUEUE_ADD,null,"$i")==TextToSpeech.ERROR) vm.say("Speech engine unavailable.")
        }
    }
    fun change(value:String) {
        text=value
        vm.run { vm.store.draft(c.id,vm.r.vault.redact(value)) }
    }
    val voice=rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { change((text+" "+it).trimStart()) }
    }
    val file=rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let {
        vm.run {
            vm.r.attach(c.id,uri)
            val saved=vm.store.chat(c.id)?.draft.orEmpty()
            withContext(Dispatchers.Main){text=saved}
        }
    } }
    LaunchedEffect(c.id) {
        snapshotFlow { list.firstVisibleItemIndex }.distinctUntilChanged().collect {
            if(messages.itemCount>0) vm.store.position(c.id,it)
        }
    }
    LaunchedEffect(messages.itemCount,active) {
        if(messages.itemCount>0 && (active || list.firstVisibleItemIndex==0)) list.scrollToItem(0)
    }
    Column(Modifier.fillMaxSize().padding(horizontal=12.dp)) {
        Box(Modifier.weight(1f)) {
            if(messages.loadState.refresh is LoadState.Error) Button({messages.retry()}){Text("Retry loading chat")}
            else if(messages.itemCount==0 && messages.loadState.refresh is LoadState.Loading) CircularProgressIndicator()
            else if(messages.itemCount==0) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp),
                verticalArrangement=Arrangement.spacedBy(14.dp)) {
                Spacer(Modifier.height(14.dp))
                Label("LUMA    /    ${s.routes.size} ACTIVE MODELS")
                Text(if(s.routes.isEmpty())"Choose your first AI" else "What are we working on?",style=type.headlineLarge)
                Glass {
                    if(s.routes.isEmpty()) {
                        Title("Run a model on this phone")
                        Hint("Import a model in Providers, then connect it to a profile in Accounts. You can test switching immediately without downloading a model.")
                        Button({go(3)}){Text("Explore models")}
                        TextButton({go(2)}){Text("Connect a profile")}
                        TryLab(vm,go)
                    } else {
                        Title(s.main?.name.orEmpty())
                        Hint(if(s.prefs.flag("simOnly")) "Simulated replies only. Send two messages to test the 50% preset." else "Tap an answer’s label to inspect its route and handoff.")
                        TextButton({go(4)}){Text("Review routing")}
                    }
                }
            } else LazyColumn(state=list,reverseLayout=true,modifier=Modifier.fillMaxSize(),
                contentPadding=PaddingValues(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                items(messages.itemCount,key=messages.itemKey { it.id }) { i ->
                    messages[i]?.takeIf { it.chat==c.id }?.let { m ->
                        Message(vm,c,m,{change(it.text);vm.edit(c.id){chat -> chat.copy(attachment=m.image)}},speak,{speech.stop()})
                    }
                }
            }
        }
        val queued=pending
        if(queued!=null && !active) {
            val reset=s.routes.map { if(it.blockedUntil>System.currentTimeMillis()) it.blockedUntil else it.reset }.minOrNull()
            Hint("Queued · ${queued.note}  "+(reset?.let { "Reset: ${whenText(it)}" } ?: ""))
            Strip {
                TextButton({vm.r.dispatcher.kick()}){Text("Retry")}
                TextButton({vm.run {
                    vm.store.message(queued.id)?.takeIf { it.state=="queued" }?.let { vm.store.update(it.copy(state="stopped",note="Removed from queue")) }
                }}){Text("Cancel queued")}
                TextButton({go(5)}){Text("Reset alerts")}
            }
        }
        val route=s.routes.firstOrNull { it.id==c.pin } ?: s.main
        Strip {
            Tag(route?.let { it.name.substringAfter(" · ").replace("Account ","A") } ?: "Auto",c.pin.isNotEmpty()){model=true}
            Tag(c.task,c.task!="General"){task=true}
            Tag(s.prefs.mode(s.routes).label){go(4)}
            Tag("Continue with another AI"){manual=true}
        }
        s.main?.let { MeterBar(it.percent,it.threshold) }
        if(c.attachment.isNotEmpty()) TextButton({vm.edit(c.id){it.copy(attachment="")}}){Text("Image attached · Remove")}
        if(c.packet.isNotBlank()) TextButton({vm.edit(c.id){it.copy(packet="",pin="")}}){Text("Handoff ready · Clear")}
        if(s.prefs.flag("counts")) Hint("${text.length} characters · ${UsageTracker.estimate(text)} estimated tokens")
        Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
            Action(Icons.Rounded.AttachFile,"Attach text or image"){ file.launch(arrayOf("text/*","application/json","image/*")) }
            OutlinedTextField(text,{change(it)},Modifier.weight(1f),placeholder={Text("Message")},maxLines=4,shape=RoundedCornerShape(20.dp))
            Action(Icons.Rounded.Mic,"Voice input"){
                runCatching {voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true))}.onFailure {vm.say("Install a speech recognition service to dictate.")}
            }
            FilledIconButton({
                if(active) vm.r.dispatcher.stop()
                else {
                    val sent=text
                    vm.run {
                        vm.r.dispatcher.enqueue(c.id,sent)
                        withContext(Dispatchers.Main) { if(text==sent) text="" }
                    }
                }
            },enabled=active || (queued==null && (text.isNotBlank() || c.attachment.isNotEmpty())),modifier=Modifier.size(48.dp)) {
                if(active) Icon(Icons.Rounded.Stop,"Stop generating") else Icon(Icons.AutoMirrored.Rounded.Send,"Send")
            }
        }
    }
    if(model) Modal("Model for next message",{model=false}) {
        TextButton({vm.edit(c.id){it.copy(pin="")};model=false}) {Text("Use automatic routing")}
        ModelRows(s.routes,c.pin) { choice ->
            vm.edit(c.id){it.copy(pin=choice.id)}
            if(choice.percent>=choice.threshold) vm.say("This choice is above its threshold.")
            model=false
        }
    }
    if(task) Modal("Conversation task",{task=false}) {
        tasks.forEach { t->Tag(t,t==c.task){vm.edit(c.id){it.copy(task=t)};task=false} }
        if(!s.prefs.flag("tasks")) Hint("Enable task routing under Routing to change model preferences.")
    }
    if(manual) HandoffDialog(vm,s,c,false){manual=false}
}

@Composable fun HandoffDialog(vm:RouterViewModel,s:Snapshot,c:Chat,fork:Boolean,close:()->Unit) {
    var target by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("Preparing context…") }
    LaunchedEffect(c.id) {
        try {
            draft=withContext(Dispatchers.IO){vm.r.dispatcher.preview(c)}
            state=""
        } catch(e:Exception) { state="Could not build context. Check facts and summary budget." }
    }
    Modal(if(fork)"Branch conversation" else "Continue with another AI",close) {
        if(state.isNotBlank()) Hint(state)
        Field("Editable handoff",draft,10){draft=it}
        Hint("Review key details. Your next message will include this context. The original chat remains unchanged when branching.")
        ModelRows(s.routes,target){target=it.id}
        Button({
            vm.run {
                val safe=vm.r.vault.redact(draft)
                if(fork) vm.open(vm.r.fork(c.id,target,safe))
                else vm.r.edit(c.id){it.copy(pin=target,packet=safe)}
            }
            close()
        },enabled=target.isNotBlank() && draft.isNotBlank() && draft.length<=s.prefs.budget*4) { Text(if(fork)"Create branch" else "Use for next message") }
    }
}

@Composable fun ChatMenu(vm:RouterViewModel,s:Snapshot,c:Chat,close:()->Unit) {
    var handoff by remember {mutableStateOf<Boolean?>(null)}
    var facts by remember {mutableStateOf(c.facts)}
    var title by remember {mutableStateOf(c.title)}
    var tag by remember {mutableStateOf(c.tag)}
    var delete by remember {mutableStateOf(false)}
    val md=rememberLauncherForActivityResult(CreateDocument("text/markdown")) { uri ->uri?.let {vm.background {vm.r.export(it,c.id,true);vm.say("Markdown exported.")}}}
    val txt=rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->uri?.let {vm.background {vm.r.export(it,c.id,false);vm.say("Text exported.")}}}
    if(handoff!=null) HandoffDialog(vm,s,c,handoff==true,close)
    else if(delete) Confirm("Delete conversation?","All messages, handoffs and routing history in this chat will be deleted.",close) {
        vm.run {vm.r.delete(c.id);vm.open(vm.store.latest()!!)}
    }
    else Modal("Conversation",close) {
        Button({handoff=false}){Text("Continue with another AI")}
        OutlinedButton({handoff=true}){Text("Fork conversation")}
        Field("Title",title){title=it}
        Field("Tag",tag){tag=it}
        Field("Pinned facts for this chat",facts,6){facts=it.take(300)}
        Button({vm.run {
            val safe=vm.r.vault.redact(facts)
            vm.r.edit(c.id) {it.copy(title=title.ifBlank {"New chat"},tag=tag,facts=safe)}
        };close()}){Text("Save changes")}
        Toggle("Pinned",c.pinned){on->vm.edit(c.id){it.copy(pinned=on)}}
        Toggle("Archived",c.archived){on->vm.edit(c.id){it.copy(archived=on)}}
        Strip { TextButton({md.launch("Luma-chat.md")}){Text("Markdown")};TextButton({txt.launch("Luma-chat.txt")}){Text("Plain text")} }
        TextButton({delete=true}){Text("Delete chat",color=colors.error)}
    }
}
@Composable fun History(vm:RouterViewModel,close:()->Unit) {
    val chats by vm.chats.collectAsStateWithLifecycle()
    val term by vm.query.collectAsStateWithLifecycle()
    var archived by remember {mutableStateOf(false)}
    Modal("Conversations",close) {
        Field("Search messages, titles and tags",term){vm.query.value=it}
        Toggle("Show archived",archived){archived=it}
        Button({vm.select();close()}){Text("New conversation")}
        val filtered=chats.filter {it.archived==archived}
        if(filtered.isEmpty()) Hint("No matching conversations.")
        filtered.forEach { chat -> Glass(Modifier.clickable {vm.select(chat.id);close()}) {
            Title((if(chat.pinned)"★ " else "")+chat.title)
            Hint(chat.tag+"  "+whenText(chat.updated))
        } }
    }
}
