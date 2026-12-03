package com.milocall.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.widget.*
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.AuthorizationResult
import java.security.MessageDigest
import java.text.DateFormat
import java.util.*

class MainActivity:Activity(){
    private lateinit var root:LinearLayout
    private lateinit var status:TextView
    private lateinit var history:LinearLayout
    private val handler=Handler(Looper.getMainLooper())
    private val refresh=object:Runnable{override fun run(){update();handler.postDelayed(this,2000)}}
    private var signature=""
    override fun onCreate(b:Bundle?){super.onCreate(b);window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);render()}
    override fun onResume(){super.onResume();Alerts.reconcile(this);handler.removeCallbacks(refresh);handler.post(refresh)}
    override fun onPause(){handler.removeCallbacks(refresh);super.onPause()}
    private fun p()=Config.p(this)
    private fun setting(name:String,key:String,default:Boolean){
        val sw=Switch(this).apply{text=name;setTextColor(UI.FG);isChecked=p().getBoolean(key,default);setOnCheckedChangeListener{_,on->p().edit().putBoolean(key,on).apply()}}
        UI.add(root,sw)
    }
    private fun render(){
        root=UI.root(this);UI.add(root,UI.text(this,"Milo Call",34,UI.FG,true),0)
        UI.note(root,"Email-triggered reminders · no server")
        status=UI.text(this,"",15,UI.FG).apply{background=UI.bg(UI.CARD,18,this@MainActivity);setPadding(UI.dp(this@MainActivity,14),UI.dp(this@MainActivity,14),UI.dp(this@MainActivity,14),UI.dp(this@MainActivity,14))}
        UI.add(root,status)
        UI.button(root,"Connect / reconnect Gmail",true){connect()}
        UI.button(root,"Check now"){if(Config.account(this).isBlank())UI.toast(this,"Connect Gmail first")else{Config.status(this,"Check queued");Poll.now(this);update()}}
        UI.button(root,"Cancel silence early"){Config.unsilence(this);update()}
        UI.button(root,"Disconnect Gmail"){val old=Config.account(this);p().edit().remove("account").commit();Poll.stop(this);Alerts.disconnect(this,old);Config.status(this,"Disconnected");update();UI.toast(this,"Remove access in your Google Account if desired")}
        UI.section(root,"TEST")
        UI.note(root,"Email yourself using subject: "+Rules.MARKER+" Test reminder. Use a plain-text body. Only the exact subject marker is accepted.")
        UI.button(root,"Preview call screen (no ring)"){startActivity(Intent(this,CallActivity::class.java).putExtra("preview",true))}
        UI.button(root,"Send local test reminder"){if(!Alerts.allowed(this)){UI.toast(this,"Enable notifications first");return@button};val id=Alerts.deliver(this,"local-test",UUID.randomUUID().toString(),"Test reminder","This is a local test. No Gmail connection is required.",System.currentTimeMillis());UI.toast(this,if(id>0)"Test processed using current quiet-hours rules" else "Test unavailable");update()}
        UI.section(root,"SETTINGS")
        setting("Ringtone", "ringtone",true);setting("Vibration","vibration",true);setting("Allow full-screen urgent reminder UI (if Android permits)","fullscreen",false)
        UI.button(root,"Notification permission / settings"){if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),7)else openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))}
        UI.button(root,"Full-screen reminder permission"){if(Build.VERSION.SDK_INT>=34)openSettings(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,Uri.parse("package:"+packageName)))else UI.toast(this,"Not separately required on this Android version")}
        UI.button(root,"Battery optimization settings"){openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))}
        UI.note(root,"Background checks are approximately every 15 minutes; Android may defer them. Quiet hours use Tokyo time: weekdays 08–16 and 18–19:30, Friday 17–18, every night 22–07. Decline silences reminders until local midnight.")
        val chat=EditText(this).apply{hint="https://…";setSingleLine(true);setText(p().getString("chat",""));inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI}
        UI.note(root,"Open chat URL (optional)");UI.add(root,chat);UI.button(root,"Save chat URL"){val s=chat.text.toString().trim();val u=Uri.parse(s);if(s.isNotEmpty()&&(u.scheme!="https"||u.host.isNullOrBlank()))UI.toast(this,"Enter an HTTPS URL")else{p().edit().putString("chat",s).apply();UI.toast(this,"Saved")}}
        val sender=EditText(this).apply{hint="Optional sender email";setSingleLine(true);setText(p().getString("sender",""));inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS}
        UI.note(root,"Optional sender filter: only accept reminders from this address as well as the exact marker.");UI.add(root,sender);UI.button(root,"Save sender filter"){p().edit().putString("sender",sender.text.toString().trim()).apply();UI.toast(this,"Saved")}
        UI.section(root,"HISTORY");history=LinearLayout(this).apply{orientation=1};UI.add(root,history)
        UI.section(root,"GMAIL OAUTH SETUP");UI.note(root,"Register an Android OAuth client with package com.milocall.app and this APK certificate SHA-1. Enable Gmail API and add your account as a test user if applicable.")
        val sha=fingerprint();UI.note(root,sha);UI.button(root,"Copy SHA-1"){getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("SHA-1",sha));UI.toast(this,"Copied")}
        UI.note(root,"Read-only Gmail scope. Emails are not marked read, sent, or deleted. Reminder text and handled IDs remain in private local storage.")
        update()
    }
    private fun fingerprint():String=try{val info=packageManager.getPackageInfo(packageName,PackageManager.GET_SIGNING_CERTIFICATES);val cert=info.signingInfo!!.apkContentsSigners.first().toByteArray();MessageDigest.getInstance("SHA-1").digest(cert).joinToString(":"){String.format(Locale.ROOT,"%02X",it.toInt() and 255)}}catch(_:Exception){"Unavailable"}
    private fun update(){
        if(!::status.isInitialized)return
        Alerts.reconcile(this)
        val a=Config.account(this);val sil=Config.silenced(this);val q=Rules.quiet()
        val f=if(Build.VERSION.SDK_INT>=34)getSystemService(NotificationManager::class.java).canUseFullScreenIntent()else true
        status.text=(if(a.isBlank())"Gmail · Not connected"else"Gmail · "+a)+"\n"+(if(sil)"Silenced until midnight"else"Reminders active")+"\n"+(if(q)"Quiet hours · silent only"else"Ringing window active")+"\n"+(if(Alerts.allowed(this))"Notifications enabled"else"Notifications disabled")+" · Full screen "+(if(f)"available"else"restricted")+"\n"+p().getString("status","Not checked yet")
        val list=Db.get(this).history(a);val sig=list.joinToString("|"){it.id.toString()+":"+it.state}
        if(sig==signature&&history.childCount>0)return
        signature=sig;history.removeAllViews()
        if(list.isEmpty()){UI.note(history,"No reminders yet");return}
        for(r in list){val date=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(r.time));UI.button(history,r.title+"\n"+date+" · "+r.state.replaceFirstChar{it.uppercase()}){startActivity(Intent(this,ReminderActivity::class.java).putExtra("id",r.id).putExtra("history",true))}}
    }
    private fun openSettings(i:Intent){try{startActivity(i)}catch(_:Exception){UI.toast(this,"Setting unavailable on this phone")}}
    private fun connect(){
        Config.status(this,"Requesting Google authorization");update()
        Identity.getAuthorizationClient(this).authorize(Mail.request(Config.account(this))).addOnSuccessListener{r->
            if(r.hasResolution()){try{startIntentSenderForResult(r.pendingIntent!!.intentSender,101,null,0,0,0)}catch(_:Exception){Config.status(this,"Unable to open consent");update()}}
            else complete(r)
        }.addOnFailureListener{Config.status(this,"Google authorization failed. Check OAuth client and test-user access.");update()}
    }
    override fun onActivityResult(req:Int,res:Int,data:Intent?){super.onActivityResult(req,res,data);if(req==101){if(res!=RESULT_OK||data==null){Config.status(this,"Consent canceled");update();return};try{complete(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data))}catch(_:Exception){Config.status(this,"Consent failed; check OAuth configuration");update()}}}
    private fun complete(r:AuthorizationResult){
        val token=r.accessToken
        if(token.isNullOrBlank()){Config.status(this,"No Gmail token returned");update();return}
        Thread{try{val account=Mail.profile(token);runOnUiThread{if(isFinishing)return@runOnUiThread;val old=Config.account(this);if(old!=account){Poll.stop(this);Alerts.disconnect(this,old)};p().edit().putString("account",account).commit();Config.status(this,"Gmail connected");Poll.schedule(this);Poll.now(this);update()}}catch(_:Exception){runOnUiThread{Config.status(this,"Gmail API unavailable; enable Gmail API in Google Cloud");update()}}}.start()
    }
}
