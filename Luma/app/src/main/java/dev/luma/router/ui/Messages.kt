package dev.luma.router.ui

import android.content.*
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import dev.luma.router.*
import dev.luma.router.data.*
import kotlinx.coroutines.*

fun Context.copyText(text:String) {
    getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Luma",text))
}
private val inline=Regex("""\*\*(.+?)\*\*|`([^`]+)`|\[([^]]+)]\((https?://[^)]+)\)|(https?://[^\s]+)""")
private val syntax=Regex("""("[^"]*"|'[^']*')|(//[^\n]*|#[^\n]*)|\b(class|fun|val|var|let|const|import|return|in|def|if|else|for|while|int|public|private|true|false|null|function|async|await|\d+)\b""")
@Composable fun Markdown(body:String) {
    val context=LocalContext.current
    val accent=colors.primary
    val muted=colors.onSurfaceVariant
    val lines=remember(body){body.split("```")}
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
        lines.forEachIndexed { i,block ->
            if(i%2==1) {
                val code=block.substringAfter('\n',block).trimEnd()
                Surface(shape=RoundedCornerShape(14.dp),color=colors.background) {
                    Column(Modifier.padding(horizontal=12.dp,vertical=6.dp)) {
                        Spread { Hint(block.substringBefore('\n',"Code").take(16)); Action(Icons.Rounded.ContentCopy,"Copy code"){context.copyText(code)} }
                        val formatted=remember(code,accent){ buildAnnotatedString {
                            append(code)
                            syntax.findAll(code).forEach { result ->
                                val tint=when { result.groups[1]!=null -> accent; result.groups[2]!=null -> muted; else -> if(accent.luminance()>.35f) palette[1] else Color(0xFF6437A5) }
                                addStyle(SpanStyle(color=tint),result.range.first,result.range.last+1)
                            }
                        } }
                        Text(formatted,Modifier.horizontalScroll(rememberScrollState()).padding(bottom=8.dp),fontFamily=FontFamily.Monospace,fontSize=13.sp)
                    }
                }
            } else {
                val rows=block.lines()
                var n=0
                while(n<rows.size) {
                    val row=rows[n++]
                    if(row.isBlank()) continue
                    if(row.count { it=='|' }>=2 && rows.getOrNull(n)?.matches(Regex("[ |:-]+"))==true) {
                        val grid=mutableListOf(row)
                        n++
                        while(n<rows.size && rows[n].contains('|')) grid.add(rows[n++])
                        Column(Modifier.horizontalScroll(rememberScrollState())) {
                            grid.forEachIndexed { idx,r -> Row {
                                r.trim().trim('|').split('|').forEach { cell ->
                                    Text(cell.trim(),Modifier.width(135.dp).border(1.dp,muted.copy(alpha=.4f)).padding(6.dp),
                                        fontWeight=if(idx==0) FontWeight.Bold else FontWeight.Normal)
                                }
                            } }
                        }
                    } else {
                        val header=row.startsWith('#')
                        val text=row.trimStart('#').trim().replace(Regex("^[-*] "),"• ")
                        val formatted=buildAnnotatedString {
                            var start=0
                            inline.findAll(text).forEach { match ->
                                append(text.substring(start,match.range.first))
                                val v=match.groupValues
                                when {
                                    v[1].isNotEmpty() -> withStyle(SpanStyle(fontWeight=FontWeight.Bold)){append(v[1])}
                                    v[2].isNotEmpty() -> withStyle(SpanStyle(fontFamily=FontFamily.Monospace,color=accent)){append(v[2])}
                                    else -> withLink(LinkAnnotation.Url(v[4].ifEmpty { v[5] },TextLinkStyles(SpanStyle(color=accent,textDecoration=TextDecoration.Underline)))) {
                                        append(v[3].ifEmpty {v[5]})
                                    }
                                }
                                start=match.range.last+1
                            }
                            append(text.drop(start))
                        }
                        Text(formatted,style=if(header) type.titleMedium else type.bodyLarge)
                    }
                }
            }
        }
    }
}
@Composable fun Photo(path:String) {
    val bitmap by produceState<ImageBitmap?>(null,path) { value=withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path)?.asImageBitmap() } }
    bitmap?.let { Image(it,"Attached image",Modifier.heightIn(max=210.dp).fillMaxWidth()) }
}
@Composable fun Message(vm:RouterViewModel,c:Chat,m:Msg,edit:(Msg)->Unit,speak:(String)->Unit,stop:()->Unit) {
    val ctx=LocalContext.current
    var info by remember {mutableStateOf(false)}
    val trace by produceState<Trace?>(null,m.id) { if(!m.user) value=vm.store.trace(m.id) }
    if(!trace?.divider.isNullOrEmpty()) {
        HorizontalDivider(color=colors.primary.copy(alpha=.35f))
        Label(trace!!.divider)
    }
    val streaming=m.state=="stream"
    Glass(Modifier.padding(start=if(m.user)28.dp else 0.dp),if(m.user)colors.secondary else colors.primary) {
        if(m.user) Label("YOU") else TextButton({info=true},contentPadding=PaddingValues(0.dp)) {
            Text(m.label+"  ↗",style=type.labelLarge)
        }
        if(m.image.isNotEmpty()) Photo(m.image)
        if(m.text.isNotBlank()) {
            if(m.user || streaming)Text(m.text) else Markdown(m.text)
        }
        if(streaming) { LinearProgressIndicator(Modifier.fillMaxWidth());Hint("Generating…") }
        if(m.note.isNotBlank()) Hint(m.note)
        if(m.warning) {
            Text("Possible conflict with a pinned fact. Check this reply.",color=colors.error)
            TextButton({vm.run {vm.store.message(m.replyTo)?.let {vm.send(c,it.text,it,true)}}}){Text("Resend with stronger instructions")}
        }
        Hint(whenText(m.time))
        if(!streaming) Strip {
            Action(Icons.Rounded.ContentCopy,"Copy message"){ctx.copyText(m.text)}
            Action(Icons.Rounded.Share,"Share message") {
                runCatching {ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type="text/plain"; putExtra(Intent.EXTRA_TEXT,m.text)
                },"Share reply"))}.onFailure {vm.say("No sharing app available.")}
            }
            if(m.user) Action(Icons.Rounded.Edit,"Edit and resend"){edit(m)}
            else {
                Action(Icons.Rounded.Refresh,"Regenerate"){vm.run {
                    val user=vm.store.message(m.replyTo) ?: vm.store.recent(c.id,m.id).firstOrNull { it.user }
                    if(user!=null) vm.send(c,user.text,user)
                }}
                Action(Icons.Rounded.VolumeUp,"Read aloud"){speak(m.text)}
                Action(Icons.Rounded.Stop,"Stop reading",click=stop)
            }
        }
    }
    if(info) {
        val packet by produceState<Packet?>(null,m.id){value=vm.store.packet(m.id)}
        Modal("Routing details",{info=false}) {
            Title(m.label)
            Text(trace?.first ?: "Loading decision…");Text(trace?.details.orEmpty())
            val current=packet
            if(current==null) Hint("No handoff attached.") else {
                var value by remember(current.message) { mutableStateOf(current.body) }
                Label("HANDOFF · ${current.source}")
                Field("Context",value,12){value=it}
                Button({vm.run {vm.store.save(current.copy(body=vm.r.vault.redact(value),source="Edited"))};info=false}){Text("Save edits")}
                TextButton({vm.run {val safe=vm.r.vault.redact(value);vm.r.edit(c.id){it.copy(packet=safe)}};info=false}){Text("Reuse on next message")}
            }
        }
    }
}
