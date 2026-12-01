#!/usr/bin/env python3
from pathlib import Path
import hashlib
j=Path("app/src/main/java/com/pairpulse/app")
def edit(p,old,new):
 p=Path(p);s=p.read_text()
 assert s.count(old)==1,(str(p),old[:100],s.count(old))
 p.write_text(s.replace(old,new,1))
def java(name,code):
 (j/(name+".java")).write_text(code.strip()+"\n")
# Only the name resolution and connection filtering change in the original monitor.
# No original artwork, card construction, motion, timing or buttons are edited.
mon=j/"MonitorService.java"
before=mon.read_text()
protected=before[before.index(" LinearLayout v=new LinearLayout(this);v.setOrientation(1);"):]
mainhash=hashlib.sha256((j/"MainActivity.java").read_bytes()).hexdigest()
edit(mon,'show(n,false);','show(DeviceProfiles.label(MonitorService.this,d),false);')
edit(mon,'String label=(lower.contains("lucilla")||lower.contains("twsop01"))?getSharedPreferences("prefs",0).getString("alias","Lucilla Buds"):device;','String label=preview&&(lower.contains("lucilla")||lower.contains("twsop01"))?getSharedPreferences("prefs",0).getString("alias","Lucilla Buds"):device;')
assert mon.read_text().endswith(protected), "Original Bluetooth renderer changed"
assert hashlib.sha256((j/"MainActivity.java").read_bytes()).hexdigest()==mainhash
edit("app/build.gradle","versionCode 3; versionName '3.0'","versionCode 4; versionName '4.0'")
m=Path("app/src/main/AndroidManifest.xml")
edit(m,' <application android:label="PulseOS"', ''' <queries><intent><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent></queries>
 <application android:label="PulseOS"''')
edit(m,' <activity android:name=".IslandSettings"', ''' <activity android:name=".DeviceProfiles" android:exported="false"/>
 <activity android:name=".ShortcutStudio" android:exported="false"/>
 <activity android:name=".IslandSettings"''')
p=j/"Dashboard.java"
edit(p,"SYSTEM MOTION STUDIO  /  V3","SYSTEM MOTION STUDIO  /  V4")
edit(p,'button(old,"Open original Bluetooth controls",','button(old,"Manage paired device names",()->open(new Intent(this,DeviceProfiles.class)));button(old,"Open original Bluetooth controls",')
edit(p,'Original artwork, motion and connection logic. Open the original controls to preview or change the display name.','Original artwork and motion unchanged. Paired audio devices now have individual names; manage their profiles below.')
edit(p,'button(extras,"Dynamic Island · visual editor",()->open(new Intent(this,IslandSettings.class)));','button(extras,"Dynamic Island · visual editor",()->open(new Intent(this,IslandSettings.class)));button(extras,"Island buttons and MacroDroid triggers",()->open(new Intent(this,ShortcutStudio.class)));')
edit(p,'Local overlays only. Notification message contents are never displayed or saved. No Internet permission.','Local overlays only. The Island shows eligible notification content only in its double-tap viewer, if enabled; no content is stored or sent. No Internet permission.')
p=j/"PulseService.java"
edit(p,'String n=d.getName();if(n==null)n="Saved Bluetooth device";','String n=DeviceProfiles.label(this,d);')
# In a BroadcastReceiver "this" is the receiver, not the service.
edit(p,'DeviceProfiles.label(this,d)','DeviceProfiles.label(PulseService.this,d)')
p=j/"IslandSettings.java"
edit(p,'toggle("Show idle pill (also useful for alignment)","island_idle",false);','''toggle("Show idle pill on home screen and in apps","island_idle",true);
        toggle("Double-tap notification viewer","island_notifications",true);
        toggle("Show notification message previews in viewer","island_notification_text",false);
        button("Customize buttons and MacroDroid triggers",()->startActivity(new Intent(this,ShortcutStudio.class)));
        root.addView(text("Tap: expand controls. Double tap: notifications. Swipe left or right: next or previous. Swipe down: dismiss current notification. Swipe up: close viewer and return to activity.",14));''')
edit(p,'Media controls need notification access. It hides when the phone is locked.','Media and the optional notification viewer need notification access. The island hides when the phone is locked. Message previews are off by default.')
java("DeviceProfiles",r'''
package com.pairpulse.app;
import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.*;
import java.util.*;

public class DeviceProfiles extends Activity {
 static String key(BluetoothDevice d){return "device_alias_"+d.getAddress();}
 static String systemName(BluetoothDevice d){try{String n=d.getName();return n==null||n.trim().isEmpty()?"Bluetooth device":n;}catch(Exception e){return "Bluetooth device";}}
 static String label(Context c,BluetoothDevice d){String n=systemName(d);try{String alias=PulsePrefs.p(c).getString(key(d),null);if(alias!=null&&!alias.trim().isEmpty())return alias;String l=n.toLowerCase(Locale.ROOT);if(l.contains("lucilla")||l.contains("twsop01"))return c.getSharedPreferences("prefs",0).getString("alias","Lucilla Buds");}catch(Exception ignored){}return n;}
 static ArrayList<BluetoothDevice> devices(Context c){ArrayList<BluetoothDevice> list=new ArrayList<>();try{BluetoothAdapter a=c.getSystemService(BluetoothManager.class).getAdapter();if(a!=null)list.addAll(a.getBondedDevices());}catch(Exception ignored){}list.sort((a,b)->systemName(a).compareToIgnoreCase(systemName(b)));return list;}
 LinearLayout root;
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 TextView text(String x,int size){TextView t=new TextView(this);t.setText(x);t.setTextSize(size);t.setTextColor(0xffedf2fa);return t;}
 void button(String n,Runnable r){Button b=new Button(this);b.setText(n);b.setAllCaps(false);b.setOnClickListener(v->r.run());root.addView(b);}
 @Override public void onCreate(Bundle b){super.onCreate(b);render();}
 @Override public void onResume(){super.onResume();render();}
 void render(){ScrollView sc=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(18),dp(20),dp(18),dp(28));root.setBackgroundColor(0xff11141b);sc.addView(root);setContentView(sc);
 root.addView(text("Bluetooth profiles",28));root.addView(text("Names are local to PulseOS. The original connection animation is unchanged. Newly paired audio devices use their Bluetooth name unless you set an alias.",14));
 if(checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){button("Grant nearby devices",()->requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},82));return;}
 button("Open Bluetooth settings",()->startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)));
 ArrayList<BluetoothDevice> ds=devices(this);if(ds.isEmpty())root.addView(text("No paired devices found.",16));
 for(BluetoothDevice d:ds){root.addView(text(systemName(d),19));root.addView(text("Popup name: "+label(this,d),14));button("Rename",()->{EditText e=new EditText(this);e.setSingleLine(true);e.setText(label(this,d));new AlertDialog.Builder(this).setTitle("Display name").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save",(a,w)->{String n=e.getText().toString().trim();if(n.length()>80)n=n.substring(0,80);PulsePrefs.p(this).edit().putString(key(d),n).apply();render();}).show();});button("Reset to device name",()->{PulsePrefs.p(this).edit().putString(key(d),systemName(d)).apply();render();});}
 }
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);render();}
}
''')
java("IslandActions",r'''
package com.pairpulse.app;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.provider.Settings;
import android.widget.Toast;
import org.json.*;
import java.util.concurrent.atomic.AtomicInteger;

final class IslandActions {
 static final AtomicInteger ids=new AtomicInteger((int)(System.currentTimeMillis()%1000000000)+1000);
 static JSONArray read(Context c,String k){try{return new JSONArray(PulsePrefs.p(c).getString(k,"[]"));}catch(Exception e){return new JSONArray();}}
 static void save(Context c,String k,JSONArray a){PulsePrefs.p(c).edit().putString(k,a.toString()).apply();}
 static JSONObject trigger(Context c,String id){JSONArray a=read(c,"trigger_profiles");for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o!=null&&id.equals(o.optString("id")))return o;}return null;}
 static boolean send(Context c,String id){JSONObject t=trigger(c,id);if(t==null){Toast.makeText(c,"Trigger no longer exists",0).show();return false;}
 try{NotificationManager nm=c.getSystemService(NotificationManager.class);if(!nm.areNotificationsEnabled()){Toast.makeText(c,"Allow PulseOS notifications first",0).show();return false;}
 NotificationChannel ch=new NotificationChannel("pulse_macro","MacroDroid triggers",NotificationManager.IMPORTANCE_LOW);ch.setSound(null,null);ch.enableVibration(false);nm.createNotificationChannel(ch);
 if(nm.getNotificationChannel("pulse_macro").getImportance()==NotificationManager.IMPORTANCE_NONE){Toast.makeText(c,"Enable MacroDroid trigger channel",0).show();return false;}
 Notification n=new Notification.Builder(c,"pulse_macro").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(t.optString("title")).setContentText(t.optString("body")).setVisibility(Notification.VISIBILITY_PRIVATE).setTimeoutAfter(12000).setAutoCancel(true).setOnlyAlertOnce(true).build();
 nm.notify(ids.incrementAndGet(),n);Toast.makeText(c,"Trigger sent",0).show();return true;
 }catch(Exception e){Toast.makeText(c,"Could not post trigger",0).show();return false;}}
 static void launch(Context c,Intent i){if(i==null){Toast.makeText(c,"App not available",0).show();return;}try{c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(Exception e){Toast.makeText(c,"Unable to open action",0).show();}}
 static void execute(Context c,JSONObject a){
 String id=a.optString("trigger");if(!id.isEmpty())send(c,id);
 switch(a.optString("kind")){
 case "app":launch(c,c.getPackageManager().getLaunchIntentForPackage(a.optString("target")));break;
 case "bt":launch(c,new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));break;
 case "wifi":launch(c,new Intent(Settings.ACTION_WIFI_SETTINGS));break;
 case "nfc":launch(c,new Intent(Settings.ACTION_NFC_SETTINGS));break;
 case "sound":launch(c,new Intent(Settings.ACTION_SOUND_SETTINGS));break;
 case "studio":launch(c,new Intent(c,Dashboard.class));break;
 default:break;
 }
 }
}
''')
java("ShortcutStudio",r'''
package com.pairpulse.app;
import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public class ShortcutStudio extends Activity {
 LinearLayout root;int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 TextView text(String x,int z){TextView t=new TextView(this);t.setText(x);t.setTextSize(z);t.setTextColor(0xffedf2fa);return t;}
 void button(LinearLayout v,String x,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(x);b.setOnClickListener(w->r.run());v.addView(b);}
 EditText input(String hint,String value){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setText(value);return e;}
 LinearLayout form(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(20),dp(8),dp(20),dp(8));return l;}
 Spinner spinner(LinearLayout l,String label,ArrayList<String> names,int selected){l.addView(text(label,14));Spinner s=new Spinner(this);s.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));s.setSelection(Math.max(0,Math.min(selected,names.size()-1)));l.addView(s);return s;}
 @Override public void onCreate(Bundle b){super.onCreate(b);render();}
 void render(){ScrollView sc=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(18),dp(20),dp(18),dp(30));root.setBackgroundColor(0xff11141b);sc.addView(root);setContentView(sc);
 root.addView(text("Island controls",29));root.addView(text("Add up to six custom buttons. Tap the Island once to access them. Buttons can open apps or settings, post MacroDroid triggers, or do both.",14));
 root.addView(text("MACRODROID NOTIFICATION TRIGGERS",14));root.addView(text("In MacroDroid use Notification Received, select PulseOS, and match your chosen title or text. Each press posts a separate silent notification, removed after 12 seconds.",14));
 button(root,"Allow notification posting",()->{if(Build.VERSION.SDK_INT>=33)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},94);});
 JSONArray ts=IslandActions.read(this,"trigger_profiles");for(int i=0;i<ts.length();i++){final int x=i;JSONObject t=ts.optJSONObject(i);if(t==null)continue;root.addView(text(t.optString("title")+" · "+t.optString("body"),17));LinearLayout row=new LinearLayout(this);root.addView(row);button(row,"Edit",()->triggerDialog(x));button(row,"Test",()->IslandActions.send(this,t.optString("id")));button(row,"Delete",()->remove("trigger_profiles",x));}
 button(root,"+ New notification trigger",()->triggerDialog(-1));
 root.addView(text("CUSTOM BUTTONS",14));JSONArray bs=IslandActions.read(this,"island_buttons");for(int i=0;i<bs.length();i++){final int x=i;JSONObject o=bs.optJSONObject(i);if(o==null)continue;root.addView(text(o.optString("label"),18));root.addView(text(o.optString("description",o.optString("kind")),13));LinearLayout row=new LinearLayout(this);root.addView(row);button(row,"Edit",()->actionDialog(x));button(row,"Up",()->move(x,-1));button(row,"Down",()->move(x,1));button(row,"Delete",()->remove("island_buttons",x));}
 if(bs.length()<6)button(root,"+ Add Island button",()->actionDialog(-1));
 root.addView(text("Bluetooth buttons open Android's Bluetooth settings, or can send a trigger to MacroDroid to connect a specific saved device. Android does not expose a reliable public arbitrary A2DP connection API to ordinary apps.",13));
 }
 void remove(String k,int x){new AlertDialog.Builder(this).setTitle("Remove this item?").setNegativeButton("Cancel",null).setPositiveButton("Remove",(d,w)->{JSONArray a=IslandActions.read(this,k);a.remove(x);IslandActions.save(this,k,a);render();}).show();}
 void move(int x,int n){JSONArray a=IslandActions.read(this,"island_buttons");int y=x+n;if(y<0||y>=a.length())return;try{Object o=a.get(x);a.put(x,a.get(y));a.put(y,o);IslandActions.save(this,"island_buttons",a);render();}catch(Exception ignored){}}
 String limit(String s,int n){s=s.trim();return s.length()>n?s.substring(0,n):s;}
 void triggerDialog(int x){JSONArray a=IslandActions.read(this,"trigger_profiles");JSONObject old=x<0?new JSONObject():a.optJSONObject(x);if(old==null)return;LinearLayout l=form();EditText title=input("Notification title",old.optString("title","PulseOS:"));EditText body=input("Notification text / parameter",old.optString("body"));l.addView(title);l.addView(body);new AlertDialog.Builder(this).setTitle("Notification trigger").setView(l).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{try{String t=limit(title.getText().toString(),100);if(t.isEmpty()){Toast.makeText(this,"Title required",0).show();return;}JSONObject o=new JSONObject();o.put("id",old.optString("id",UUID.randomUUID().toString()));o.put("title",t);o.put("body",limit(body.getText().toString(),160));if(x<0)a.put(o);else a.put(x,o);IslandActions.save(this,"trigger_profiles",a);render();}catch(Exception ignored){}}).show();}
 void actionDialog(int x){JSONArray a=IslandActions.read(this,"island_buttons");JSONObject old=x<0?new JSONObject():a.optJSONObject(x);if(old==null)return;LinearLayout l=form();EditText label=input("Button label",old.optString("label"));l.addView(label);
 ArrayList<String> names=new ArrayList<>(Arrays.asList("Trigger only","Bluetooth settings","Wi-Fi settings","NFC settings","Sound settings","PulseOS dashboard"));
 ArrayList<String> kinds=new ArrayList<>(Arrays.asList("none","bt","wifi","nfc","sound","studio"));ArrayList<String> targets=new ArrayList<>(Collections.nCopies(names.size(),""));
 Intent q=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);List<ResolveInfo> apps=getPackageManager().queryIntentActivities(q,0);apps.sort((u,v)->u.loadLabel(getPackageManager()).toString().compareToIgnoreCase(v.loadLabel(getPackageManager()).toString()));
 Set<String> seen=new HashSet<>();for(ResolveInfo ri:apps){String pkg=ri.activityInfo.packageName;if(!seen.add(pkg)||pkg.equals(getPackageName()))continue;names.add("Open "+ri.loadLabel(getPackageManager()));kinds.add("app");targets.add(pkg);}
 int sel=0;for(int i=0;i<kinds.size();i++)if(kinds.get(i).equals(old.optString("kind"))&&targets.get(i).equals(old.optString("target")))sel=i;Spinner action=spinner(l,"Action",names,sel);
 ArrayList<String> tn=new ArrayList<>(),ti=new ArrayList<>();tn.add("No trigger");ti.add("");JSONArray ts=IslandActions.read(this,"trigger_profiles");for(int i=0;i<ts.length();i++){JSONObject o=ts.optJSONObject(i);if(o!=null){tn.add(o.optString("title"));ti.add(o.optString("id"));}}Spinner tr=spinner(l,"Optional MacroDroid notification",tn,ti.indexOf(old.optString("trigger")));
 new AlertDialog.Builder(this).setTitle("Island button").setView(l).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{try{int n=action.getSelectedItemPosition();String t=ti.get(tr.getSelectedItemPosition());if(kinds.get(n).equals("none")&&t.isEmpty()){Toast.makeText(this,"Select an action or trigger",0).show();return;}JSONObject o=new JSONObject();String name=limit(label.getText().toString(),30);o.put("label",name.isEmpty()?names.get(n):name);o.put("kind",kinds.get(n));o.put("target",targets.get(n));o.put("trigger",t);o.put("description",names.get(n)+(t.isEmpty()?"":" + "+tn.get(tr.getSelectedItemPosition())));if(x<0&&a.length()<6)a.put(o);else if(x>=0)a.put(x,o);IslandActions.save(this,"island_buttons",a);render();}catch(Exception ignored){}}).show();}
}
''')
java("PulseNotifications",r'''
package com.pairpulse.app;
import android.app.Notification;
import android.service.notification.*;
import java.util.*;

public class PulseNotifications extends NotificationListenerService {
 static volatile PulseNotifications live;
 @Override public void onListenerConnected(){super.onListenerConnected();live=this;}
 @Override public void onListenerDisconnected(){if(live==this)live=null;super.onListenerDisconnected();}
 @Override public void onDestroy(){if(live==this)live=null;super.onDestroy();}
 static boolean eligible(StatusBarNotification n,String own){if(n==null||n.isOngoing()||!n.isClearable()||own.equals(n.getPackageName()))return false;Notification x=n.getNotification();return x!=null&&x.visibility!=Notification.VISIBILITY_SECRET&&(x.flags&Notification.FLAG_GROUP_SUMMARY)==0;}
 ArrayList<StatusBarNotification> snapshot(){ArrayList<StatusBarNotification> out=new ArrayList<>();try{StatusBarNotification[] ns=getActiveNotifications();if(ns!=null)for(StatusBarNotification n:ns)if(eligible(n,getPackageName()))out.add(n);}catch(Exception ignored){}out.sort((a,b)->Long.compare(b.getPostTime(),a.getPostTime()));return out;}
 String appName(StatusBarNotification n){try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(n.getPackageName(),0)).toString();}catch(Exception e){return n.getPackageName();}}
 @Override public void onNotificationPosted(StatusBarNotification n){
 if(!eligible(n,getPackageName()))return;
 if(PulsePrefs.p(this).getBoolean("island",false)&&PulsePrefs.p(this).getBoolean("island_notifications",true))return;
 PulseService s=PulseService.active;if(s==null)return;String app=appName(n);s.h.post(()->{if(PulseService.active==s)s.emit("notifications",app,"New notification · content hidden",-1);});
 }
}
''')
# Upgrade V3 Island in place rather than touching the other overlays.
p=j/"Island.java"
edit(p,'import android.app.KeyguardManager;','import android.app.KeyguardManager;\nimport android.app.Notification;\nimport android.service.notification.StatusBarNotification;\nimport org.json.*;\nimport java.util.ArrayList;')
edit(p,'LinearLayout view, controls;','LinearLayout view, controls, shortcuts;')
edit(p,'TextView title, detail, play;','TextView title, detail, play, message, hint;\n    GestureDetector gestures; boolean notifications; int index; String buttonSignature=""; String selectedKey="";')
edit(p,'pref().getBoolean("island_idle",false)','pref().getBoolean("island_idle",true)')
edit(p,'if(name.isEmpty()){remove();return;}','if(name.isEmpty()&&!notifications){remove();return;}')
edit(p,'if(view==null)return;\n            String sig=','if(view==null)return;\n            if(notifications){renderNotifications();applyPosition(false);return;}\n            refreshButtons();\n            String sig=')
edit(p,'controls.setVisibility(expanded&&controller!=null?View.VISIBLE:View.GONE);}\n            applyPosition(false);','controls.setVisibility(expanded&&controller!=null?View.VISIBLE:View.GONE);}\n            shortcuts.setVisibility(expanded&&shortcuts.getChildCount()>0?View.VISIBLE:View.GONE);\n            applyPosition(false);')
edit(p,'''        v.setOnClickListener(w->{expanded=!expanded;detail.setVisibility(expanded?View.VISIBLE:View.GONE);controls.setVisibility(expanded&&controller!=null?View.VISIBLE:View.GONE);applyPosition(true);});
        title.setOnClickListener(w->v.performClick());
        v.setOnLongClickListener(w->{try{s.startActivity(new Intent(s,IslandSettings.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(Exception ignored){}return true;});''','''        message=text("",13,0xffe6ebf4);message.setSingleLine(false);message.setMaxLines(3);message.setGravity(Gravity.CENTER);v.addView(message,new LinearLayout.LayoutParams(-1,dp(58)));message.setVisibility(View.GONE);
        hint=text("",10,0xff9aa9bf);v.addView(hint,new LinearLayout.LayoutParams(-1,dp(21)));hint.setVisibility(View.GONE);
        shortcuts=new LinearLayout(s);shortcuts.setOrientation(1);v.addView(shortcuts,new LinearLayout.LayoutParams(-1,-2));shortcuts.setVisibility(View.GONE);
        gestures=new GestureDetector(s,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(android.view.MotionEvent e){return true;}
            @Override public boolean onSingleTapConfirmed(android.view.MotionEvent e){if(!notifications){expanded=!expanded;refreshButtons();detail.setVisibility(expanded?View.VISIBLE:View.GONE);controls.setVisibility(expanded&&controller!=null?View.VISIBLE:View.GONE);shortcuts.setVisibility(expanded&&shortcuts.getChildCount()>0?View.VISIBLE:View.GONE);applyPosition(true);}return true;}
            @Override public boolean onDoubleTap(android.view.MotionEvent e){if(pref().getBoolean("island_notifications",true)){notifications=true;expanded=true;index=0;selectedKey="";renderNotifications();applyPosition(true);}return true;}
            @Override public boolean onFling(android.view.MotionEvent a,android.view.MotionEvent b,float vx,float vy){if(a==null||b==null)return false;float dx=b.getX()-a.getX(),dy=b.getY()-a.getY();if(Math.max(Math.abs(dx),Math.abs(dy))<dp(26))return false;
                if(Math.abs(dx)>Math.abs(dy)){if(notifications){navigate(dx<0?1:-1);return true;}return false;}
                if(dy<0){closeViewer();return true;}
                if(notifications){dismissCurrent();return true;}return false;}
            @Override public void onLongPress(android.view.MotionEvent e){if(!notifications)IslandActions.launch(s,new Intent(s,IslandSettings.class));}
        });
        View.OnTouchListener touch=(w,e)->gestures.onTouchEvent(e);
        v.setOnTouchListener(touch);title.setOnTouchListener(touch);detail.setOnTouchListener(touch);message.setOnTouchListener(touch);hint.setOnTouchListener(touch);''')
edit(p,'    TextView control(String t,Runnable run)', '''    void refreshButtons(){
        if(shortcuts==null)return;
        String sig=pref().getString("island_buttons","[]");
        if(sig.equals(buttonSignature))return;
        buttonSignature=sig;shortcuts.removeAllViews();
        JSONArray a=IslandActions.read(s,"island_buttons");
        for(int i=0;i<Math.min(6,a.length());i+=2){
            LinearLayout row=new LinearLayout(s);row.setOrientation(0);row.setPadding(0,dp(3),0,0);
            for(int k=i;k<Math.min(i+2,a.length());k++){
                JSONObject action=a.optJSONObject(k);if(action==null)continue;
                TextView b=text(action.optString("label","Action"),12,0xffedf2fa);b.setBackground(bg(0xff263141,18));b.setPadding(dp(6),0,dp(6),0);
                LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(0,dp(37),1);bp.setMargins(dp(3),0,dp(3),0);row.addView(b,bp);
                b.setOnClickListener(w->{closeViewer();IslandActions.execute(s,action);});
            }
            shortcuts.addView(row,new LinearLayout.LayoutParams(-1,dp(40)));
        }
    }
    ArrayList<StatusBarNotification> notices(){PulseNotifications n=PulseNotifications.live;return n==null?new ArrayList<>():n.snapshot();}
    void renderNotifications(){
        if(view==null)return;
        controls.setVisibility(View.GONE);shortcuts.setVisibility(View.GONE);detail.setVisibility(View.VISIBLE);message.setVisibility(View.VISIBLE);hint.setVisibility(View.VISIBLE);
        title.setTextColor(PulsePrefs.accent(s));title.setText("Notifications");
        PulseNotifications n=PulseNotifications.live;ArrayList<StatusBarNotification> list=notices();
        if(n==null){detail.setText("Permission required");message.setText("Enable notification access in Island settings.");hint.setText("↑  Return to activity");selectedKey="";return;}
        if(list.isEmpty()){detail.setText("All caught up");message.setText("No clearable notifications");hint.setText("↑  Return to activity");selectedKey="";return;}
        for(int i=0;i<list.size();i++)if(list.get(i).getKey().equals(selectedKey)){index=i;break;}
        index=Math.max(0,Math.min(index,list.size()-1));StatusBarNotification current=list.get(index);selectedKey=current.getKey();
        detail.setText(n.appName(current)+"  ·  "+(index+1)+"/"+list.size());
        String body="Message preview hidden";
        if(pref().getBoolean("island_notification_text",false)){
            android.os.Bundle extras=current.getNotification().extras;
            CharSequence t=extras==null?null:extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence b=extras==null?null:extras.getCharSequence(Notification.EXTRA_TEXT);
            String value=(t==null?"":t.toString())+(b==null?"":"\\n"+b.toString());
            body=value.trim().isEmpty()?"No preview available":value.substring(0,Math.min(240,value.length()));
        }
        message.setText(body);hint.setText("‹  swipe  ›    ↓ dismiss    ↑ close");
    }
    void navigate(int step){ArrayList<StatusBarNotification> a=notices();if(a.isEmpty())return;index=(index+step+a.size())%a.size();selectedKey=a.get(index).getKey();renderNotifications();if(message!=null){message.setAlpha(.35f);message.setTranslationX(dp(step*20));message.animate().alpha(1).translationX(0).setDuration(230).start();}}
    void dismissCurrent(){PulseNotifications n=PulseNotifications.live;String k=selectedKey;if(n==null||k.isEmpty())return;try{n.cancelNotification(k);selectedKey="";message.animate().alpha(0).translationY(dp(16)).setDuration(150).withEndAction(()->{if(view==null||!notifications)return;message.setAlpha(1);message.setTranslationY(0);renderNotifications();}).start();h.postDelayed(()->{if(notifications)renderNotifications();},320);}catch(Exception ignored){}}
    void closeViewer(){if(view==null)return;notifications=false;expanded=false;selectedKey="";signature="";message.animate().cancel();message.setAlpha(1);message.setTranslationY(0);message.setTranslationX(0);message.setVisibility(View.GONE);hint.setVisibility(View.GONE);detail.setVisibility(View.GONE);controls.setVisibility(View.GONE);shortcuts.setVisibility(View.GONE);update();applyPosition(true);}
    TextView control(String t,Runnable run)''')
edit(p,'int height(){return dp(expanded?(controller==null?76:116):pref().getInt("island_height",38));}','int height(){if(notifications)return dp(146);int rows=shortcuts==null?0:shortcuts.getChildCount();return dp(expanded?((controller==null?76:116)+rows*40):pref().getInt("island_height",38));}')
edit(p,'signature="";expanded=false;controller=null;','signature="";buttonSignature="";expanded=false;notifications=false;selectedKey="";controller=null;')
# Ensure normal notification viewer does not render until user double taps.
print("V4 applied: aliases, app actions, notification triggers and viewer; original Bluetooth renderer hash unchanged.")

# V4 reliability pass: queue overlapping Bluetooth events without touching the renderer.
original=mon.read_text()
renderer=original[original.index(" LinearLayout v=new LinearLayout(this);v.setOrientation(1);"):original.index(" @Override public void onDestroy()")]
art=original[original.index(" static class BudArt extends View"):]
edit(mon," final Handler handler=new Handler(Looper.getMainLooper());",''' static MonitorService current;
 final java.util.ArrayDeque<String> pending=new java.util.ArrayDeque<>();
 final Handler handler=new Handler(Looper.getMainLooper());
 final Runnable drain=new Runnable(){public void run(){
   if(current!=MonitorService.this)return;
   if(!Settings.canDrawOverlays(MonitorService.this)){pending.clear();return;}
   if(card==null&&!pending.isEmpty())show(pending.removeFirst(),false);
   if(!pending.isEmpty())handler.postDelayed(this,220);
 }};
 void offer(String name){if(pending.size()>=8)pending.removeFirst();pending.addLast(name);handler.removeCallbacks(drain);drain.run();}
 static boolean showing(){MonitorService s=current;return s!=null&&(s.card!=null||!s.pending.isEmpty());}
''')
edit(mon,"show(DeviceProfiles.label(MonitorService.this,d),false);","offer(DeviceProfiles.label(MonitorService.this,d));")
edit(mon,"super.onCreate();wm=(WindowManager)","super.onCreate();current=this;wm=(WindowManager)")
edit(mon,"public void onDestroy(){remove();","public void onDestroy(){if(current==this)current=null;pending.clear();handler.removeCallbacks(drain);remove();")
final=mon.read_text()
assert final[final.index(" LinearLayout v=new LinearLayout(this);v.setOrientation(1);"):final.index(" @Override public void onDestroy()")]==renderer
assert final[final.index(" static class BudArt extends View"):]==art
p=j/"PulseService.java"
edit(p,'if(!PulsePrefs.enabled(this,key)||SystemClock.elapsedRealtime()','if(MonitorService.showing()||!PulsePrefs.enabled(this,key)||SystemClock.elapsedRealtime()')
# Create device-specific shortcut presets with a reusable MacroDroid trigger.
p=j/"ShortcutStudio.java"
edit(p,'ArrayList<String> targets=new ArrayList<>(Collections.nCopies(names.size(),""));','''ArrayList<String> targets=new ArrayList<>(Collections.nCopies(names.size(),""));
 for(BluetoothDevice dev:DeviceProfiles.devices(this)){try{names.add("Connect "+DeviceProfiles.label(this,dev)+" via MacroDroid");kinds.add("bt_device");targets.add(dev.getAddress());}catch(Exception ignored){}}''')
edit(p,'String t=ti.get(tr.getSelectedItemPosition());if(kinds.get(n).equals("none")','''String t=ti.get(tr.getSelectedItemPosition());
 if(kinds.get(n).equals("bt_device")&&t.isEmpty()){
   String target=targets.get(n);String dn=names.get(n).replaceFirst("^Connect ","").replaceFirst(" via MacroDroid$","");
   JSONArray triggers=IslandActions.read(this,"trigger_profiles");String triggerId="connect:"+target;
   if(IslandActions.trigger(this,triggerId)==null){JSONObject generated=new JSONObject();generated.put("id",triggerId);generated.put("title","PulseOS: Connect Bluetooth");generated.put("body",dn);triggers.put(generated);IslandActions.save(this,"trigger_profiles",triggers);}
   t=triggerId;
 }
 if(kinds.get(n).equals("none")''')
edit(p,'(t.isEmpty()?"":" + "+tn.get(tr.getSelectedItemPosition()))','(t.isEmpty()?"":tr.getSelectedItemPosition()==0?" + auto-generated trigger":" + "+tn.get(tr.getSelectedItemPosition()))')
edit(p,'Bluetooth buttons open Android\\u0027s Bluetooth settings, or can send a trigger to MacroDroid','Bluetooth buttons open Android\\u0027s Bluetooth settings, or can send a trigger to MacroDroid') if False else None
p=j/"IslandActions.java"
edit(p,'case "bt":launch(c,new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));break;','case "bt":launch(c,new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));break;\n case "bt_device":if(id.isEmpty()||trigger(c,id)==null)launch(c,new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));break;')
# Detect swipes based on distance as well as speed. Cancel the tap detector when a swipe completes.
p=j/"Island.java"
edit(p,'GestureDetector gestures; boolean notifications;','GestureDetector gestures; float touchX,touchY; boolean notifications;')
edit(p,'View.OnTouchListener touch=(w,e)->gestures.onTouchEvent(e);','''View.OnTouchListener touch=(w,e)->{
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN){touchX=e.getRawX();touchY=e.getRawY();}
            if(e.getActionMasked()==MotionEvent.ACTION_UP){
                float dx=e.getRawX()-touchX,dy=e.getRawY()-touchY;
                if(Math.max(Math.abs(dx),Math.abs(dy))>dp(32)){
                    MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);gestures.onTouchEvent(cancel);cancel.recycle();
                    if(Math.abs(dx)>Math.abs(dy)){if(notifications)navigate(dx<0?1:-1);}
                    else if(dy<0)closeViewer();else if(notifications)dismissCurrent();
                    return true;
                }
            }
            gestures.onTouchEvent(e);return true;
        };''')
# If a disabled idle setting was explicitly selected in V3, preserve that choice;
# otherwise the new default keeps the pill available on the launcher.
print("V4 polish applied: queued Bluetooth cards and original renderer verified; device-specific triggers and distance-based swipes ready.")
