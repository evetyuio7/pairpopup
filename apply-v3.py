#!/usr/bin/env python3
"""Apply V3 to the verified V2 source tree without editing original Bluetooth files."""
from pathlib import Path
import hashlib
j=Path("app/src/main/java/com/pairpulse/app")
protected={p:hashlib.sha256(p.read_bytes()).digest() for p in (j/"MainActivity.java",j/"MonitorService.java")}
def edit(p,old,new):
    p=Path(p)
    s=p.read_text()
    assert s.count(old)==1, (str(p),old[:90],s.count(old))
    p.write_text(s.replace(old,new,1))
def java(name,source):
    (j/(name+".java")).write_text(source.strip()+"\n")
edit("app/build.gradle","versionCode 2; versionName '2.0'","versionCode 3; versionName '3.0'")
m=Path("app/src/main/AndroidManifest.xml")
edit(m,' <application android:label="PulseOS"', ''' <uses-permission android:name="android.permission.NFC"/>
 <uses-feature android:name="android.hardware.nfc" android:required="false"/>
 <application android:label="PulseOS"''')
edit(m,' <activity android:name=".MainActivity"', ''' <activity android:name=".IslandSettings" android:exported="false"/>
 <activity android:name=".NfcSetup" android:exported="false"/>
 <activity android:name=".NfcArrival" android:exported="true" android:excludeFromRecents="true" android:theme="@android:style/Theme.Translucent.NoTitleBar">
   <intent-filter><action android:name="android.nfc.action.NDEF_DISCOVERED"/><category android:name="android.intent.category.DEFAULT"/><data android:mimeType="application/vnd.pairpulse.motion"/></intent-filter>
 </activity>
 <activity android:name=".MainActivity"''')
p=j/"PulseOverlay.java"
edit(p,"p.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;p.y=dp(36);","p.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;p.y=dp(24);")
edit(p,"v.setTranslationY(-dp(100));","v.setTranslationY(dp(175));")
edit(p,"new DecelerateInterpolator(2.2f)","new OvershootInterpolator(.68f)")
edit(p,"m.play(speed);close=()->hide();","m.play(speed);for(int ix=2;ix<v.getChildCount();ix++){View child=v.getChildAt(ix);child.setAlpha(0);child.setTranslationY(dp(12));child.animate().alpha(1).translationY(0).setStartDelay(70L*(ix-1)).setDuration(Math.max(200,speed/2)).setInterpolator(new DecelerateInterpolator()).start();}close=()->hide();")
edit(p,"translationY(-dp(90)).scaleX(.96f).scaleY(.96f).setDuration(240)","translationY(dp(175)).scaleX(.96f).scaleY(.96f).setInterpolator(new AccelerateInterpolator(1.3f)).setDuration(260)")
edit(p,'case "rotation":c.rotate','''case "nfc":
 stroke((color&0xffffff)|0x33000000,2);c.drawCircle(0,0,38+14*f,p);
 stroke(color,4);c.drawRoundRect(-31,-39,31,39,9,9,p);
 for(int q=0;q<3;q++){float r=10+q*9;stroke((color&0xffffff)|((int)(255*Math.min(1,Math.max(0,f*3-q)))<<24),3);c.drawArc(-r,-r,r,r,-48,96,false,p);}
 fill(color);c.drawCircle(0,0,4,p);break;
 case "rotation":c.rotate''')
p=j/"PulseService.java"
edit(p,"PulseOverlay overlay; int level","PulseOverlay overlay; Island island; int level")
edit(p,"overlay=new PulseOverlay(this);orientation","overlay=new PulseOverlay(this);island=new Island(this);orientation")
edit(p,'String p=i.getStringExtra("preview");if(p!=null)preview(p);','''String p=i.getStringExtra("preview");if(p!=null){if("nfc".equals(p))overlay.show("nfc","NFC detected","Preview · no tag read", -1);else preview(p);}
 if(i.getBooleanExtra("nfc_event",false)){String label=i.getStringExtra("nfc_label");emit("nfc",label==null?"NFC detected":label,"PulseOS tag detected",-1);}''')
edit(p,"if(overlay!=null)overlay.clear();if(registered)","if(island!=null)island.destroy();if(overlay!=null)overlay.clear();if(registered)")
p=j/"Dashboard.java"
edit(p,"SYSTEM MOTION STUDIO  /  V2","SYSTEM MOTION STUDIO  /  V3")
edit(p,' header("PRIVACY");',''' header("NFC & DYNAMIC ISLAND");LinearLayout extras=panel();
 toggle(extras,"NFC detection","nfc",PulsePrefs.p(this).getBoolean("nfc",true));
 button(extras,"Set up or scan NFC tags",()->open(new Intent(this,NfcSetup.class)));
 button(extras,"Preview NFC animation",()->start("nfc",false));
 button(extras,"Dynamic Island · visual editor",()->open(new Intent(this,IslandSettings.class)));
 header("PRIVACY");''')
edit(p,"Volume, NFC, Dynamic Island and file sharing are excluded.","Media Island optionally reads the current media session, locally only. NFC detects dedicated PulseOS tags. Volume and file sharing remain excluded.")
java("Island", r'''
package com.pairpulse.app;
import android.animation.ValueAnimator;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.util.List;

final class Island {
    final PulseService s;
    final WindowManager wm;
    final Handler h=new Handler(Looper.getMainLooper());
    LinearLayout view, controls;
    TextView title, detail, play;
    WindowManager.LayoutParams lp;
    MediaController controller;
    ValueAnimator motion;
    boolean expanded, playing;
    String signature="";
    final Runnable tick=new Runnable(){public void run(){update();h.postDelayed(this,1100);}};
    Island(PulseService s){this.s=s;wm=s.getSystemService(WindowManager.class);h.post(tick);}
    int dp(float n){return Math.round(n*s.getResources().getDisplayMetrics().density);}
    android.content.SharedPreferences pref(){return PulsePrefs.p(s);}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    TextView text(String t,int size,int color){TextView v=new TextView(s);v.setText(t);v.setTextSize(size);v.setTextColor(color);v.setGravity(Gravity.CENTER);v.setSingleLine(true);v.setEllipsize(android.text.TextUtils.TruncateAt.END);return v;}
    void update(){
        try{
            if(!pref().getBoolean("island",false)||!Settings.canDrawOverlays(s)||!s.getSystemService(PowerManager.class).isInteractive()||s.getSystemService(KeyguardManager.class).isKeyguardLocked()){remove();return;}
            controller=null;playing=false;
            String name="",sub="";
            if(pref().getBoolean("island_media",true)){
                try{
                    List<MediaController> sessions=s.getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(s,PulseNotifications.class));
                    for(MediaController c:sessions){PlaybackState ps=c.getPlaybackState();if(ps!=null&&ps.getState()==PlaybackState.STATE_PLAYING){controller=c;break;}}
                    if(controller==null&&pref().getBoolean("island_paused",true))for(MediaController c:sessions){PlaybackState ps=c.getPlaybackState();if(ps!=null&&ps.getState()==PlaybackState.STATE_PAUSED){controller=c;break;}}
                    if(controller!=null){
                        PlaybackState ps=controller.getPlaybackState();playing=ps!=null&&ps.getState()==PlaybackState.STATE_PLAYING;
                        MediaMetadata md=controller.getMetadata();
                        name=md==null?null:md.getString(MediaMetadata.METADATA_KEY_TITLE);
                        sub=md==null?null:md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                        if(name==null||name.trim().isEmpty())name="Media playback";
                        if(sub==null||sub.trim().isEmpty())sub=playing?"Playing":"Paused";
                    }
                }catch(SecurityException ignored){}
            }
            if(controller==null&&pref().getBoolean("island_charge",true)&&s.plugged){name="Charging  "+(s.level<0?"":s.level+"%");sub="Power connected";}
            if(name.isEmpty()&&pref().getBoolean("island_idle",false)){name="PulseOS";sub="No active media";}
            if(name.isEmpty()){remove();return;}
            if(view==null)create();
            if(view==null)return;
            String sig=name+"\n"+sub+"\n"+playing+"\n"+(controller!=null)+"\n"+PulsePrefs.accent(s);
            if(!sig.equals(signature)){signature=sig;title.setText((controller!=null?(playing?"♪  ":"Ⅱ  "):s.plugged?"⚡  ":"")+name);detail.setText(sub);play.setText(playing?"Ⅱ":"▶");title.setTextColor(PulsePrefs.accent(s));controls.setVisibility(expanded&&controller!=null?View.VISIBLE:View.GONE);}
            applyPosition(false);
        }catch(Exception ex){remove();}
    }
    void create(){
        LinearLayout v=new LinearLayout(s);v.setOrientation(1);v.setGravity(Gravity.CENTER);v.setPadding(dp(13),dp(4),dp(13),dp(4));v.setBackground(bg(0xff08090c,40));v.setElevation(dp(8));
        title=text("PulseOS",13,0xffeaf0ff);v.addView(title,new LinearLayout.LayoutParams(-1,dp(27)));
        detail=text("",12,0xffabb6ca);v.addView(detail,new LinearLayout.LayoutParams(-1,dp(20)));detail.setVisibility(View.GONE);
        controls=new LinearLayout(s);controls.setGravity(Gravity.CENTER);controls.setOrientation(0);
        TextView prev=control("◀◀",()->{if(controller!=null)controller.getTransportControls().skipToPrevious();});
        play=control("▶",()->{if(controller!=null){if(playing)controller.getTransportControls().pause();else controller.getTransportControls().play();}});
        TextView next=control("▶▶",()->{if(controller!=null)controller.getTransportControls().skipToNext();});
        controls.addView(prev,new LinearLayout.LayoutParams(0,dp(38),1));controls.addView(play,new LinearLayout.LayoutParams(0,dp(38),1));controls.addView(next,new LinearLayout.LayoutParams(0,dp(38),1));
        v.addView(controls,new LinearLayout.LayoutParams(-1,dp(40)));controls.setVisibility(View.GONE);
        v.setOnClickListener(w->{expanded=!expanded;detail.setVisibility(expanded?View.VISIBLE:View.GONE);controls.setVisibility(expanded&&controller!=null?View.VISIBLE:View.GONE);applyPosition(true);});
        title.setOnClickListener(w->v.performClick());
        v.setOnLongClickListener(w->{try{s.startActivity(new Intent(s,IslandSettings.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(Exception ignored){}return true;});
        lp=new WindowManager.LayoutParams(width(),height(),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;lp.x=dp(pref().getInt("island_x",0));lp.y=dp(pref().getInt("island_y",6));
        try{wm.addView(v,lp);view=v;v.setAlpha(0);v.setScaleX(.78f);v.animate().alpha(1).scaleX(1).setDuration(320).setInterpolator(new DecelerateInterpolator()).start();}catch(Exception ignored){view=null;}
    }
    TextView control(String t,Runnable run){TextView b=text(t,19,0xfff1f4ff);b.setOnClickListener(w->{try{run.run();}catch(Exception ignored){}h.postDelayed(()->update(),180);});return b;}
    int width(){return Math.max(dp(100),Math.min(s.getResources().getDisplayMetrics().widthPixels-dp(20),dp(expanded?pref().getInt("island_wide",310):pref().getInt("island_width",164))));}
    int height(){return dp(expanded?(controller==null?76:116):pref().getInt("island_height",38));}
    void applyPosition(boolean animate){
        if(view==null)return;
        int w=width(),ht=height();int x=dp(pref().getInt("island_x",0)),y=dp(pref().getInt("island_y",6));
        view.setAlpha(pref().getInt("island_alpha",100)/100f);
        if(motion!=null&&motion.isRunning()&&!animate)return;
        if(lp.width==w&&lp.height==ht&&lp.x==x&&lp.y==y)return;
        lp.x=x;lp.y=y;
        if(!animate){lp.width=w;lp.height=ht;wm.updateViewLayout(view,lp);return;}
        if(motion!=null)motion.cancel();final int sw=lp.width,sh=lp.height;
        motion=ValueAnimator.ofFloat(0,1);motion.setDuration(330);motion.setInterpolator(new DecelerateInterpolator(2f));
        motion.addUpdateListener(a->{if(view==null)return;float f=(float)a.getAnimatedValue();lp.width=Math.round(sw+(w-sw)*f);lp.height=Math.round(sh+(ht-sh)*f);try{wm.updateViewLayout(view,lp);}catch(Exception ignored){}});motion.start();
    }
    void remove(){if(motion!=null)motion.cancel();if(view!=null){try{wm.removeView(view);}catch(Exception ignored){}view=null;}signature="";expanded=false;controller=null;}
    void destroy(){h.removeCallbacksAndMessages(null);remove();}
}
''')
java("IslandSettings", r'''
package com.pairpulse.app;
import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public class IslandSettings extends Activity {
    LinearLayout root; Preview preview; boolean expanded;
    int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    android.content.SharedPreferences p(){return PulsePrefs.p(this);}
    TextView text(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xffeaf0fa);return t;}
    void button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->r.run());root.addView(b);}
    void toggle(String name,String key,boolean def){Switch sw=new Switch(this);sw.setText(name);sw.setTextColor(0xffeaf0fa);sw.setChecked(p().getBoolean(key,def));sw.setOnCheckedChangeListener((b,c)->{p().edit().putBoolean(key,c).apply();preview.invalidate();});root.addView(sw,new LinearLayout.LayoutParams(-1,dp(48)));}
    void slider(String label,String key,int min,int max,int def){TextView t=text(label+" · "+p().getInt(key,def),14);root.addView(t);SeekBar s=new SeekBar(this);s.setMax(max-min);s.setProgress(p().getInt(key,def)-min);s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int n,boolean user){int v=n+min;t.setText(label+" · "+v);if(user){p().edit().putInt(key,v).apply();preview.invalidate();}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});root.addView(s);}
    public void onCreate(Bundle b){super.onCreate(b);ScrollView sc=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(20),dp(20),dp(20),dp(32));root.setBackgroundColor(0xff11141b);sc.addView(root);setContentView(sc);
        root.addView(text("Dynamic Island",30));root.addView(text("Tap the live mock-up to expand it. Settings save immediately.",14));
        preview=new Preview();root.addView(preview,new LinearLayout.LayoutParams(-1,dp(235)));preview.setOnClickListener(v->{expanded=!expanded;preview.invalidate();});
        toggle("Enable Dynamic Island","island",false);
        toggle("Music and media controls","island_media",true);
        toggle("Keep visible when media is paused","island_paused",true);
        toggle("Charging status","island_charge",true);
        toggle("Show idle pill (also useful for alignment)","island_idle",false);
        slider("Collapsed width (dp)","island_width",110,250,164);slider("Collapsed height (dp)","island_height",36,60,38);slider("Expanded width (dp)","island_wide",220,370,310);slider("Vertical offset (dp)","island_y",0,90,6);slider("Horizontal offset (dp)","island_x",-70,70,0);slider("Opacity (%)","island_alpha",55,100,100);
        button("Grant media / notification access",()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        button("Start engine / show test pill",()->{if(!Settings.canDrawOverlays(this)){Toast.makeText(this,"Grant overlay permission in dashboard first",0).show();return;}p().edit().putBoolean("island",true).putBoolean("island_idle",true).apply();try{startForegroundService(new Intent(this,PulseService.class));}catch(Exception e){Toast.makeText(this,"Start engine from dashboard",0).show();}recreate();});
        button("Reset alignment",()->{p().edit().remove("island_width").remove("island_height").remove("island_wide").remove("island_x").remove("island_y").remove("island_alpha").apply();recreate();});
        root.addView(text("The top overlay uses the available Android app area; it may not cover the camera or system status bar. Media controls need notification access. It hides when the phone is locked.",13));
    }
    class Preview extends View{
        Paint a=new Paint(3);Preview(){super(IslandSettings.this);}
        protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();a.setColor(0xff222a38);c.drawRoundRect(0,dp(12),w,h-dp(12),dp(24),dp(24),a);
            float ratio=Math.min(1,w/dp(400));float pw=Math.min(w-dp(12),dp(expanded?p().getInt("island_wide",310):p().getInt("island_width",164))*ratio),ph=dp(expanded?116:p().getInt("island_height",38))*ratio;
            float x=w/2+dp(p().getInt("island_x",0))*ratio,y=dp(23)+dp(p().getInt("island_y",6))*ratio;
            x=Math.max(pw/2,Math.min(w-pw/2,x));a.setColor(0xff08090c);a.setAlpha(p().getInt("island_alpha",100)*255/100);c.drawRoundRect(x-pw/2,y,x+pw/2,y+ph,dp(29),dp(29),a);
            a.setColor(PulsePrefs.accent(IslandSettings.this));a.setTextSize(dp(13));a.setTextAlign(Paint.Align.CENTER);c.drawText("♪  Sample track",x,y+dp(24),a);
            if(expanded){a.setColor(0xffd8e0ef);a.setTextSize(dp(12));c.drawText("Artist · Playing",x,y+dp(48),a);a.setTextSize(dp(20));c.drawText("◀◀      Ⅱ      ▶▶",x,y+dp(82),a);}
        }
    }
}
''')
java("NfcSetup", r'''
package com.pairpulse.app;
import android.app.*;
import android.content.*;
import android.nfc.*;
import android.nfc.tech.Ndef;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import java.nio.charset.StandardCharsets;

public class NfcSetup extends Activity {
    static final String MIME="application/vnd.pairpulse.motion";
    static final String PREFIX="PulseOS:";
    NfcAdapter adapter; TextView status; EditText name; volatile boolean write; volatile String pending="";
    int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    void say(String s){runOnUiThread(()->status.setText(s));}
    @Override public void onCreate(Bundle b){super.onCreate(b);LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(20),dp(24),dp(20),dp(24));root.setBackgroundColor(0xff11141b);setContentView(root);
        TextView title=new TextView(this);title.setText("NFC motion setup");title.setTextSize(28);root.addView(title);
        status=new TextView(this);status.setText("Hold a tag near the back of your unlocked phone to inspect it. No data is written in scan mode.");status.setTextSize(16);root.addView(status);
        name=new EditText(this);name.setHint("Tag display name");name.setSingleLine(true);name.setText("NFC activated");root.addView(name);
        Button scan=new Button(this);scan.setText("Read tag only");scan.setOnClickListener(v->{write=false;say("Read-only scan ready. Hold a tag near your phone.");});root.addView(scan);
        Button arm=new Button(this);arm.setText("Prepare dedicated animation tag");arm.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Write PulseOS tag?").setMessage("Use a blank writable NDEF sticker. Existing unrelated data is never overwritten. Do not use an IC travel/payment card.").setNegativeButton("Cancel",null).setPositiveButton("Prepare",(d,w)->{pending=name.getText().toString().trim();if(pending.isEmpty())pending="NFC activated";if(pending.length()>60)pending=pending.substring(0,60);write=true;say("Hold the dedicated blank tag near your phone to write once.");}).show());root.addView(arm);
        Button nfc=new Button(this);nfc.setText("Open NFC settings");nfc.setOnClickListener(v->{try{startActivity(new Intent(Settings.ACTION_NFC_SETTINGS));}catch(Exception ignored){}});root.addView(nfc);
        TextView info=new TextView(this);info.setText("After setup, scan the dedicated tag while unlocked, even outside PulseOS. Android may ask which app to open. Other tags are read-only here; ordinary apps cannot observe every NFC scan in the background.");root.addView(info);
        adapter=NfcAdapter.getDefaultAdapter(this);if(adapter==null){status.setText("NFC hardware not available.");arm.setEnabled(false);scan.setEnabled(false);}
    }
    @Override protected void onResume(){super.onResume();if(adapter!=null&&adapter.isEnabled())try{adapter.enableReaderMode(this,this::read,NfcAdapter.FLAG_READER_NFC_A|NfcAdapter.FLAG_READER_NFC_B|NfcAdapter.FLAG_READER_NFC_F|NfcAdapter.FLAG_READER_NFC_V,null);}catch(Exception e){say("NFC unavailable: "+e.getClass().getSimpleName());}else if(adapter!=null)say("Enable NFC in system settings.");}
    @Override protected void onPause(){write=false;if(adapter!=null)try{adapter.disableReaderMode(this);}catch(Exception ignored){}super.onPause();}
    static String own(NdefMessage m){if(m==null)return null;NdefRecord[] rs=m.getRecords();if(rs.length!=1||!MIME.equals(rs[0].toMimeType()))return null;String s=new String(rs[0].getPayload(),StandardCharsets.UTF_8);return s.startsWith(PREFIX)&&s.length()<=PREFIX.length()+60?s.substring(PREFIX.length()):null;}
    void read(Tag tag){
        boolean writing=write;write=false;
        Ndef n=Ndef.get(tag);
        if(n==null){say("Tag detected; not a writable NDEF tag. Nothing changed.");return;}
        try{n.connect();NdefMessage old=n.getNdefMessage();String existing=own(old);
            if(!writing){say(existing==null?"NFC tag detected. Read only; no data changed.":"PulseOS tag: "+existing);return;}
            boolean blank=old==null||(old.getRecords().length==1&&old.getRecords()[0].getTnf()==NdefRecord.TNF_EMPTY);
            if(!blank&&existing==null){say("Tag contains other data. Refusing to overwrite it.");return;}
            if(!n.isWritable()){say("Tag is read-only.");return;}
            NdefMessage msg=new NdefMessage(NdefRecord.createMime(MIME,(PREFIX+pending).getBytes(StandardCharsets.UTF_8)));
            if(msg.toByteArray().length>n.getMaxSize()){say("Tag does not have enough free space.");return;}
            n.writeNdefMessage(msg);say("Saved: "+pending+". Return to your home screen and scan it to test.");PulsePrefs.p(this).edit().putBoolean("nfc",true).apply();
        }catch(Exception e){say("Scan failed: "+e.getClass().getSimpleName());}finally{try{n.close();}catch(Exception ignored){}}
    }
}
''')
java("NfcArrival", r'''
package com.pairpulse.app;
import android.app.Activity;
import android.content.*;
import android.nfc.*;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

public class NfcArrival extends Activity {
    @Override public void onCreate(Bundle b){super.onCreate(b);
        try{
            Intent i=getIntent();
            if(NfcAdapter.ACTION_NDEF_DISCOVERED.equals(i.getAction())&&NfcSetup.MIME.equals(i.getType())&&i.hasExtra(NfcAdapter.EXTRA_TAG)&&PulsePrefs.p(this).getBoolean("nfc",true)){
                android.os.Parcelable[] raw=i.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES);
                String label=raw!=null&&raw.length>0&&raw[0] instanceof NdefMessage?NfcSetup.own((NdefMessage)raw[0]):null;
                if(label!=null){if(!Settings.canDrawOverlays(this))Toast.makeText(this,"Enable PulseOS overlay permission",0).show();else{PulseService s=PulseService.active;if(s!=null)s.emit("nfc",label,"PulseOS tag detected",-1);else startForegroundService(new Intent(this,PulseService.class).putExtra("nfc_event",true).putExtra("nfc_label",label));}}
            }
        }catch(Exception e){Toast.makeText(this,"Open PulseOS to start monitoring",0).show();}
        finish();
    }
}
''')
for p,h in protected.items():
    assert hashlib.sha256(p.read_bytes()).digest()==h, str(p)
print("V3 applied; original MainActivity and MonitorService hashes unchanged.")
