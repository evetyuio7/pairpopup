package dev.luma.router

import android.app.Application
import androidx.lifecycle.*
import androidx.paging.*
import dev.luma.router.data.*
import dev.luma.router.domain.*
import dev.luma.router.providers.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.Channel

data class Snapshot(val slots:List<Slot>,val links:List<Link>,val models:List<Model>,val prefs:Options) {
    val all:List<Route> = Catalog.routes(links,models,prefs)
    val routes:List<Route> = dev.luma.router.data.usable(this.all,prefs)
    val main:Route? = routes.firstOrNull { it.id==prefs["main"] } ?: routes.firstOrNull()
}
@OptIn(ExperimentalCoroutinesApi::class)
class RouterViewModel(app:Application):AndroidViewModel(app) {
    val r=(app as Luma).repo
    val store=r.dao
    val current=MutableStateFlow(0L)
    val query=MutableStateFlow("")
    val error=MutableStateFlow("")
    val notices=r.notice
    val snapshot=combine(store.slots(),store.links(),store.models(),r.prefs.state,::Snapshot)
        .catch { error.value="Could not load data. Check device storage and reopen Luma." }
        .stateIn(viewModelScope,SharingStarted.Eagerly,null)
    val chat=current.flatMapLatest { store.observe(it) }.stateIn(viewModelScope,SharingStarted.Eagerly,null)
    val waiting=current.flatMapLatest { store.waiting(it) }.stateIn(viewModelScope,SharingStarted.Eagerly,null)
    val messages=current.flatMapLatest { id ->
        Pager(PagingConfig(pageSize=24,initialLoadSize=36,maxSize=120,enablePlaceholders=false)) { store.page(id) }.flow
    }.cachedIn(viewModelScope)
    val chats=query.flatMapLatest { store.search(it) }.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),emptyList())
    val switches=store.switches().stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),emptyList())
    private val actions=Channel<suspend ()->Unit>(Channel.UNLIMITED)
    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                r.ready.await()
                val saved=r.prefs.state.first()["chat"].toLongOrNull()
                current.value=saved?.let { store.chat(it)?.id } ?: store.latest()!!
            } catch(e:Exception) { error.value="Storage unavailable. Check free space and restart the app." }
            for(action in actions) attempt(action)
        }
        viewModelScope.launch {
            while(isActive) { delay(15000); r.dispatcher.kick() }
        }
    }
    private suspend fun attempt(action:suspend ()->Unit) {
        try { action() }
        catch(e:CancellationException) { throw e }
        catch(e:Rejected) { say(e.reason) }
        catch(e:LinkageError) { say("Local inference unavailable on this device.") }
        catch(e:IllegalArgumentException) { say("Check your inputs, model format and private HTTPS URL.") }
        catch(e:Exception) { say("Action failed. Check access, available storage and model settings.") }
    }
    fun say(s:String) { notices.tryEmit(s) }
    fun run(action:suspend ()->Unit) { actions.trySend(action) }
    fun background(action:suspend ()->Unit) { viewModelScope.launch(Dispatchers.IO) { attempt(action) } }
    fun set(key:String,value:Any) = run { r.prefs.put(key,value) }
    fun edit(id:Long,block:(Chat)->Chat) = run { r.edit(id,block) }
    fun select(id:Long=0) = run { open(if(id==0L) store.add(Chat()) else id) }
    suspend fun open(id:Long) { current.value=id; r.prefs.put("chat",id) }
    fun send(c:Chat,text:String,again:Msg?=null,strong:Boolean=false) = run {
        if(text.isNotBlank() || c.attachment.isNotBlank() || again?.image?.isNotBlank()==true)
            r.dispatcher.enqueue(c.id,text,again,strong)
    }
    fun order(key:String,list:List<String>) = set(key,list.joinToString(","))
    fun threshold(id:String,n:Int) = run { store.link(id)?.let { store.save(it.copy(threshold=n.coerceIn(10,100))) } }
}
