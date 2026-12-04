package com.milocall.app

import android.app.Notification
import android.content.*
import android.os.*
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.work.*
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object Marker {
    const val CALL="[[MILO_CALL_V1]]"
    const val CONTENT="[[MILO_CONTENT_V1]]"
    const val CALL_PLAIN="[[MILOCALLV1]]"
    const val CONTENT_PLAIN="[[MILOCONTENTV1]]"
    data class Part(val isCall:Boolean,val text:String,val combinedContent:String?=null)
    fun parse(s:String):Part? {
        val v=s.trimStart()
        val call=listOf(CALL,CALL_PLAIN).firstOrNull{v.startsWith(it)}
        if(call!=null){
            val rest=v.removePrefix(call).trim()
            // A merged preview must contain the content marker immediately after the call marker.
            val content=listOf(CONTENT,CONTENT_PLAIN).firstOrNull{rest.startsWith(it)}
            if(content!=null){
                val body=rest.removePrefix(content).trim()
                return if(body.isBlank())Part(true,"") else Part(true,"",body)
            }
            return Part(true,rest)
        }
        val content=listOf(CONTENT,CONTENT_PLAIN).firstOrNull{v.startsWith(it)}?:return null
        return Part(false,v.removePrefix(content).trim())
    }
}
object Protocol {
    private val h=Handler(Looper.getMainLooper())
    private const val WINDOW=60000L
    private const val DEDUP=10000L
    private fun p(c:Context)=c.getSharedPreferences("protocol_v2",Context.MODE_PRIVATE)
    fun pending(c:Context)=p(c).getLong("expires",0)>System.currentTimeMillis()
    private fun digest(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(""){ "%02x".format(it.toInt() and 255) }
    @Synchronized fun clear(c:Context){p(c).edit().remove("id").remove("expires").remove("received").remove("title").remove("source").apply();WorkManager.getInstance(c).cancelUniqueWork("milo-pair-timeout")}
    @Synchronized fun expire(c:Context){
        val p=p(c);val id=p.getString("id",null)?:return
        val expiry=p.getLong("expires",0)
        if(expiry>System.currentTimeMillis())return
        val source=p.getString("source","")
        val title=p.getString("title","Milo reminder").orEmpty().ifBlank{"Milo reminder"}
        val received=p.getLong("received",System.currentTimeMillis())
        clear(c)
        if(source==Config.source(c)&&Config.p(c).getBoolean("listening",true)&&MiloListener.granted(c)&&!Config.silenced(c)&&!Config.wasSilenced(c,received)){
            Alerts.deliver(c,Config.account(c),id,title,"Milo sent a reminder, but the content notification did not arrive. Open Milo to read the message.",received)
            Config.status(c,"Trigger received · content timed out")
        }
    }
    @Synchronized fun accept(c:Context,source:String,key:String,posted:Long,part:Marker.Part){
        if(source!=Config.source(c)||!Config.p(c).getBoolean("listening",true))return
        val now=System.currentTimeMillis()
        if(posted<now-120000L||posted>now+10000L)return
        expire(c)
        val p=p(c)
        val fingerprint=digest(source+"\u0000"+key+"\u0000"+part.isCall+"\u0000"+part.text+"\u0000"+part.combinedContent.orEmpty())
        val seen=p.getLong("seen_"+fingerprint,0)
        if(seen>now-DEDUP)return
        val exact=digest(source+"\u0000"+key+"\u0000"+posted+"\u0000"+part.isCall+"\u0000"+part.text+"\u0000"+part.combinedContent.orEmpty())
        val db=Db.get(c)
        // Persist exact event IDs separately; only markers from the selected app reach this point.
        if(db.seen("protocol-events",exact))return
        db.insert("protocol-events",exact,"","",posted,"suppressed",0)
        val edit=p.edit().putLong("seen_"+fingerprint,now)
        for((k,v) in p.all)if((k.startsWith("seen_")||k.startsWith("done_"))&&v is Long&&v<now-DEDUP)edit.remove(k)
        edit.apply()
        if(Config.silenced(c)||Config.wasSilenced(c,posted)){clear(c);Config.status(c,"Trigger ignored · silenced today");return}
        val merged=part.combinedContent
        if(merged!=null){
            val body=merged.take(16000)
            val completed=digest(source+"\u0000"+key+"\u0000"+body)
            if(p.getLong("done_"+completed,0)>now-DEDUP)return
            val hasPending=pending(c)&&p.getString("source","")==source&&posted>=p.getLong("received",0)
            val id=if(hasPending)p.getString("id",null)?:"pair-"+exact else "pair-"+exact
            val received=if(hasPending)p.getLong("received",posted) else posted
            val title=(if(hasPending)p.getString("title","").orEmpty() else "").ifBlank{body.lineSequence().firstOrNull().orEmpty().take(100).ifBlank{"Milo reminder"}}
            if(hasPending)clear(c)
            p.edit().putLong("done_"+completed,now).apply()
            Alerts.deliver(c,Config.account(c),id,title,body,received)
            Config.status(c,"Combined reminder received")
            return
        }
        if(part.isCall){
            if(pending(c)){Config.status(c,"Already waiting for reminder content");return}
            val expiry=now+WINDOW
            p.edit().putString("id","pair-"+exact).putString("source",source).putLong("received",posted).putLong("expires",expiry).putString("title",part.text.take(160)).commit()
            Config.status(c,"Trigger detected · waiting up to 60 seconds")
            val ctx=c.applicationContext
            h.postDelayed({expire(ctx)},WINDOW+100)
            WorkManager.getInstance(c).enqueueUniqueWork("milo-pair-timeout",ExistingWorkPolicy.REPLACE,OneTimeWorkRequestBuilder<PairTimeoutWorker>().setInitialDelay(WINDOW,TimeUnit.MILLISECONDS).build())
        }else{
            val id=p.getString("id",null)?:return
            if(!pending(c)||p.getString("source","")!=source||part.text.isBlank())return
            val received=p.getLong("received",posted)
            if(posted<received)return
            val body=part.text.take(16000)
            val title=p.getString("title","").orEmpty().ifBlank{body.lineSequence().firstOrNull().orEmpty().take(100).ifBlank{"Milo reminder"}}
            clear(c)
            p.edit().putLong("done_"+digest(source+"\u0000"+key+"\u0000"+body),now).apply()
            Alerts.deliver(c,Config.account(c),id,title,body,received)
            Config.status(c,"Reminder received")
        }
    }
}
class PairTimeoutWorker(c:Context,p:WorkerParameters):Worker(c,p){
    override fun doWork():Result{Protocol.expire(applicationContext);return Result.success()}
}
class MiloListener:NotificationListenerService(){
    companion object{
        @Volatile var connected=false
        fun granted(c:Context):Boolean{
            val nm=c.getSystemService(android.app.NotificationManager::class.java)
            val component=ComponentName(c,MiloListener::class.java)
            return if(Build.VERSION.SDK_INT>=27)nm.isNotificationListenerAccessGranted(component) else android.provider.Settings.Secure.getString(c.contentResolver,"enabled_notification_listeners")?.split(":")?.any{ComponentName.unflattenFromString(it)==component}==true
        }
    }
    override fun onListenerConnected(){super.onListenerConnected();connected=true;Config.status(this,"Notification listener connected");Protocol.expire(this)}
    override fun onListenerDisconnected(){connected=false;super.onListenerDisconnected()}
    override fun onDestroy(){connected=false;super.onDestroy()}
    override fun onNotificationPosted(sbn:StatusBarNotification){
        val pkg=sbn.packageName
        if(pkg!=Config.source(this)||pkg==packageName||!Config.p(this).getBoolean("listening",true))return
        val n=sbn.notification
        if(n.flags and Notification.FLAG_GROUP_SUMMARY !=0||n.visibility==Notification.VISIBILITY_SECRET)return
        // Only inspect the selected source. Prefer expanded text; do not scan conversation history.
        try{
            val e=n.extras
            val latest=androidx.core.app.NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)?.messages?.lastOrNull()?.text
            val options=listOf(latest,e.getCharSequence(Notification.EXTRA_BIG_TEXT),e.getCharSequence(Notification.EXTRA_TEXT),e.getCharSequence(Notification.EXTRA_TITLE))
            val parts=options.asSequence().filterNotNull().mapNotNull{Marker.parse(it.toString())}.toList()
            val part=parts.firstOrNull{it.combinedContent!=null}?:parts.firstOrNull()?:return
            Protocol.accept(this,pkg,sbn.key,sbn.postTime,part)
        }catch(_:RuntimeException){Config.status(this,"Could not process source notification")}
    }
}
