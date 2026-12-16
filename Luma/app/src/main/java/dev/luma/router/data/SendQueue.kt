package dev.luma.router.data

import androidx.room.withTransaction
import dev.luma.router.domain.*
import dev.luma.router.providers.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

fun usable(all:List<Route>,p:Options) = all.filter { (it.provider=="lab")==p.flag("simOnly") }
class SendQueue(private val repo:Repository) {
    private val dao=repo.dao
    private val lock=Mutex()
    private val router=RouterEngine()
    private val transfer=HandoffManager()
    val running=MutableStateFlow(0L)
    @Volatile private var current:Job?=null
    fun stop() { current?.cancel() }
    fun kick() = repo.scope.launch { drain() }
    suspend fun drain() {
        try {
            repo.ready.await()
            lock.withLock {
                repo.refresh()
                for(m in dao.pending().distinctBy { it.chat }) {
                    running.value=m.id
                    try {
                        supervisorScope {
                            val job=async(start=CoroutineStart.LAZY) { handle(m) }
                            current=job
                            job.await()
                        }
                    } catch(e:CancellationException) {
                        withContext(NonCancellable) {
                            dao.message(m.id)?.let { dao.update(it.copy(state="stopped",note="Stopped. Resend to continue.")) }
                        }
                    } catch(e:Exception) {
                        dao.message(m.id)?.let { dao.update(it.copy(note="Could not prepare this request. Review pinned facts, access and storage.")) }
                    } finally { running.value=0; current=null }
                }
            }
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) { repo.notice.tryEmit("Queue unavailable. Check free storage and reopen Luma.") }
    }
    suspend fun enqueue(id:Long,text:String,again:Msg?=null,strong:Boolean=false) {
        val cleaned=repo.vault.redact(text)
        val simulation=repo.prefs.state.first().flag("simOnly")
        repo.db.withTransaction {
            val c=dao.chat(id) ?: return@withTransaction
            if(dao.hasPending(id)) throw Rejected("A request is already queued here. Your draft is saved.")
            val prompt=if(strong) "Respect all pinned facts exactly. Correct any contradictions.\n$cleaned" else cleaned
            dao.add(Msg(chat=id,user=true,text=prompt,state="queued",image=again?.image ?: c.attachment,
                pin=c.pin,packet=c.packet,task=c.task,simulated=simulation))
            dao.update(c.copy(title=if(c.title=="New chat") cleaned.trim().take(44).ifBlank { "Image" } else c.title,
                draft=if(again==null) "" else c.draft,attachment=if(again==null) "" else c.attachment,
                pin="",packet="",updated=System.currentTimeMillis(),position=0))
        }
        kick()
    }
    private fun pins(c:Chat,p:Options)=listOf(p["facts"],c.facts).filter { it.isNotBlank() }.joinToString("\n")
    suspend fun preview(c:Chat,before:Long=Long.MAX_VALUE,ai:String=""):String {
        val p=repo.prefs.state.first()
        val rows=dao.recent(c.id,before).asReversed()
        val data=transfer.build(dao.goal(c.id).orEmpty(),rows.map { Line(if(it.user)"You" else it.label,it.text) },
            pins(c,p),p.budget,dao.last(c.id)?.body.orEmpty(),ai)
        return repo.vault.redact(data)
    }
    private suspend fun handle(m:Msg) {
        val c=dao.chat(m.chat) ?: return
        val p=repo.prefs.state.first()
        if(m.simulated!=p.flag("simOnly")) {
            val note=if(m.simulated) "Switch to Simulator only to resume." else "Exit the simulator to resume."
            if(note!=m.note) dao.update(m.copy(note=note))
            return
        }
        val models=dao.catalog()
        val tried=mutableSetOf<String>()
        val missed=mutableListOf<String>()
        val previousRows=dao.recent(c.id,m.id)
        var previous=previousRows.firstOrNull { !it.user && it.text.isNotBlank() }
        var partial=previousRows.firstOrNull { it.replyTo==m.id && it.text.isNotBlank() }?.text.orEmpty()
        val main=p["main"]
        val goal=dao.goal(c.id).orEmpty()
        val facts=pins(c,p)
        var original=""
        while(true) {
            currentCoroutineContext().ensureActive()
            if(dao.message(m.id)?.state!="queued") return
            val now=System.currentTimeMillis()
            val routes=usable(Catalog.routes(dao.connections(),models,p),p).map {
                if(it.connection in tried || (it.provider=="lan" && !repo.online.value)) it.copy(connected=false) else it
            }
            val needs=Needs(m.image.isNotBlank(),m.text.contains("[File:"),UsageTracker.estimate(m.text+facts)+512+
                if(m.image.isBlank())0 else 512)
            val local=if(previous!=null) preview(c,m.id) else ""
            val decision=router.decide(Request(routes,main,m.pin,p.mode(routes),
                if(p.flag("tasks")) p.order("task.${m.task}") else emptyList(),p.flag("overflow"),
                needs,now,previous?.route.orEmpty(),goal,m.text)) { local }
            if(original.isEmpty()) original=decision.first?.let { "First choice · ${it.name}\n${it.percent}% used · switch at ${it.threshold}%" }.orEmpty()
            val route=decision.chosen
            if(route==null) {
                val note=missed.joinToString(" ")+" "+decision.reason
                if(m.note!=note) dao.update(m.copy(note=note))
                return
            }
            val link=dao.link(route.connection) ?: return
            val model=models.first { it.id==route.id.substringAfter('/') }
            tried.add(link.id)
            val adapter=repo.adapter(link)
            var packet=m.packet.ifBlank { decision.handoff.orEmpty() }
            var source=if(m.packet.isNotEmpty()) "Edited" else "Local extract"
            val prev=previous
            if(prev!=null && decision.handoff!=null && m.packet.isBlank() && prev.route.substringBefore('/').endsWith(":device") && !route.connection.endsWith(":device") && partial.isEmpty()) {
                val old=dao.link(prev.route.substringBefore('/'))
                val oldModel=models.find { it.id==prev.route.substringAfter('/') && it.enabled }
                if(old!=null && oldModel!=null && old.used<old.cap && old.blocked<=now && p.flag("summarize")) {
                    val prompt="Summarize decisions, work completed and next steps in 80 words.\n"+local.take(3200)
                    try {
                        val summary=withTimeoutOrNull(60000) { repo.adapter(old).send(Input(oldModel,prompt)) }
                        if(!summary.isNullOrBlank()) {
                            packet=preview(c,m.id,summary)
                            source="On-device summary"
                            record(old,prev.route,p,prompt,summary,null,null,0,"",null)
                        }
                    } catch(e:CancellationException) { throw e } catch(_:Exception) { /* Local extract already built. */ }
                }
            }
            val history=previousRows.asReversed().joinToString("\n") { "${if(it.user)"You" else "Assistant"}: ${it.text}" }
            val space=(model.context-needs.tokens).coerceAtLeast(0)*4
            val continuation=if(partial.isEmpty()) "" else "\nContinue precisely where this interrupted answer stopped. Do not repeat it.\n"+partial.takeLast(space/3)
            val room=(space-continuation.length).coerceAtLeast(0)
            if(packet.length>room) {
                if(m.packet.isNotBlank()) { dao.update(m.copy(note="Edited packet too long. Shorten the packet or choose a larger context.")); return }
                packet=packet.take(room/2)+"\n"+packet.takeLast(room/2)
            }
            val context=if(packet.isNotBlank()) "[Handoff]\n$packet" else history.takeLast(room.coerceAtMost(p.budget*4))
            val prompt=repo.vault.redact("Pinned instructions: $facts\n$context\n[Request]\n${m.text}$continuation")
            val switch=when {
                prev!=null && prev.route!=route.id -> "Switched from ${prev.label} to ${route.name}. ${decision.reason} Context handed over."
                missed.isNotEmpty() -> "Switched to ${route.name}. ${missed.last()}"
                else -> ""
            }
            val msg=Msg(chat=c.id,user=false,text="",route=route.id,label=route.name,state="stream",replyTo=m.id,
                note=if(decision.reason.contains("tier") || decision.reason.contains("above") || decision.reason.contains("overflow")) decision.reason else "")
            val reply=repo.db.withTransaction {
                val id=dao.add(msg)
                dao.save(Trace(id,c.id,original,missed.joinToString("\n")+"\n"+decision.reason+
                    "\nNext: "+decision.fallback.joinToString(" → ") { it.name },switch))
                if(packet.isNotBlank()) dao.save(Packet(id,c.id,packet,source))
                msg.copy(id=id)
            }
            var input:Int?=null
            var output:Int?=null
            var limits=""
            val result=StringBuilder()
            var checkpoint=0L
            val fault=if(route.provider=="lab") repo.prefs.state.first()["fault"] else ""
            if(fault.isNotBlank()) repo.prefs.put("fault","")
            var failure:Rejected?=null
            try {
                adapter.stream(Input(model,prompt,m.image,fault)).collect { part ->
                    input=part.input ?: input
                    output=part.output ?: output
                    limits=part.limits.ifBlank { limits }
                    result.append(part.text)
                    val time=System.currentTimeMillis()
                    if(time-checkpoint>=100) {
                        dao.update(reply.copy(text=repo.vault.redact(result.toString())))
                        checkpoint=time
                    }
                }
                if(result.isBlank()) throw Rejected("Empty response. Check the model.")
            } catch(e:CancellationException) {
                withContext(NonCancellable) {
                    dao.update(reply.copy(text=repo.vault.redact(result.toString()),state="partial",note="Stopped"))
                }
                throw e
            } catch(e:Rejected) { failure=e }
            catch(e:IOException) { failure=Rejected("Connection interrupted",transient=true) }
            catch(e:Exception) { failure=Rejected("Model error. Check its format, input and context.") }
            catch(e:LinkageError) { failure=Rejected("This device cannot run the model runtime.") }
            val clean=repo.vault.redact(result.toString())
            val completed=reply.copy(text=clean,state=if(failure==null)"done" else "partial",note=failure?.reason ?: reply.note,
                warning=packet.isNotBlank() && transfer.conflicts(facts,clean))
            repo.db.withTransaction {
                dao.update(completed)
                record(link,route.id,p,prompt,clean,input,output,if(m.image.isBlank()) 0 else 1,limits,failure)
                if(failure==null) dao.update(m.copy(state="done",note=""))
            }
            if(failure==null) return
            missed.add("${route.name} · ${failure.reason}.")
            if(clean.isNotBlank()) { previous=completed; partial=clean }
        }
    }
    private suspend fun record(l:Link,id:String,p:Options,prompt:String,text:String,reportedIn:Int?,reportedOut:Int?,
                               images:Int,limits:String,error:Rejected?) {
        val link=dao.link(l.id) ?: return
        val now=System.currentTimeMillis()
        val estimated=reportedIn==null || reportedOut==null
        val input=reportedIn ?: UsageTracker.estimate(prompt)
        val output=reportedOut ?: UsageTracker.estimate(text)
        val failures=if(error==null)0 else link.failures+1
        val blocked=when {
            error==null -> 0L
            error.until>0 -> error.until
            error.transient -> UsageTracker.retry(now,failures)
            else -> Long.MAX_VALUE
        }
        val chars=prompt.length+text.length
        val next=link.copy(used=link.used+1,input=link.input+input,output=link.output+output,
            chars=link.chars+chars,images=link.images+images,estimates=link.estimates||estimated,headers=limits,
            failures=failures,blocked=blocked,problem=error?.reason.orEmpty(),verified=error==null,
            lastFailure=if(error==null)link.lastFailure else now)
        dao.save(next)
        dao.record(Meter(connection=l.id,time=now,prompt=input,completion=output,estimated=estimated,
            characters=chars,images=images,status=error?.reason ?: "OK"))
        if(error!=null && link.provider=="lan" && (failures>=3 || error.until!=0L)) {
            // An upstream refusal applies across slots. Never rotate credentials past it.
            dao.connections().filter { it.provider=="lan" && it.id!=l.id }.forEach {
                dao.save(it.copy(blocked=maxOf(it.blocked,blocked),problem="Provider cooldown",lastFailure=now))
            }
        }
        if(p.flag("notify")) {
            if((id==p["main"] || (p["main"].isEmpty() && id==usable(Catalog.routes(dao.connections(),dao.catalog(),p),p).firstOrNull()?.id)) && link.used*100L<link.cap.toLong()*link.threshold && next.used*100L>=link.cap.toLong()*link.threshold)
                repo.alert("Main AI reached its threshold","Review available routes in Dashboard.",12)
            val all=usable(Catalog.routes(dao.connections(),dao.catalog(),p),p)
            if(all.isNotEmpty() && all.all { it.near }) repo.alert("All active routes are near their switch points","Check your local budgets.",13)
        }
    }
}
