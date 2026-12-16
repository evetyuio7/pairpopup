package dev.luma.router.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.luma.router.*

val pages=listOf("Chat","Dashboard","Accounts","Providers","Routing","Settings")
private val symbols=listOf(Icons.AutoMirrored.Rounded.Chat,Icons.Rounded.DonutLarge,Icons.Rounded.People,
    Icons.Rounded.Hub,Icons.Rounded.Route,Icons.Rounded.Tune)
@Composable fun Root(vm:RouterViewModel=viewModel()) {
    val data by vm.snapshot.collectAsStateWithLifecycle()
    val failure by vm.error.collectAsStateWithLifecycle()
    val prefs=data?.prefs
    val dark=prefs?.get("theme")!="Light"
    val scheme=if(Build.VERSION.SDK_INT>=31 && prefs?.flag("dynamic")==true) {
        if(dark) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
    } else if(dark) night else day
    MaterialTheme(colorScheme=scheme) {
        Surface(Modifier.fillMaxSize(),color=scheme.background) {
            val snap=data
            when {
                failure.isNotBlank() -> Box(Modifier.padding(30.dp),contentAlignment=Alignment.Center) { Text(failure) }
                snap==null -> Box(contentAlignment=Alignment.Center) { CircularProgressIndicator() }
                !snap.prefs.flag("intro") -> Intro(vm)
                else -> Workspace(vm,snap)
            }
        }
    }
}
@Composable fun Intro(vm:RouterViewModel) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val copy=listOf(
        "Two spaces, one chat" to "Give each account a name and colour. Keep up to two local profiles. An email label does not sign you in to a provider.",
        "Choose your engines" to "Import a trusted on-device model, connect your own private server or try the simulator. Consumer subscriptions do not provide automatic API access.",
        "Save some for later" to "Set a Pro example budget of two requests and a 50% switch point. After one reply, the next request goes to your backup.",
        "Set a main AI" to "In Routing, pick your first choice and drag the rest into order. A one-message selection overrides that order.",
        "Keep the thread" to "When models change, a short summary travels with your task. Review it by tapping a reply label. Pin the facts that matter. Summaries can miss details."
    )
    Column(Modifier.safeDrawingPadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(26.dp),
        verticalArrangement=Arrangement.spacedBy(22.dp)) {
        Spread { Label("LUMA    /    ${page+1} OF 5"); TextButton({vm.set("intro",true)}){Text("Skip")} }
        Box(Modifier.fillMaxWidth().height(220.dp).background(Brush.radialGradient(listOf(colors.primary.copy(alpha=.22f),Color.Transparent))),
            contentAlignment=Alignment.Center) {
            Icon(symbols[listOf(2,3,1,4,0)[page]],null,Modifier.size(96.dp),tint=colors.primary)
        }
        Text(copy[page].first,style=type.headlineLarge,fontWeight=FontWeight.Bold)
        Text(copy[page].second,style=type.bodyLarge)
        LinearProgressIndicator(progress={ (page+1)/5f },modifier=Modifier.fillMaxWidth())
        Button({if(page<4) page++ else vm.set("intro",true)},Modifier.fillMaxWidth().height(54.dp)) {
            Text(if(page<4)"Next" else "Open Luma")
        }
        if(page>0) TextButton({page--}){Text("Back")}
    }
}
@Composable fun Workspace(vm:RouterViewModel,s:Snapshot) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val online by vm.r.online.collectAsStateWithLifecycle()
    val chat by vm.chat.collectAsStateWithLifecycle()
    val wide=LocalConfiguration.current.screenWidthDp>=760
    val snack=remember { SnackbarHostState() }
    var history by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val go:(Int)->Unit={ tab=it }
    LaunchedEffect(Unit) { vm.notices.collect { snack.showSnackbar(it) } }
    BackHandler(tab!=0) { tab=0 }
    Row(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(colors.primary.copy(alpha=.09f),Color.Transparent,
        colors.secondary.copy(alpha=.08f)))).safeDrawingPadding().imePadding()) {
        if(wide) NavigationRail(containerColor=Color.Transparent) {
            pages.forEachIndexed { i,name -> NavigationRailItem(tab==i,{tab=i},{Icon(symbols[i],name)},label={Text(name)}) }
        }
        Scaffold(Modifier.weight(1f),containerColor=Color.Transparent,contentWindowInsets=WindowInsets(0),
            snackbarHost={SnackbarHost(snack)},topBar={
                Row(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
                    if(tab==0) Action(Icons.Rounded.History,"Conversations"){history=true}
                    else Icon(symbols[tab],null,Modifier.padding(10.dp),tint=colors.primary)
                    Column(Modifier.weight(1f)) {
                        Text(if(tab==0) chat?.title ?: "Luma" else pages[tab],style=type.titleLarge,
                            fontWeight=FontWeight.Bold,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Hint("LUMA   /   "+(if(s.prefs.flag("simOnly"))"Simulator" else if(online)"Connected" else "Offline · local ready"))
                    }
                    if(tab==0) {
                        Action(Icons.Rounded.Add,"New chat"){vm.select()}
                        Action(Icons.Rounded.MoreVert,"Conversation actions"){menu=true}
                    } else Hint("v${BuildConfig.VERSION_NAME}")
                }
            }, bottomBar={
                if(!wide) NavigationBar(containerColor=colors.surface.copy(alpha=.85f),windowInsets=WindowInsets(0)) {
                    pages.forEachIndexed { i,name ->
                        NavigationBarItem(tab==i,{tab=i},{Icon(symbols[i],name,Modifier.size(23.dp))},
                            label={ Text(name,fontSize=11.sp,maxLines=1) },alwaysShowLabel=false)
                    }
                }
            }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding),contentAlignment=Alignment.TopCenter) {
                Crossfade(tab,Modifier.widthIn(max=850.dp).fillMaxSize(),label="Screen") { page ->
                    when(page) {
                        0 -> chat?.let { c -> key(c.id) { ChatScreen(vm,s,c,go) } } ?: CircularProgressIndicator()
                        1 -> Dashboard(vm,s,go)
                        2 -> Accounts(vm,s,go)
                        3 -> Providers(vm,s)
                        4 -> Routing(vm,s,go)
                        5 -> SettingsPage(vm,s)
                    }
                }
            }
        }
    }
    if(history) History(vm){history=false}
    if(menu) chat?.let { ChatMenu(vm,s,it){menu=false} }
}
@Composable fun Screen(content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=10.dp),
        verticalArrangement=Arrangement.spacedBy(14.dp),content=content)
}
@Composable fun TryLab(vm:RouterViewModel,go:(Int)->Unit) {
    var ask by remember { mutableStateOf(false) }
    OutlinedButton({ask=true}){Text("Try the simulator")}
    if(ask) Confirm("Run a free routing test?","This sets up two simulator slots, resets their test budgets and selects a 50% switch point. Real routes stay separate.",{ask=false}) {
        vm.run { vm.r.simulator() }
        go(0)
    }
}
