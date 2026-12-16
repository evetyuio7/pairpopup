package dev.luma.router.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.luma.router.*
import dev.luma.router.data.*
import dev.luma.router.domain.*
import dev.luma.router.providers.Catalog
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable fun Dashboard(vm:RouterViewModel,s:Snapshot,go:(Int)->Unit) {
    val switches by vm.switches.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while(true) { delay(5000);now=System.currentTimeMillis() } }
    Screen {
        Glass {
            Label("LOCAL REQUEST BUDGET")
            val remaining=s.links.filter { l -> s.routes.any { it.connection==l.id } }.sumOf { (it.cap-it.used).coerceAtLeast(0) }
            Text("$remaining remaining",style=type.headlineMedium)
            Hint("Based on your request caps. These are not subscription balances. Failed attempts count toward the local budget.")
            if(s.routes.isEmpty()) TryLab(vm,go)
            else TextButton({go(4)}) { Text("Adjust switch points") }
        }
        if(s.links.isEmpty()) Button({go(2)}) {Text("Add a connection")}
        s.links.forEach { l ->
            Glass {
                Label("ACCOUNT ${l.slot}    /    ${l.plan.uppercase()}")
                Title(Catalog[l.provider].name)
                UsageSummary(l)
                val route=s.all.firstOrNull { it.connection==l.id }
                Text(route?.status(now) ?: "No enabled models")
                if(l.blocked>now) Hint("Retry · ${whenText(l.blocked)}")
                if(l.lastFailure>0) Hint("Last failure · ${whenText(l.lastFailure)}")
                Hint("${l.window} reset · ${whenText(l.resetAt())}")
                val minutes=if(l.used==0) null else (now-l.start).coerceAtLeast(0)/60000.0/l.used*(l.cap-l.used).coerceAtLeast(0)
                Hint(if(minutes==null)"Runtime estimate needs one request." else "Estimated runtime at this pace · ${minutes.toLong()} min")
                Hint("${l.input} in / ${l.output} out · tokens ${if(l.estimates)"estimated" else "reported"}\n${l.chars} characters · ${l.images} images")
                if(l.headers.isNotBlank()) Hint(l.headers)
                TextButton({vm.run {
                    vm.store.link(l.id)?.let { vm.store.save(it.fresh(System.currentTimeMillis())) }
                    vm.r.dispatcher.kick()
                }}) { Text("Reset local counter") }
            }
        }
        Title("Recent switches")
        if(switches.isEmpty()) Hint("Changes appear here when a different model takes over.")
        switches.forEach { Glass { Hint(whenText(it.time)); Text(it.divider);TextButton({vm.select(it.chat);go(0)}){Text("Open chat")} } }
    }
}

@Composable fun Threshold(value:String,onChange:(String)->Unit) {
    Field("Switch at · 10–100%",value){onChange(it.filter(Char::isDigit).take(3))}
    Slider((value.toFloatOrNull() ?: 10f).coerceIn(10f,100f),{onChange(it.roundToInt().toString())},valueRange=10f..100f)
}
@Composable fun Routing(vm:RouterViewModel,s:Snapshot,go:(Int)->Unit) {
    val prefs=s.prefs
    var picker by remember { mutableStateOf(false) }
    var task by remember { mutableStateOf("Coding") }
    val mode=prefs.mode(s.routes)
    var ordered by remember(s.routes.map { it.id }) { mutableStateOf(s.routes.map { it.id }) }
    Screen {
        Glass {
            Label("MAIN AI")
            Title(s.main?.name ?: "Choose a starting model")
            if(s.routes.isEmpty()) {
                TextButton({go(2)}) { Text("Open accounts") };TryLab(vm,go)
            } else Button({picker=true}){Text("Choose main AI")}
            OptionsRow("Routing mode",Mode.entries.map { it.label },mode.label) { name ->
                vm.set("mode",Mode.entries.first { it.label==name }.name)
            }
            Hint(mode.help)
            Toggle("Use reserved capacity after all thresholds",prefs.flag("overflow")){vm.set("overflow",it)}
            Toggle("Simulator only",prefs.flag("simOnly")){vm.set("simOnly",it)}
            if(prefs.flag("simOnly")) {
                OptionsRow("Next simulated response",listOf("Normal","429","partial","offline"),prefs["fault"].ifBlank { "Normal" }) {
                    vm.set("fault",if(it=="Normal")"" else it)
                }
            }
        }
        Title("Priority")
        Hint("Hold the handle and drag. Main and task choices come first. Speed, cost and runtime modes rank backups using your model settings.")
        fun move(i:Int,j:Int) {
            if(j !in ordered.indices || i==j) return
            ordered=ordered.toMutableList().apply { add(j,removeAt(i)) }
            vm.order("order",ordered)
        }
        ordered.forEachIndexed { i,id ->
            val route=s.routes.find { it.id==id } ?: return@forEachIndexed
            var height by remember { mutableIntStateOf(1) }
            Spread {
                Icon(Icons.Rounded.DragHandle,"Drag ${route.name}",Modifier.size(48.dp).pointerInput(ordered) {
                    var distance=0f
                    detectDragGesturesAfterLongPress(onDragStart={distance=0f},onDragEnd={
                        move(i,(i+(distance/height).roundToInt()).coerceIn(0,ordered.lastIndex))
                    }) { change,delta -> change.consume();distance+=delta.y }
                }.padding(10.dp))
                Column(Modifier.weight(1f).onSizeChanged {height=it.height.coerceAtLeast(52)}) {
                    Text("${i+1}. ${route.name}",style=type.titleSmall)
                    Hint("${route.percent}% / ${route.threshold}% · ${route.status(System.currentTimeMillis())}")
                }
                Action(Icons.Rounded.KeyboardArrowUp,"Higher priority",i>0){move(i,i-1)}
                Action(Icons.Rounded.KeyboardArrowDown,"Lower priority",i<ordered.lastIndex){move(i,i+1)}
            }
        }
        Glass {
            Toggle("Task routing",prefs.flag("tasks")) {vm.set("tasks",it)}
            if(prefs.flag("tasks")) {
                OptionsRow("Task",tasks,task){task=it}
                val key="task.$task"
                val selected=prefs.order(key)
                Hint("Tap in preferred order. Tap again to remove. Unlisted models remain backups.")
                s.routes.forEach { route ->
                    val pos=selected.indexOf(route.id)
                    Tag((if(pos>=0)"${pos+1} · " else "")+route.name,pos>=0) {
                        vm.order(key,if(pos>=0) selected-route.id else selected+route.id)
                    }
                }
            }
        }
        Title("Switch points")
        Strip {
            listOf("Preserve Pro","Balanced","Max quality","Use everything").forEach { preset ->
                Tag(preset) {
                    val best=s.routes.maxByOrNull { it.quality }?.connection
                    s.links.forEach { vm.threshold(it.id,UsageTracker.preset(preset,it.plan,it.id==best)) }
                    vm.say("$preset applied. Adjust any slider to customise.")
                }
            }
        }
        s.links.forEach { l ->
            Glass {
                Title("${Catalog[l.provider].name} · Account ${l.slot}")
                UsageSummary(l)
                var percent by remember(l.id,l.threshold) {mutableStateOf(l.threshold.toString())}
                Threshold(percent){percent=it}
                Button({vm.threshold(l.id,percent.toInt())},enabled=(percent.toIntOrNull() ?: 0) in 10..100 && percent!=l.threshold.toString()){Text("Apply threshold")}
            }
        }
    }
    if(picker) Modal("Main AI",{picker=false}) {
        ModelRows(s.routes,s.main?.id.orEmpty()){vm.set("main",it.id);picker=false}
    }
}
