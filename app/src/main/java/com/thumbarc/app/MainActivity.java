package com.thumbarc.app;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
 LinearLayout root;TextView status;String pkg="";final Handler h=new Handler(Looper.getMainLooper());
 final Runnable tick=new Runnable(){public void run(){update();h.postDelayed(this,700);}};
 int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
 TextView text(String s,int z,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(z);t.setTextColor(0xffedf4ff);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
 void add(View v,int margin){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(margin);root.addView(v,p);}
 void note(String s){TextView t=text(s,13,false);t.setTextColor(0xffafc0d7);add(t,6);}
 void heading(String s){TextView t=text(s,12,true);t.setTextColor(0xff9dcaff);add(t,22);}
 void button(String s,boolean primary,Runnable r){TextView t=text(s,16,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(12),dp(14),dp(12),dp(14));GradientDrawable d=new GradientDrawable();d.setCornerRadius(dp(18));d.setColor(primary?0xff365f8c:0xff202d40);d.setStroke(dp(1),0x557d9fc7);t.setBackground(d);t.setOnClickListener(v->r.run());t.setFocusable(true);add(t,8);}
 @Override public void onCreate(Bundle b){super.onCreate(b);pkg=Store.p(this).getString("selected","");render();}
 @Override public void onResume(){super.onResume();render();h.removeCallbacks(tick);h.post(tick);}
 @Override public void onPause(){h.removeCallbacks(tick);super.onPause();}
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 void update(){if(status!=null){boolean on=Store.p(this).getBoolean("enabled",false);status.setText((ArcService.live!=null?"Accessibility connected":"Accessibility not connected")+"\n"+(on?"Floating control enabled":"Floating control off")+"\n"+(pkg.isEmpty()?"Choose an app to map":label(pkg)+" · "+Store.targets(this,pkg).size()+"/6 shortcuts"));}}
 String label(String p){try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(p,0)).toString();}catch(Exception e){return p;}}
 void state(boolean on){Store.p(this).edit().putBoolean("enabled",on).apply();ArcService s=ArcService.live;if(s!=null)s.applyState();update();}
 void render(){ScrollView sc=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(20),dp(14),dp(20),dp(28));root.setBackgroundColor(0xff101621);sc.addView(root);setContentView(sc);
  sc.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());sc.setPadding(a.left,a.top,a.right,a.bottom);return i;});sc.requestApplyInsets();
  add(text("ThumbArc",35,true),0);note("One-handed shortcuts · made for your thumb");status=text("",15,true);add(status,14);update();
  button("Turn overlay ON",true,()->{if(ArcService.live==null){toast("Enable ThumbArc in Accessibility first");return;}state(true);toast("Open your chosen app to use ThumbArc");});
  button("Turn overlay OFF",false,()->state(false));
  button("Accessibility permission / settings",false,()->{new AlertDialog.Builder(this).setTitle("Allow user-triggered taps?").setMessage("ThumbArc uses Android Accessibility to detect the current app and perform a single tap you explicitly select. It does not read screen text, collect screenshots, record your typing or use the internet. You can turn it off at any time.").setPositiveButton("Open Android settings",(d,i)->{try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}catch(Exception e){toast("Accessibility settings unavailable");}}).setNegativeButton("Cancel",null).show();});
  heading("APP PROFILES");button(pkg.isEmpty()?"Choose an app":"Selected: "+label(pkg),true,()->choose());
  if(!pkg.isEmpty()){List<Store.Target> a=Store.targets(this,pkg);for(Store.Target t:a){button(t.name+"  ·  "+Math.round(t.x*100)+"%, "+Math.round(t.y*100)+"%",false,()->edit(t));}if(a.size()<Store.MAX)button("+ Add named tap target",true,()->name(null));else note("Six shortcuts maximum per app.");}
  note("To map a shortcut: name it, open the selected app, navigate to the intended screen, hold the floating circle and choose Set target. Tap the location, then Save. Move bar switches the setup bar between the top and bottom so you can map both ends of the screen. No actual tap is sent during mapping.");
  heading("OVERLAY APPEARANCE");button("Move to "+(Store.p(this).getBoolean("right",true)?"left":"right")+" edge",false,()->{Store.p(this).edit().putBoolean("right",!Store.p(this).getBoolean("right",true)).apply();refreshOverlay();render();});
  slider("Bubble size","size",40,72,54);slider("Opacity","opacity",35,100,90);
  heading("GESTURES");note("Hold: show that app's arc. Double tap: open ThumbArc settings. Drag: move and snap to either edge. Tap a shortcut: perform one mapped tap. Tap × or outside to close. The menu closes automatically after 12 seconds.");
  note("Coordinate shortcuts depend on screen size, orientation and the app's layout. Map navigation buttons only; do not map purchases, permissions, security or account actions. The overlay is unavailable on system/security screens and while the phone is locked. No background automation.");
 }
 void refreshOverlay(){ArcService s=ArcService.live;if(s!=null){s.closeMenu();s.removeBubble();s.applyState();}}
 void slider(String title,String key,int min,int max,int def){int value=key.equals("opacity")?Math.round(Store.p(this).getFloat(key,.9f)*100):Store.p(this).getInt(key,def);TextView t=text(title+" · "+value,14,false);add(t,10);SeekBar b=new SeekBar(this);b.setMax(max-min);b.setProgress(value-min);b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int n,boolean user){if(!user)return;int v=n+min;t.setText(title+" · "+v);if(key.equals("opacity"))Store.p(MainActivity.this).edit().putFloat(key,v/100f).apply();else Store.p(MainActivity.this).edit().putInt(key,v).apply();}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){refreshOverlay();}});add(b,0);}
 void choose(){PackageManager pm=getPackageManager();List<ResolveInfo> list=pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0);TreeMap<String,String> sorted=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);for(ResolveInfo r:list){String p=r.activityInfo.packageName;if(Store.allowed(this,p))sorted.put(r.loadLabel(pm)+" · "+p,p);}if(sorted.isEmpty()){toast("No supported installed apps");return;}String[] labels=sorted.keySet().toArray(new String[0]);new AlertDialog.Builder(this).setTitle("Choose app").setItems(labels,(d,i)->{pkg=sorted.get(labels[i]);Store.p(this).edit().putString("selected",pkg).apply();render();}).setNegativeButton("Cancel",null).show();}
 void edit(Store.Target t){new AlertDialog.Builder(this).setTitle(t.name).setItems(new String[]{"Rename","Recalibrate","Delete"},(d,i)->{if(i==0){EditText e=new EditText(this);e.setSingleLine(true);e.setText(t.name);new AlertDialog.Builder(this).setTitle("Shortcut name").setView(e).setPositiveButton("Save",(a,b)->{String n=e.getText().toString().trim();if(!n.isEmpty()){t.name=n.substring(0,Math.min(26,n.length()));Store.upsert(this,pkg,t);render();}}).setNegativeButton("Cancel",null).show();}else if(i==1)name(t);else{Store.remove(this,pkg,t.id);render();}}).show();}
 void name(Store.Target old){EditText e=new EditText(this);e.setSingleLine(true);e.setHint("e.g. Search or Reels");if(old!=null)e.setText(old.name);new AlertDialog.Builder(this).setTitle("Name navigation shortcut").setView(e).setPositiveButton("Open app and map",(d,i)->{String n=e.getText().toString().trim();if(n.isEmpty()){toast("Enter a name");return;}if(Store.sensitive(n)){toast("Choose a normal navigation shortcut");return;}ArcService s=ArcService.live;if(s==null||!Store.p(this).getBoolean("enabled",false)){toast("Enable Accessibility and the overlay first");return;}if(!Store.allowed(this,pkg)){toast("App unavailable");return;}Intent launch=getPackageManager().getLaunchIntentForPackage(pkg);if(launch==null)return;s.prepare(pkg,n.substring(0,Math.min(26,n.length())),old==null?UUID.randomUUID().toString():old.id);try{startActivity(launch);toast("Hold ThumbArc and tap Set target");}catch(Exception ex){s.clearPending();toast("Could not open app");}}).setNegativeButton("Cancel",null).show();}
}
