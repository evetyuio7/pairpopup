package com.milocall.app

import android.app.*
import android.content.*
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.*
import androidx.work.*
import java.util.concurrent.TimeUnit

object Alerts {
    private const val SILENT="milo_silent_v1"
    private val handler=Handler(Looper.getMainLooper())
    private fun manager(c:Context)=c.getSystemService(NotificationManager::class.java)
    fun allowed(c:Context)=manager(c).areNotificationsEnabled()
    fun notificationId(id:Long)=(id%2000000000L).toInt()+1
    private fun channel(c:Context,ring:Boolean,vibe:Boolean):String{
        val id="milo_alert_"+ring+"_"+vibe+"_v1"
        val ch=NotificationChannel(id,"Reminder alerts ("+(if(ring)"sound" else "no sound")+", "+(if(vibe)"vibration" else "no vibration")+")",NotificationManager.IMPORTANCE_HIGH)
        ch.setSound(if(ring)RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)else null,AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build())
        ch.enableVibration(vibe);if(vibe)ch.vibrationPattern=longArrayOf(0,500,700,500)
        ch.lockscreenVisibility=Notification.VISIBILITY_PRIVATE
        manager(c).createNotificationChannel(ch);return id
    }
    private fun silentChannel(c:Context){
        val ch=NotificationChannel(SILENT,"Quiet and missed reminders",NotificationManager.IMPORTANCE_LOW);ch.setSound(null,null);ch.enableVibration(false);ch.lockscreenVisibility=Notification.VISIBILITY_PRIVATE;manager(c).createNotificationChannel(ch)
    }
    private fun activity(c:Context,r:Reminder,action:String):PendingIntent {
        val cl=if(action=="answer"||action=="call")CallActivity::class.java else ReminderActivity::class.java
        val i=Intent(c,cl).setAction(action).setData(android.net.Uri.parse("milocall://reminder/"+r.id+"/"+action)).putExtra("id",r.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(c,0,i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    private fun decline(c:Context,r:Reminder):PendingIntent {
        val i=Intent(c,ReminderAction::class.java).setAction("decline").setData(android.net.Uri.parse("milocall://decline/"+r.id)).putExtra("id",r.id)
        return PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    @Synchronized fun deliver(c:Context,account:String,msg:String,title:String,body:String,received:Long):Long{
        reconcile(c)
        val db=Db.get(c)
        val suppressed=Config.silenced(c)||Config.wasSilenced(c,received)
        val now=java.time.Instant.now()
        val ringMs=Rules.ringDuration(now)
        val quiet=ringMs==0L||db.active()!=null
        val state=if(suppressed)"suppressed" else if(quiet||!allowed(c))"silent" else "ringing"
        val id=db.insert(account,msg,title,if(suppressed)"" else body,received,state,if(state=="ringing")now.toEpochMilli()+ringMs else 0)
        if(id<0||suppressed)return id
        val r=db.find(id)?:return id
        if(state=="silent"){postSilent(c,r);return id}
        val p=Config.p(c);val ring=p.getBoolean("ringtone",true);val vibe=p.getBoolean("vibration",true)
        val ch=channel(c,ring,vibe)
        val open=activity(c,r,"call");val answer=activity(c,r,"answer")
        val n=Notification.Builder(c,ch).setSmallIcon(R.drawable.ic_milo).setContentTitle("Milo · Reminder").setContentText(r.title)
            .setContentIntent(open).setCategory(Notification.CATEGORY_REMINDER).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setTimeoutAfter(ringMs).setOnlyAlertOnce(true).setAutoCancel(false)
            .addAction(Notification.Action.Builder(null,"Answer",answer).build())
            .addAction(Notification.Action.Builder(null,"Decline",decline(c,r)).build())
        if(p.getBoolean("fullscreen",false)&&(Build.VERSION.SDK_INT<34||manager(c).canUseFullScreenIntent()))n.setFullScreenIntent(open,true)
        val built=n.build()
        if(ring||vibe)built.flags=built.flags or Notification.FLAG_INSISTENT
        manager(c).notify(notificationId(id),built)
        WorkManager.getInstance(c).enqueueUniqueWork("milo-timeout-"+id,ExistingWorkPolicy.REPLACE,OneTimeWorkRequestBuilder<TimeoutWorker>().setInitialDelay(ringMs,TimeUnit.MILLISECONDS).setInputData(workDataOf("id" to id)).build())
        handler.postDelayed({timeout(c.applicationContext,id)},ringMs+100)
        return id
    }
    fun postSilent(c:Context,r:Reminder){
        silentChannel(c);if(!allowed(c))return
        val n=androidx.core.app.NotificationCompat.Builder(c,SILENT).setSmallIcon(R.drawable.ic_milo).setContentTitle(if(r.state=="missed")"Missed Milo reminder" else "Milo reminder")
            .setContentText(r.title).setContentIntent(activity(c,r,"read")).setSilent(true).setAutoCancel(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).setCategory(Notification.CATEGORY_REMINDER).build()
        manager(c).notify(notificationId(r.id),n)
    }
    @Synchronized fun timeout(c:Context,id:Long){
        val r=Db.get(c).find(id)?:return
        if(r.state!="ringing"||r.deadline>System.currentTimeMillis())return
        if(Db.get(c).change(id,setOf("ringing"),"missed")){manager(c).cancel(notificationId(id));Db.get(c).find(id)?.let{postSilent(c,it)}}
    }
    fun reconcile(c:Context){Db.get(c).active()?.let{if(it.deadline<=System.currentTimeMillis())timeout(c,it.id)}}
    @Synchronized fun answer(c:Context,id:Long):Boolean{
        val r=Db.get(c).find(id)?:return false
        if(r.account!="local-test"&&r.account!=Config.account(c))return false
        if(r.state=="declined"||r.state=="suppressed")return false
        Db.get(c).change(id,setOf("ringing","silent","missed"),"answered")
        manager(c).cancel(notificationId(id));WorkManager.getInstance(c).cancelUniqueWork("milo-timeout-"+id)
        return true
    }
    @Synchronized fun reject(c:Context,id:Long){
        val db=Db.get(c);val r=db.find(id)?:return
        if(r.account!="local-test"&&r.account!=Config.account(c))return
        if(db.change(id,setOf("ringing","missed","silent"),"declined")){
            Config.silence(c);manager(c).cancel(notificationId(id));WorkManager.getInstance(c).cancelUniqueWork("milo-timeout-"+id)
        }
    }
    fun disconnect(c:Context,account:String){
        Db.get(c).active()?.takeIf{it.account==account}?.let{Db.get(c).change(it.id,setOf("ringing"),"missed");manager(c).cancel(notificationId(it.id))}
        for(r in Db.get(c).history(account))if(r.account==account)manager(c).cancel(notificationId(r.id))
    }
}
class TimeoutWorker(c:Context,p:WorkerParameters):Worker(c,p){
    override fun doWork():Result{Alerts.timeout(applicationContext,inputData.getLong("id",-1));return Result.success()}
}
class ReminderAction:BroadcastReceiver(){
    override fun onReceive(c:Context,i:Intent){if(i.action=="decline")Alerts.reject(c,i.getLongExtra("id",-1))}
}
