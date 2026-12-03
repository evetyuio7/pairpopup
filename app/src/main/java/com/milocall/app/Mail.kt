package com.milocall.app

import android.accounts.Account
import android.content.Context
import android.util.Base64
import androidx.work.*
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import org.json.JSONObject
import java.net.*
import java.io.IOException
import java.util.concurrent.TimeUnit

object Mail {
    const val SCOPE="https://www.googleapis.com/auth/gmail.readonly"
    fun request(account:String=""):AuthorizationRequest {
        val b=AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE)))
        if(account.isNotBlank())b.setAccount(Account(account,"com.google"))
        return b.build()
    }
    class HttpError(val status:Int):IOException("Gmail HTTP "+status)
    fun get(token:String,path:String):JSONObject{
        val c=URL("https://gmail.googleapis.com/gmail/v1/users/me/"+path).openConnection() as HttpURLConnection
        try{
            c.requestMethod="GET";c.connectTimeout=15000;c.readTimeout=20000;c.instanceFollowRedirects=false
            c.setRequestProperty("Authorization","Bearer "+token)
            val status=c.responseCode
            if(status !in 200..299)throw HttpError(status)
            return JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).use{it.readText()})
        }finally{c.disconnect()}
    }
    fun profile(token:String)=get(token,"profile").getString("emailAddress")
    fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
    fun header(p:JSONObject,name:String):String {
        val hs=p.optJSONArray("headers")?:return ""
        for(i in 0 until hs.length()){val h=hs.optJSONObject(i)?:continue;if(h.optString("name").equals(name,true))return h.optString("value")}
        return ""
    }
    fun text(token:String,id:String,p:JSONObject,depth:Int=0):String? {
        if(depth>20)return null
        if(p.optString("mimeType").equals("text/plain",true) && p.optString("filename").isBlank()){
            val b=p.optJSONObject("body")?:return null
            var data=b.optString("data")
            if(data.isBlank()&&b.optString("attachmentId").isNotBlank())data=get(token,"messages/"+enc(id)+"/attachments/"+enc(b.getString("attachmentId"))).optString("data")
            if(data.isBlank())return ""
            val cs=Regex("charset\\s*=\\s*[\"']?([^;\"'\\s]+)",RegexOption.IGNORE_CASE).find(header(p,"Content-Type"))?.groupValues?.get(1)
            val charset=try{if(cs==null)Charsets.UTF_8 else charset(cs)}catch(_:Exception){Charsets.UTF_8}
            return String(Base64.decode(data,Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),charset)
        }
        val parts=p.optJSONArray("parts")?:return null
        val out=mutableListOf<String>()
        for(i in 0 until parts.length()){val child=parts.optJSONObject(i)?:continue;val t=text(token,id,child,depth+1);if(!t.isNullOrBlank())out.add(t)}
        return out.takeIf{it.isNotEmpty()}?.joinToString("\n\n")
    }
    fun ids(token:String):List<String>{
        val out=mutableListOf<String>();var next=""
        // Search a broad enough Gmail subject query, then verify exact literal header in Kotlin.
        do {
            val path="messages?maxResults=100&q="+enc("is:unread subject:MILO_CALL_V1")+(if(next.isBlank())"" else "&pageToken="+enc(next))
            val j=get(token,path);val a=j.optJSONArray("messages")
            if(a!=null)for(i in 0 until a.length())out.add(a.getJSONObject(i).getString("id"))
            next=j.optString("nextPageToken")
        }while(next.isNotBlank()&&out.size<2000)
        return out
    }
}
object Poll {
    fun schedule(c:Context){
        val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val work=PeriodicWorkRequestBuilder<MailWorker>(15,TimeUnit.MINUTES).setConstraints(constraints).build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork("milo-poll",ExistingPeriodicWorkPolicy.KEEP,work)
    }
    fun now(c:Context){
        val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        WorkManager.getInstance(c).enqueueUniqueWork("milo-manual",ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<MailWorker>().setConstraints(constraints).build())
    }
    fun stop(c:Context){val w=WorkManager.getInstance(c);w.cancelUniqueWork("milo-poll");w.cancelUniqueWork("milo-manual")}
}
class MailWorker(c:Context,p:WorkerParameters):Worker(c,p){
    companion object {private val mutex=Any()}
    override fun doWork():Result=synchronized(mutex){
        val c=applicationContext;val account=Config.account(c)
        if(account.isBlank())return@synchronized Result.success()
        try{
            Alerts.reconcile(c)
            if(!Alerts.allowed(c)){Config.status(c,"Enable notifications before polling");return@synchronized Result.success()}
            val client=Identity.getAuthorizationClient(c)
            val a=Tasks.await(client.authorize(Mail.request(account)),45,TimeUnit.SECONDS)
            if(a.hasResolution()||a.accessToken.isNullOrBlank()){Config.status(c,"Gmail needs reconnection");return@synchronized Result.success()}
            val token=a.accessToken!!
            if(!Mail.profile(token).equals(account,true)){Config.status(c,"Account changed; reconnect Gmail");return@synchronized Result.success()}
            var count=0;val db=Db.get(c)
            for(id in Mail.ids(token).asReversed()){
                if(isStopped||Config.account(c)!=account)break
                if(db.seen(account,id))continue
                val m=Mail.get(token,"messages/"+Mail.enc(id)+"?format=full")
                val payload=m.optJSONObject("payload")?:continue
                val title=Rules.title(Mail.header(payload,"Subject"))?:continue
                val received=m.optString("internalDate").toLongOrNull()?:System.currentTimeMillis()
                if(Config.account(c)!=account||isStopped)break
                if(Config.silenced(c)||Config.wasSilenced(c,received)){
                    db.insert(account,id,title,"",received,"suppressed",0);continue
                }
                val sender=Config.p(c).getString("sender","").orEmpty().trim()
                if(sender.isNotBlank()){
                    val from=Mail.header(payload,"From").trim()
                    val address=Regex("<([^<>]+)>").find(from)?.groupValues?.get(1)?:from
                    if(!address.equals(sender,true)){db.insert(account,id,title,"",received,"suppressed",0);continue}
                }
                val body=Mail.text(token,id,payload)?:"No plain-text reminder body was supplied."
                if(Config.account(c)!=account||isStopped)break
                Alerts.deliver(c,account,id,title,body,received);count++
            }
            Config.status(c,"Checked Gmail · "+count+" new reminders")
            Result.success()
        }catch(e:Mail.HttpError){
            Config.status(c,if(e.status==401||e.status==403)"Gmail authorization needs attention" else "Gmail temporarily unavailable")
            if(e.status==401||e.status==403)Result.success()else Result.retry()
        }catch(e:Exception){Config.status(c,"Could not check Gmail; retry or reconnect");Result.retry()}
    }
}
