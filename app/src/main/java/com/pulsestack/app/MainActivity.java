package com.pulsestack.app;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public class MainActivity extends Activity {
 LinearLayout root; Preview preview; TextView status;
 int dp(float n){return Prefs.dp(this,n);}
 android.content.SharedPreferences p(){return Prefs.p(this);}
 TextView text(String s,int z){return Prefs.text(this,s,z,Prefs.fg(this));}
 void label(String s){TextView t=Prefs.text(this,s,12,Prefs.accent(this));t.setPadding(0,dp(20),0,dp(6));root.addView(t);}
 void note(String s){TextView t=Prefs.text(this,s,13,Prefs.secondary(this));t.setPadding(0,dp(4),0,dp(7));root.addView(t);}
 void button(String s,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setOnClickListener(v->r.run());root.addView(b,new LinearLayout.LayoutParams(-1,dp(48)));}
 void change(){if(preview!=null)preview.invalidate();ShadeService s=ShadeService.live;if(s!=null)s.configChanged();}
 void toggle(String title,String key,boolean def){Switch sw=new Switch(this);sw.setText(title);sw.setTextColor(Prefs.fg(this));sw.setChecked(p().getBoolean(key,def));sw.setOnCheckedChangeListener((b,c)->{p().edit().putBoolean(key,c).apply();change();});root.addView(sw,new LinearLayout.LayoutParams(-1,dp(48)));}
 void slider(String title,String key,int min,int max,int def){TextView t=text(title+" · "+p().getInt(key,def),14);root.addView(t);SeekBar s=new SeekBar(this);s.setMax(max-min);s.setProgress(p().getInt(key,def)-min);s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int v,boolean user){t.setText(title+" · "+(v+min));if(user){p().edit().putInt(key,v+min).apply();change();}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});root.addView(s);}
 @Override public void onCreate(Bundle b){super.onCreate(b);render();}
 @Override public void onResume(){super.onResume();updateStatus();}
 void updateStatus(){if(status!=null)status.setText("Overlay: "+(Settings.canDrawOverlays(this)?"Granted":"Required")+"  •  Notifications: "+(Prefs.listener(this)?"Granted":"Required")+"\nEngine: "+(ShadeService.live!=null?"Running":"Stopped"));}
 void start(boolean open){if(open){startActivity(new Intent(this,OpenShade.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP));return;}if(!Settings.canDrawOverlays(this)||!Prefs.listener(this)){Prefs.toast(this,"Grant overlay and notification access first");return;}if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},7);return;}p().edit().putBoolean("enabled",true).apply();try{startForegroundService(new Intent(this,ShadeService.class).setAction(open?"OPEN":"START"));if(open)moveTaskToBack(true);}catch(Exception e){Prefs.toast(this,"Unable to start engine");}}
 void render(){ScrollView sc=new ScrollView(this);root=Prefs.vertical(this);root.setPadding(dp(20),dp(24),dp(20),dp(36));root.setBackgroundColor(Prefs.backdrop(this));sc.addView(root);setContentView(sc);
  TextView title=text("PulseStack",35);title.setTypeface(null,1);root.addView(title);note("A separate, gesture-driven notification centre");preview=new Preview();root.addView(preview,new LinearLayout.LayoutParams(-1,dp(250)));preview.setOnClickListener(v->{preview.expand=!preview.expand;preview.invalidate();});
  label("SETUP");status=text("",14);root.addView(status);updateStatus();
  button("1 · Allow display over other apps",()->Prefs.open(this,new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()))));
  button("2 · Grant notification access",()->Prefs.open(this,new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
  button("3 · Start notification shade",()->start(false));button("Open live shade",()->start(true));
  button("Stop engine",()->{p().edit().putBoolean("enabled",false).apply();stopService(new Intent(this,ShadeService.class));updateStatus();});
  label("GESTURE");toggle("Show pull-down handle","handle",true);toggle("Put handle on left side","left",false);slider("Handle vertical position (dp)","offset",0,180,8);slider("Handle width (dp)","handle_w",24,72,42);slider("Swipe sensitivity (dp)","threshold",18,90,38);
  label("APPEARANCE");button("Import Caustic appearance file",()->{try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),81);}catch(Exception e){Prefs.toast(this,"File picker unavailable");}});toggle("Use refractive glass notification cards","glass_cards",true);toggle("Custom glass banners (app name only)","custom_banners",false);note("Custom banners supplement original Android alerts. No message content is stored or displayed in the banner.");Switch light=new Switch(this);light.setText("Light theme");light.setTextColor(Prefs.fg(this));light.setChecked(p().getBoolean("light",false));light.setOnCheckedChangeListener((b,c)->{p().edit().putBoolean("light",c).apply();change();render();});root.addView(light);
  slider("Card corner radius (dp)","radius",10,32,22);slider("Shade opacity (%)","opacity",80,100,98);slider("Animation duration (ms)","speed",140,550,300);
  button("Choose accent colour",()->{String[] names={"Glacier blue","Lavender","Mint","Amber","Rose"};int[] colors={0xff91b8ff,0xffc1a8ff,0xff78e2be,0xffffbd72,0xffff9bad};new AlertDialog.Builder(this).setTitle("Accent").setItems(names,(d,w)->{p().edit().putInt("accent",colors[w]).apply();change();render();}).show();});
  label("NOTIFICATIONS");toggle("Group by application","group",true);toggle("Show message previews (only while unlocked)","previews",true);toggle("Show connectivity and sound controls","controls",true);toggle("Show media player","media",true);toggle("Show real brightness slider (if permitted)","brightness",true);button("Per-app grouping and exclusions",()->startActivity(new Intent(this,AppFilters.class)));
  note("Original notifications remain in the Android shade. Protected notifications, calls and alarms stay there. Swipe dismissal is an explicit action. No history or network access.");
  label("CONTROLS");button("Allow Bluetooth status and enable request",()->requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},95));note("Wi-Fi and mobile data use Android’s compact Internet panel. Bluetooth uses a confirmation or native Bluetooth controls. Media volume changes directly.");label("LOCK SCREEN");toggle("Allow lock-screen shade entry","lock_entry",false);note("Optional: tap the PulseStack notification on the lock screen. Android may require authentication first. Private notifications and app actions stay unavailable until unlocked. The floating handle is not shown over the system lock screen.");label("AUTOMATION");toggle("Start engine after reboot","boot",false);button("Allow brightness adjustment (optional)",()->Prefs.open(this,new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+getPackageName()))));
  note("Use the PulseStack Shade launcher entry in PulseOS or MacroDroid. If direct launch is restricted by Android, open the app manually. Open the Shade icon even without an overlay. Close with Back, ×, the bottom Close button or swipe up on the header or screen edges.");
 }
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==7&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)start(false);}
 class Preview extends View{
  Paint a=new Paint(3);boolean expand=false;Preview(){super(MainActivity.this);}
  void round(Canvas c,float l,float t,float r,float b,int color){a.setColor(color);c.drawRoundRect(l,t,r,b,dp(15),dp(15),a);}
  void word(Canvas c,String s,float x,float y,int size,int color){a.setColor(color);a.setTextSize(dp(size));a.setTextAlign(Paint.Align.LEFT);c.drawText(s,x,y,a);}
  protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();round(c,0,0,w,h,Prefs.card(MainActivity.this));word(c,"22:14",dp(17),dp(38),27,Prefs.fg(MainActivity.this));word(c,"Notification Centre · preview",dp(18),dp(57),11,Prefs.secondary(MainActivity.this));
   String[] n={"Instagram","WhatsApp","Discord"};for(int i=0;i<3;i++){float y=dp(71+i*54);if(!expand){round(c,dp(23),y+dp(8),w-dp(23),y+dp(47),0xff68778c);round(c,dp(17),y+dp(4),w-dp(17),y+dp(43),0xff53637b);}round(c,dp(10),y,w-dp(10),y+dp(39),Prefs.backdrop(MainActivity.this));word(c,n[i],dp(22),y+dp(17),13,Prefs.fg(MainActivity.this));word(c,expand?"Sample message":(5-i)+" notifications",dp(22),y+dp(31),10,Prefs.secondary(MainActivity.this));}
  }
 }
 @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==81&&result==RESULT_OK&&data!=null&&data.getData()!=null)SharedGlass.importTheme(this,data.getData());}
}
