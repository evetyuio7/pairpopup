package dev.luma.router.data

import androidx.paging.PagingSource
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import dev.luma.router.domain.*

@Entity data class Slot(@PrimaryKey val number: Int, val label: String, val email: String = "", val color: Int = 0) {
    init { require(number in 1..2) { Slots.full } }
}
@Entity data class Link(
    @PrimaryKey val id: String, val slot: Int, val provider: String, val plan: String = "Unknown",
    val endpoint: String = "", val threshold: Int = 75, val cap: Int = 100,
    val window: Window = Window.Daily, val start: Long = System.currentTimeMillis(),
    val used: Int = 0, val input: Long = 0, val output: Long = 0, val chars: Long = 0,
    val images: Int = 0, val estimates: Boolean = false, val blocked: Long = 0,
    val failures: Int = 0, val problem: String = "", val headers: String = "",
    val lastFailure: Long = 0, val verified: Boolean = false
) {
    fun resetAt() = UsageTracker.next(window, start)
    fun fresh(now: Long) = copy(start=now, used=0, input=0, output=0, chars=0, images=0, estimates=false)
    init { require(slot in 1..2 && threshold in 10..100 && cap > 0) }
}
@Entity data class Model(@PrimaryKey val id: String, val provider: String, val name: String, val rank: Int,
    val enabled: Boolean = true, val quality: Int = 3, val speed: Int = 3, val cost: Int = 0,
    val context: Int = 4096, val vision: Boolean = false, val file: String = "")
@Entity data class Chat(@PrimaryKey(autoGenerate=true) val id: Long = 0, val title: String = "New chat",
    val tag: String = "", val pinned: Boolean = false, val archived: Boolean = false,
    val draft: String = "", val attachment: String = "", val task: String = "General",
    val pin: String = "", val packet: String = "", val facts: String = "",
    val position: Int = 0, val updated: Long = System.currentTimeMillis())
@Entity(indices=[Index("chat","id"),Index("state")])
data class Msg(@PrimaryKey(autoGenerate=true) val id: Long = 0, val chat: Long, val user: Boolean,
    val text: String, val time: Long = System.currentTimeMillis(), val route: String = "",
    val label: String = "", val state: String = "done", val image: String = "",
    val note: String = "", val pin: String = "", val packet: String = "", val task: String = "",
    val replyTo: Long = 0, val simulated: Boolean = false, val warning: Boolean = false)
@Entity data class Packet(@PrimaryKey val message: Long, val chat: Long, val body: String, val source: String)
@Entity data class Trace(@PrimaryKey val message: Long, val chat: Long, val first: String, val details: String,
    val divider: String = "", val time: Long = System.currentTimeMillis())
@Entity data class Meter(@PrimaryKey(autoGenerate=true) val id: Long = 0, val connection: String,
    val time: Long, val prompt: Int, val completion: Int, val estimated: Boolean, val characters: Int,
    val images: Int, val status: String)

@Dao interface Store {
    @Query("SELECT * FROM Slot ORDER BY number") fun slots(): Flow<List<Slot>>
    @Query("SELECT * FROM Slot ORDER BY number") suspend fun accounts(): List<Slot>
    @Upsert suspend fun save(slot: Slot)
    @Query("DELETE FROM Slot WHERE number=:n") suspend fun removeSlot(n: Int)
    @Query("SELECT * FROM Link ORDER BY slot,provider") fun links(): Flow<List<Link>>
    @Query("SELECT * FROM Link") suspend fun connections(): List<Link>
    @Query("SELECT * FROM Link WHERE id=:id") suspend fun link(id:String): Link?
    @Upsert suspend fun save(link: Link)
    @Query("DELETE FROM Link WHERE id=:id") suspend fun removeLink(id: String)
    @Query("DELETE FROM Meter WHERE connection=:id") suspend fun removeMeters(id: String)
    @Insert suspend fun record(meter: Meter)
    @Query("SELECT * FROM Model ORDER BY rank") fun models(): Flow<List<Model>>
    @Query("SELECT * FROM Model ORDER BY rank") suspend fun catalog(): List<Model>
    @Upsert suspend fun save(model: Model)
    @Query("DELETE FROM Model WHERE id=:id") suspend fun removeModel(id: String)
    @Query("""SELECT * FROM Chat WHERE title LIKE '%'||:term||'%' OR tag LIKE '%'||:term||'%'
        OR id IN (SELECT chat FROM Msg WHERE text LIKE '%'||:term||'%')
        ORDER BY pinned DESC, updated DESC""") fun search(term: String): Flow<List<Chat>>
    @Query("SELECT * FROM Chat WHERE id=:id") fun observe(id: Long): Flow<Chat?>
    @Query("SELECT * FROM Chat WHERE id=:id") suspend fun chat(id: Long): Chat?
    @Query("SELECT id FROM Chat ORDER BY archived, updated DESC LIMIT 1") suspend fun latest(): Long?
    @Insert suspend fun add(chat: Chat): Long
    @Update suspend fun update(chat: Chat)
    @Query("UPDATE Chat SET draft=:s WHERE id=:id") suspend fun draft(id:Long,s:String)
    @Query("UPDATE Chat SET position=:pos WHERE id=:id") suspend fun position(id:Long,pos:Int)
    @Query("DELETE FROM Chat WHERE id=:id") suspend fun deleteChat(id: Long)
    @Query("SELECT DISTINCT image FROM Msg WHERE image!=''") suspend fun images():List<String>
    @Query("DELETE FROM Msg WHERE chat=:id") suspend fun deleteMessages(id: Long)
    @Query("DELETE FROM Trace WHERE chat=:id") suspend fun deleteTraces(id: Long)
    @Query("DELETE FROM Packet WHERE chat=:id") suspend fun deletePackets(id: Long)
    @Query("SELECT * FROM Msg WHERE chat=:id ORDER BY id DESC") fun page(id: Long): PagingSource<Int,Msg>
    @Query("SELECT * FROM Msg WHERE chat=:id AND id>:afterId ORDER BY id LIMIT 48") suspend fun batch(id:Long,afterId:Long): List<Msg>
    @Query("SELECT * FROM Msg WHERE chat=:id AND (id<:beforeId OR replyTo=:beforeId) ORDER BY id DESC LIMIT 16")
    suspend fun recent(id: Long,beforeId: Long): List<Msg>
    @Query("SELECT text FROM Msg WHERE chat=:id AND user=1 ORDER BY id LIMIT 1") suspend fun goal(id: Long): String?
    @Query("SELECT * FROM Msg WHERE id=:id") suspend fun message(id:Long): Msg?
    @Query("SELECT EXISTS(SELECT 1 FROM Msg WHERE state='queued' AND chat=:id)") suspend fun hasPending(id:Long):Boolean
    @Query("SELECT * FROM Msg WHERE state='queued' ORDER BY id") suspend fun pending(): List<Msg>
    @Query("SELECT * FROM Msg WHERE state='queued' AND chat=:id ORDER BY id LIMIT 1") fun waiting(id:Long):Flow<Msg?>
    @Query("UPDATE Msg SET state='partial',note='Interrupted. Continue from this checkpoint.' WHERE state='stream'")
    suspend fun recover()
    @Insert suspend fun add(msg: Msg): Long
    @Update suspend fun update(msg: Msg)
    @Upsert suspend fun save(trace: Trace)
    @Upsert suspend fun save(packet: Packet)
    @Query("SELECT * FROM Trace WHERE message=:id") suspend fun trace(id: Long): Trace?
    @Query("SELECT * FROM Packet WHERE message=:id") suspend fun packet(id: Long): Packet?
    @Query("SELECT * FROM Packet WHERE chat=:id ORDER BY message DESC LIMIT 1") suspend fun last(id:Long):Packet?
    @Query("SELECT * FROM Trace WHERE divider!='' ORDER BY time DESC LIMIT 8") fun switches(): Flow<List<Trace>>
}
@Database(entities=[Slot::class,Link::class,Model::class,Chat::class,Msg::class,Packet::class,Trace::class,Meter::class],
    version=1, exportSchema=true)
abstract class LumaDb : RoomDatabase() { abstract fun store(): Store }
