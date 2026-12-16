package dev.luma.router.data

import android.app.*
import android.content.*
import android.net.*
import androidx.room.*
import androidx.core.app.NotificationCompat
import dev.luma.router.*
import dev.luma.router.domain.*
import dev.luma.router.providers.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class Repository(val ctx:Context) {
    val db=Room.databaseBuilder(ctx,LumaDb::class.java,"luma.db").build()
    val dao=db.store()
    val prefs=Settings(ctx)
    val vault=Vault(ctx)
    val notice=MutableSharedFlow<String>(extraBufferCapacity=8)
    val ready=CompletableDeferred<Unit>()
    val progress=MutableStateFlow("")
    val online=MutableStateFlow(false)
    val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    val dispatcher=SendQueue(this)
    private val cm=ctx.getSystemService(ConnectivityManager::class.java)
    fun start() {
        online.value=cm.activeNetwork!=null
        cm.registerDefaultNetworkCallback(object:ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network:Network) { online.value=true; dispatcher.kick() }
            override fun onLost(network:Network) { online.value=cm.activeNetwork!=null }
        })
        scope.launch {
            try {
                db.withTransaction {
                    dao.recover()
                    if(dao.latest()==null) dao.add(Chat())
                    if(dao.catalog().isEmpty()) Catalog.all.forEach { p ->
                        p.models.forEachIndexed { i,name ->
                            dao.save(Model("${p.id}-$i",p.id,name,i,quality=if(i==0) 4 else 2,
                                speed=if(i==0) 3 else 5,vision=p.vision))
                        }
                    }
                }
                ready.complete(Unit)
                dispatcher.kick()
            } catch(e:Exception) { ready.completeExceptionally(e) }
        }
    }
    suspend fun adapter(link:Link):ProviderAdapter = when(link.provider) {
        "lab" -> Simulator(link.slot)
        "device" -> Device(ctx,dao.catalog())
        "lan" -> PrivateServer(link,vault.get(link.id))
        else -> throw Rejected("This provider is catalog only.")
    }
    suspend fun edit(id:Long,change:(Chat)->Chat) = db.withTransaction {
        dao.chat(id)?.let { dao.update(change(it)) }
    }
    suspend fun addSlot(label:String,email:String,color:Int) = db.withTransaction {
        val number=Slots.free(dao.accounts().map { it.number }) ?: throw Rejected(Slots.full)
        dao.save(Slot(number,label.ifBlank { "Account $number" },email,color))
    }
    suspend fun disconnect(id:String) {
        dispatcher.stop()
        db.withTransaction {
            vault.remove(id)
            dao.removeLink(id)
            dao.removeMeters(id)
        }
    }
    suspend fun deleteSlot(number:Int) {
        dao.connections().filter { it.slot==number }.forEach { disconnect(it.id) }
        dao.removeSlot(number)
    }
    suspend fun wipe() {
        dispatcher.stop()
        dao.connections().filter { it.provider=="lan" }.forEach { disconnect(it.id) }
        vault.clear()
        prefs.put("identity","")
    }
    suspend fun connect(link:Link,key:String?) {
        require(Catalog[link.provider].active && link.id=="${link.slot}:${link.provider}")
        if(link.provider=="lan") PrivateServer.endpoint(link.endpoint)
        db.withTransaction {
            check(dao.accounts().any { it.number==link.slot })
            val old=dao.link(link.id)
            if(link.provider=="lan") {
                if(old?.endpoint!=link.endpoint && key.isNullOrBlank()) vault.remove(link.id)
                if(key!=null) vault.put(link.id,key)
            }
            dao.save((old ?: link).copy(plan=link.plan,threshold=link.threshold,cap=link.cap,
                window=link.window,endpoint=link.endpoint,verified=false))
        }
    }
    suspend fun simulator() {
        db.withTransaction {
            for(i in 1..2) {
                if(dao.accounts().none { it.number==i }) dao.save(Slot(i,if(i==1) "Main" else "Backup",color=i-1))
                val id="$i:lab"
                dao.save(Link(id,i,"lab",if(i==1)"Pro" else "Free",
                    threshold=if(i==1)50 else 90,cap=if(i==1)2 else 10,verified=true))
            }
        }
        prefs.put("main","1:lab/lab-0")
        prefs.put("mode",Mode.PRESERVE.name)
        prefs.put("order","1:lab/lab-0,2:lab/lab-1,1:lab/lab-1,2:lab/lab-0")
        prefs.put("simOnly",true)
    }
    fun alert(title:String,body:String,id:Int) {
        val manager=ctx.getSystemService(NotificationManager::class.java)
        if(!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel("usage","Routing alerts",NotificationManager.IMPORTANCE_DEFAULT))
        val intent=PendingIntent.getActivity(ctx,0,Intent().setClassName(ctx,"dev.luma.router.MainActivity"),PendingIntent.FLAG_IMMUTABLE)
        val item=NotificationCompat.Builder(ctx,"usage").setContentTitle(title).setContentText(body)
            .setSmallIcon(dev.luma.router.R.drawable.mark).setContentIntent(intent).setAutoCancel(true).build()
        runCatching { manager.notify(id,item) }
    }
    suspend fun refresh() {
        val now=System.currentTimeMillis()
        val p=prefs.state.first()
        db.withTransaction {
            dao.connections().forEach { l ->
                val rolled=l.resetAt()<=now
                val recovered=l.blocked in 1..now
                var updated=if(rolled) l.fresh(now) else l
                if(recovered) updated=updated.copy(blocked=0,problem="")
                if(updated!=l) {
                    dao.save(updated)
                    if(p.flag("notify")) alert("Route reset","${Catalog[l.provider].name} · Account ${l.slot}",l.id.hashCode())
                }
            }
        }
    }
    suspend fun fork(id:Long,target:String,packet:String):Long=db.withTransaction {
        val original=dao.chat(id)!!
        val newId=dao.add(original.copy(id=0,title=original.title+" · branch",pin=target,packet=packet,
            archived=false,position=0,updated=System.currentTimeMillis()))
        var cursor=0L
        while(true) {
            val rows=dao.batch(id,cursor)
            if(rows.isEmpty()) break
            rows.forEach { row ->
                val copy=dao.add(row.copy(id=0,chat=newId,state="done",replyTo=0))
                dao.trace(row.id)?.let { dao.save(it.copy(message=copy,chat=newId)) }
                dao.packet(row.id)?.let { dao.save(it.copy(message=copy,chat=newId)) }
                cursor=row.id
            }
        }
        newId
    }
    suspend fun delete(id:Long) {
        dispatcher.stop()
        db.withTransaction {
            dao.deleteMessages(id); dao.deletePackets(id); dao.deleteTraces(id); dao.deleteChat(id)
            if(dao.latest()==null) dao.add(Chat())
        }
        val active=dao.search("").first().map { it.attachment }.toMutableSet()
        active.addAll(dao.images())
        java.io.File(ctx.filesDir,"images").listFiles()?.filter { it.path !in active }?.forEach { it.delete() }
    }
}
