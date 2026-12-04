package com.milocall.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.widget.*
import java.text.DateFormat
import java.util.*

class MainActivity:Activity(){
    private lateinit var root:LinearLayout
    private lateinit var status:TextView
    private lateinit var history:LinearLayout
    private val handler=Handler(Looper.getMainLooper())
    private val refresh=object:Runnable{override fun run(){update();handler.postDelayed(this,2000)}}
    private var signature=""
    override fun onCreate(b:Bundle?){super.onCreate(b);window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);val w=androidx.work.WorkManager.getInstance(this);w.cancelUniqueWork("milo-poll");w.cancelUniqueWork("milo-manual");p().edit().remove("account").remove("sender").apply();render()}
    override fun onResume(){super.onResume();Protocol.expire(this);Alerts.reconcile(this);handler.removeCallbacks(refresh);handler.post(refresh)}
    override fun onPause(){handler.removeCallbacks(refresh);super.onPause()}
    private fun p()=Config.p(this)
    private fun setting(name:String,key:String,default:Boolean){
        val sw=Switch(this).apply{text=name;setTextColor(UI.FG);isChecked=p().getBoolean(key,default);setOnCheckedChangeListener{_,on->p().edit().putBoolean(key,on).apply();if(key=="listening"&&!on){Protocol.clear(this@MainActivity);Config.status(this@MainActivity,"Listening paused")}}}
        UI.add(root,sw)
    }
    private fun render(){
        root=UI.root(this);UI.add(root,UI.text(this,"Milo Call",34,UI.FG,true),0)
        UI.note(root,"Notification-triggered reminders · offline")
        status=UI.text(this,"",15,UI.FG).apply{background=UI.bg(UI.CARD,18,this@MainActivity);setPadding(UI.dp(this@MainActivity,14),UI.dp(this@MainActivity,14),UI.dp(this@MainActivity,14),UI.dp(this@MainActivity,14))}
        UI.add(root,status)
        UI.button(root,"Grant notification access",true){openSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))}
        UI.button(root,"Choose source app (Muse / Milo)"){chooseSource()}
        setting("Listen for Milo triggers","listening",true)
        UI.button(root,"Cancel silence early"){Config.unsilence(this);update()}
        UI.button(root,"Cancel pending reminder"){Protocol.clear(this);Config.status(this,"Pending reminder cleared");update()}
        UI.section(root,"TWO-MESSAGE PROTOCOL")
        UI.note(root,"1. "+Marker.CALL+"\n2. "+Marker.CONTENT+" followed by reminder text, within 60 seconds. Also accepts [[MILOCALLV1]] and [[MILOCONTENTV1]] without underscores, including both markers in one notification. Markers must start the notification text. Only the selected source app is inspected.")
        UI.button(root,"Preview call screen (no ring)"){startActivity(Intent(this,CallActivity::class.java).putExtra("preview",true))}
        UI.button(root,"Send local test reminder"){if(!Alerts.allowed(this)){UI.toast(this,"Enable notifications first");return@button};val id=Alerts.deliver(this,"local-test",UUID.randomUUID().toString(),"Test reminder","This is a local test. No account connection is required.",System.currentTimeMillis());UI.toast(this,if(id>0)"Test processed using current quiet-hours rules" else "Test unavailable");update()}
        UI.section(root,"SETTINGS")
        setting("Ringtone", "ringtone",true);setting("Vibration","vibration",true);setting("Allow full-screen urgent reminder UI (if Android permits)","fullscreen",false)
        UI.button(root,"Notification permission / settings"){if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),7)else openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))}
        UI.button(root,"Full-screen reminder permission"){if(Build.VERSION.SDK_INT>=34)openSettings(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,Uri.parse("package:"+packageName)))else UI.toast(this,"Not separately required on this Android version")}
        UI.button(root,"Battery optimization settings"){openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))}
        UI.note(root,"Notifications are processed when Android delivers them. Quiet hours use Tokyo time: weekdays 08–16 and 18–19:30, Friday 17–18, every night 22–07. Decline silences reminders until local midnight.")
        val chat=EditText(this).apply{hint="https://…";setSingleLine(true);setText(p().getString("chat",""));inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI}
        UI.note(root,"Open chat URL (optional)");UI.add(root,chat);UI.button(root,"Save chat URL"){val s=chat.text.toString().trim();val u=Uri.parse(s);if(s.isNotEmpty()&&(u.scheme!="https"||u.host.isNullOrBlank()))UI.toast(this,"Enter an HTTPS URL")else{p().edit().putString("chat",s).apply();UI.toast(this,"Saved")}}
        UI.section(root,"HISTORY");history=LinearLayout(this).apply{orientation=1};UI.add(root,history)
        UI.note(root,"No inbox access, no OAuth, no network. Other apps and non-marker notification contents are ignored. Only matched reminders are stored locally.")
        update()
    }
    private fun update(){
        if(!::status.isInitialized)return
        Alerts.reconcile(this)
        val a=Config.account(this);val sil=Config.silenced(this);val q=Rules.quiet()
        val f=if(Build.VERSION.SDK_INT>=34)getSystemService(NotificationManager::class.java).canUseFullScreenIntent()else true
        status.text="Source · "+sourceLabel()+"\n"+(if(!p().getBoolean("listening",true))"Listening paused\n"else"")+(if(MiloListener.connected)"Listener connected"else if(MiloListener.granted(this))"Access granted · waiting for listener"else"Notification access required")+"\n"+(if(Protocol.pending(this))"Waiting for reminder content\n"else"")+(if(sil)"Silenced until midnight"else"Reminders active")+"\n"+(if(q)"Quiet hours · silent only"else"Ringing window active")+"\n"+(if(Alerts.allowed(this))"Notifications enabled"else"Notifications disabled")+" · Full screen "+(if(f)"available"else"restricted")+"\n"+p().getString("status","Not checked yet")
        val list=Db.get(this).history(a);val sig=list.joinToString("|"){it.id.toString()+":"+it.state}
        if(sig==signature&&history.childCount>0)return
        signature=sig;history.removeAllViews()
        if(list.isEmpty()){UI.note(history,"No reminders yet");return}
        for(r in list){val date=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(r.time));UI.button(history,r.title+"\n"+date+" · "+r.state.replaceFirstChar{it.uppercase()}){startActivity(Intent(this,ReminderActivity::class.java).putExtra("id",r.id).putExtra("history",true))}}
    }
    private fun openSettings(i:Intent){try{startActivity(i)}catch(_:Exception){UI.toast(this,"Setting unavailable on this phone")}}
    private fun sourceLabel():String {
        val pkg=Config.source(this);if(pkg.isBlank())return "Not selected"
        return try{packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg,0)).toString()}catch(_:Exception){pkg}
    }
    private fun chooseSource(){
        val pm=packageManager
        val apps=pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
            .filter{it.activityInfo.packageName!=packageName}
            .filter{val p=it.activityInfo.packageName.lowercase();!listOf("familylink","parental","digitalwellbeing","devicepolicy","com.android.settings","com.android.systemui").any{p.contains(it)}}
            .distinctBy{it.activityInfo.packageName}.sortedBy{it.loadLabel(pm).toString().lowercase()}
        if(apps.isEmpty()){UI.toast(this,"No source apps found");return}
        val labels=apps.map{it.loadLabel(pm).toString()+" · "+it.activityInfo.packageName}.toTypedArray()
        AlertDialog.Builder(this).setTitle("Select Milo's notification app").setItems(labels){_,i->
            Protocol.clear(this);p().edit().putString("source_package",apps[i].activityInfo.packageName).apply()
            Config.status(this,"Source selected · waiting for trigger");update()
        }.setNegativeButton("Cancel",null).show()
    }
}
