package com.milocall.app

import android.content.*
import android.database.sqlite.*
import java.time.*

data class Reminder(val id: Long, val account: String, val message: String, val title: String, val body: String, val time: Long, val state: String, val deadline: Long)
object Rules {
    const val MARKER = "[[MILO_CALL_V1]]"
    fun title(subject: String): String? = if(subject.contains(MARKER)) subject.replace(MARKER,"").trim().ifEmpty{"Reminder"} else null
    fun quiet(at: Instant = Instant.now()): Boolean {
        val t=at.atZone(ZoneId.of("Asia/Tokyo"))
        val minutes=t.hour*60+t.minute
        val weekday=t.dayOfWeek.value<=5
        return weekday && minutes in 540 until 940
    }
    fun ringDuration(at: Instant = Instant.now()): Long {
        if(quiet(at))return 0
        val local=at.atZone(ZoneId.of("Asia/Tokyo"))
        val school=local.toLocalDate().atTime(9,0).atZone(local.zone).toInstant()
        val remaining=Duration.between(at,school).toMillis()
        return if(local.dayOfWeek.value<=5&&remaining in 1L..30000L)remaining else 30000L
    }
    fun midnight(): Long = ZonedDateTime.now().toLocalDate().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
object Config {
    fun p(c: Context)=c.getSharedPreferences("milo",Context.MODE_PRIVATE)
    fun account(c: Context)="notification-v2"
    fun source(c:Context)=p(c).getString("source_package","").orEmpty()
    fun silenced(c: Context)=p(c).getLong("silence_until",0)>System.currentTimeMillis()
    fun silence(c: Context){
        val now=System.currentTimeMillis()
        val p=p(c)
        val intervals=p.getStringSet("silence_intervals",emptySet())!!.toMutableSet()
        intervals.add(now.toString()+":"+Rules.midnight())
        p.edit().putLong("silence_start",now).putLong("silence_until",Rules.midnight()).putStringSet("silence_intervals",intervals).commit()
    }
    fun unsilence(c: Context){
        val p=p(c);val start=p.getLong("silence_start",0);val end=p.getLong("silence_until",0)
        val intervals=p.getStringSet("silence_intervals",emptySet())!!.toMutableSet()
        if(start>0&&end>System.currentTimeMillis()){intervals.remove(start.toString()+":"+end);intervals.add(start.toString()+":"+System.currentTimeMillis())}
        p.edit().putLong("silence_until",0).putLong("silence_start",0).putStringSet("silence_intervals",intervals).commit()
    }
    fun wasSilenced(c:Context,at:Long):Boolean=p(c).getStringSet("silence_intervals",emptySet())!!.any {
        val parts=it.split(":");parts.size==2 && at>=(parts[0].toLongOrNull()?:Long.MAX_VALUE) && at<(parts[1].toLongOrNull()?:0)
    }
    fun status(c:Context,s:String){p(c).edit().putString("status",s).putLong("checked",System.currentTimeMillis()).apply()}
}
class Db private constructor(c: Context):SQLiteOpenHelper(c,"reminders.db",null,1){
    companion object {
        @Volatile private var instance:Db?=null
        fun get(c:Context):Db=instance?:synchronized(this){instance?:Db(c.applicationContext).also{instance=it}}
    }
    override fun onCreate(db:SQLiteDatabase){db.execSQL("CREATE TABLE reminders(id INTEGER PRIMARY KEY AUTOINCREMENT, account TEXT NOT NULL, message TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, time INTEGER NOT NULL, state TEXT NOT NULL, deadline INTEGER NOT NULL, UNIQUE(account,message))")}
    override fun onUpgrade(db:SQLiteDatabase,old:Int,new:Int){}
    private fun row(c:android.database.Cursor)=Reminder(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getLong(5),c.getString(6),c.getLong(7))
    @Synchronized fun insert(account:String,msg:String,title:String,body:String,time:Long,state:String,deadline:Long):Long {
        val v=ContentValues().apply{put("account",account);put("message",msg);put("title",title);put("body",body);put("time",time);put("state",state);put("deadline",deadline)}
        return writableDatabase.insertWithOnConflict("reminders",null,v,SQLiteDatabase.CONFLICT_IGNORE)
    }
    @Synchronized fun seen(account:String,msg:String):Boolean=readableDatabase.rawQuery("SELECT id FROM reminders WHERE account=? AND message=?",arrayOf(account,msg)).use{it.moveToFirst()}
    @Synchronized fun find(id:Long):Reminder?=readableDatabase.rawQuery("SELECT * FROM reminders WHERE id=?",arrayOf(id.toString())).use{if(it.moveToFirst())row(it)else null}
    @Synchronized fun history(account:String):List<Reminder> = readableDatabase.rawQuery("SELECT * FROM reminders WHERE (account=? OR account='local-test') AND state!='suppressed' ORDER BY time DESC LIMIT 150",arrayOf(account)).use{c->buildList{while(c.moveToNext())add(row(c))}}
    @Synchronized fun active():Reminder?=readableDatabase.rawQuery("SELECT * FROM reminders WHERE state='ringing' ORDER BY id LIMIT 1",null).use{if(it.moveToFirst())row(it)else null}
    @Synchronized fun change(id:Long,from:Set<String>,to:String):Boolean {
        val r=find(id)?:return false
        if(r.state !in from)return false
        return writableDatabase.update("reminders",ContentValues().apply{put("state",to)}, "id=? AND state=?",arrayOf(id.toString(),r.state))==1
    }
    @Synchronized fun erase(account:String){writableDatabase.delete("reminders","account=?",arrayOf(account))}
}
