package com.milocall.app

import android.app.*
import android.content.*
import android.os.*
import android.view.*
import android.widget.*

class CallActivity:Activity(){
    private var id=-1L;private var preview=false
    private val h=Handler(Looper.getMainLooper())
    private var title:TextView?=null;private var subtitle:TextView?=null
    private val tick=object:Runnable{override fun run(){
        if(preview)return
        val r=Db.get(this@CallActivity).find(id)
        if(r==null||r.state=="declined"||r.state=="answered"||r.state=="suppressed"){finish();return}
        if(r.state=="ringing"&&r.deadline<=System.currentTimeMillis()){Alerts.timeout(this@CallActivity,id);finish();return}
        if(r.state!="ringing"){finish();return}
        title?.text=if(locked())"Private reminder"else r.title
        subtitle?.text=((r.deadline-System.currentTimeMillis()).coerceAtLeast(0)/1000+1).toString()+" seconds remaining"
        h.postDelayed(this,250)
    }}
    private fun locked()=getSystemService(KeyguardManager::class.java).isKeyguardLocked
    override fun onCreate(b:Bundle?){super.onCreate(b);window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);setShowWhenLocked(true);setTurnScreenOn(true);load(intent)}
    override fun onNewIntent(i:Intent){super.onNewIntent(i);setIntent(i);load(i)}
    private fun load(i:Intent){
        h.removeCallbacks(tick);id=i.getLongExtra("id",-1);preview=i.getBooleanExtra("preview",false)
        if(!preview){
            val r=Db.get(this).find(id)
            if(r==null||(r.account!="local-test"&&r.account!=Config.account(this))){finish();return}
            if(i.action=="answer"){answer();return}
            if(r.state!="ringing"){startActivity(Intent(this,ReminderActivity::class.java).putExtra("id",id));finish();return}
        }
        val root=UI.root(this,false);root.gravity=Gravity.CENTER
        UI.add(root,UI.text(this,if(preview)"PREVIEW · NO RING" else "INCOMING REMINDER",13,UI.BLUE,true).apply{gravity=Gravity.CENTER})
        val avatar=UI.text(this,"M",58,UI.BG,true).apply{gravity=Gravity.CENTER;background=UI.bg(UI.BLUE,60,this@CallActivity)}
        root.addView(avatar,LinearLayout.LayoutParams(UI.dp(this,108),UI.dp(this,108)).apply{gravity=Gravity.CENTER;topMargin=UI.dp(this@CallActivity,25);bottomMargin=UI.dp(this@CallActivity,16)})
        UI.add(root,UI.text(this,"Milo",40,UI.FG,true).apply{gravity=Gravity.CENTER})
        title=UI.text(this,if(preview)"Example reminder"else if(locked())"Private reminder"else Db.get(this).find(id)?.title.orEmpty(),20).apply{gravity=Gravity.CENTER};UI.add(root,title!!)
        subtitle=UI.text(this,if(preview)"This preview does not affect silence settings"else "Reminder",14,UI.SUB).apply{gravity=Gravity.CENTER};UI.add(root,subtitle!!)
        UI.button(root,"Answer",true){if(preview)finish()else answer()}
        UI.button(root,"Decline"){if(!preview)Alerts.reject(this,id);finish()}
        UI.note(root,"An app reminder, not a phone call.")
        if(!preview)h.post(tick)
    }
    private fun answer(){
        if(!Alerts.answer(this,id)){finish();return}
        h.removeCallbacks(tick)
        setShowWhenLocked(false);setTurnScreenOn(false)
        startActivity(Intent(this,ReminderActivity::class.java).putExtra("id",id));finish()
    }
    override fun onDestroy(){h.removeCallbacksAndMessages(null);super.onDestroy()}
}
class ReminderActivity:Activity(){
    private var id=-1L;private var history=false
    override fun onCreate(b:Bundle?){super.onCreate(b);window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);id=intent.getLongExtra("id",-1);history=intent.getBooleanExtra("history",false)}
    override fun onResume(){super.onResume();render()}
    private fun render(){
        val root=UI.root(this)
        if(getSystemService(KeyguardManager::class.java).isKeyguardLocked){UI.add(root,UI.text(this,"Unlock normally to read your reminder.",20));UI.button(root,"Done"){finish()};return}
        val r=Db.get(this).find(id)
        if(r==null||(r.account!="local-test"&&r.account!=Config.account(this))||r.state=="suppressed"){UI.add(root,UI.text(this,"Reminder unavailable",24));UI.button(root,"Done"){finish()};return}
        if(!history)Alerts.answer(this,id)
        UI.section(root,"MILO REMINDER");UI.add(root,UI.text(this,r.title,28,UI.FG,true));UI.add(root,UI.text(this,r.body,17,UI.FG))
        UI.button(root,"Open Milo",true){
            if(getSystemService(KeyguardManager::class.java).isKeyguardLocked)return@button
            val pkg=Config.source(this)
            if(pkg.isBlank()){UI.toast(this,"Select Muse as the source app in Milo Call");return@button}
            val launch=packageManager.getLaunchIntentForPackage(pkg)
            if(launch==null){UI.toast(this,"Selected app is unavailable");return@button}
            try{startActivity(launch);finish()}catch(_:Exception){UI.toast(this,"Android could not open the selected app")}
        }
        UI.button(root,"Done"){finish()}
    }
    override fun onPause(){setContentView(LinearLayout(this));super.onPause()}
}
