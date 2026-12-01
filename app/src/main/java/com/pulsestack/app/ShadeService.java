package com.pulsestack.app;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class ShadeService extends Service {
 static volatile ShadeService live;
 final Handler h=new Handler(Looper.getMainLooper());
 WindowManager wm; View handle; LinearLayout panel,list; ScrollView scroll;
 TextView clock,date,summary; WindowManager.LayoutParams handleParams;
 final Set<String> expanded=new HashSet<>();
 boolean closing=false,receiverRegistered=false,registered=false;
 String confirmGroup="";
 long confirmUntil=0;
 int dp(float n){return Prefs.dp(this,n);}
 android.content.SharedPreferences p(){return Prefs.p(this);}
 final Runnable refresh=()->render();
 final Runnable tick=new Runnable(){public void run(){if(locked()){hideNow();removeHandle();}else if(panel==null){ensureHandle();}else updateClock();h.postDelayed(this,1000);}};
 final BroadcastReceiver screen=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){hideNow();removeHandle();}else if(!locked())ensureHandle();}};
 boolean locked(){return !getSystemService(PowerManager.class).isInteractive()||getSystemService(KeyguardManager.class).isKeyguardLocked();}
 @Override public void onCreate(){super.onCreate();live=this;wm=getSystemService(WindowManager.class);
  NotificationManager nm=getSystemService(NotificationManager.class);NotificationChannel ch=new NotificationChannel("engine","PulseStack engine",NotificationManager.IMPORTANCE_LOW);ch.setSound(null,null);nm.createNotificationChannel(ch);
  PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,OpenShade.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,ShadeService.class).setAction("STOP"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  Notification n=new Notification.Builder(this,"engine").setSmallIcon(com.pulsestack.app.R.drawable.ic_stack).setContentTitle("PulseStack is active").setContentText("Drag the handle to open your notification centre").setContentIntent(open).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).setOngoing(true).build();
  if(Build.VERSION.SDK_INT>=34)startForeground(42,n,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(42,n);
  IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_USER_PRESENT);f.addAction(Intent.ACTION_SCREEN_ON);
  if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screen,f);receiverRegistered=true;h.post(tick);
 }
 @Override public int onStartCommand(Intent i,int flags,int id){
  String a=i==null?"":i.getAction();if("STOP".equals(a)){p().edit().putBoolean("enabled",false).apply();stopSelf();return START_NOT_STICKY;}
  if(!p().getBoolean("enabled",false)||!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}
  if("OPEN".equals(a))h.postDelayed(()->show(),150);else ensureHandle();return START_STICKY;
 }
 @Override public IBinder onBind(Intent i){return null;}
 @Override public void onDestroy(){if(live==this)live=null;h.removeCallbacksAndMessages(null);hideNow();removeHandle();if(receiverRegistered)try{unregisterReceiver(screen);}catch(Exception ignored){}super.onDestroy();}
 @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);configChanged();}
 void configChanged(){h.post(()->{boolean wasOpen=panel!=null;hideNow();removeHandle();if(wasOpen)show();else ensureHandle();});}
 void scheduleRefresh(){h.removeCallbacks(refresh);h.postDelayed(refresh,130);}
 void removeHandle(){if(handle!=null){try{wm.removeView(handle);}catch(Exception ignored){}handle=null;}}
 void ensureHandle(){
  if(panel!=null||handle!=null||locked()||!Settings.canDrawOverlays(this)||!p().getBoolean("handle",true))return;
  TextView v=Prefs.text(this,"⌄",21,Prefs.accent(this));v.setGravity(Gravity.CENTER);v.setBackground(Prefs.rounded(0xe62b3445,dp(16)));v.setContentDescription("PulseStack: tap or drag down to open");
  handleParams=new WindowManager.LayoutParams(dp(p().getInt("handle_w",42)),dp(35),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
  handleParams.gravity=Gravity.TOP|(p().getBoolean("left",false)?Gravity.LEFT:Gravity.RIGHT);handleParams.x=dp(6);handleParams.y=dp(p().getInt("offset",8));
  v.setOnTouchListener(new View.OnTouchListener(){float x,y;boolean moved;
   public boolean onTouch(View w,MotionEvent e){switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:x=e.getRawX();y=e.getRawY();moved=false;return true;
    case MotionEvent.ACTION_MOVE:if(!moved&&e.getRawY()-y>dp(p().getInt("threshold",38))&&Math.abs(e.getRawX()-x)<dp(100)){moved=true;show();}return true;
    case MotionEvent.ACTION_UP:if(!moved&&Math.abs(e.getRawY()-y)<dp(15)&&Math.abs(e.getRawX()-x)<dp(15))show();return true;
   }return true;}
  });try{wm.addView(v,handleParams);handle=v;}catch(Exception ignored){}
 }
 void updateClock(){if(clock!=null)clock.setText(new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date()));if(date!=null)date.setText(new SimpleDateFormat("EEEE, MMMM d",Locale.getDefault()).format(new Date()));}
 TextView action(String text,Runnable r){TextView v=Prefs.text(this,text,13,Prefs.fg(this));v.setGravity(Gravity.CENTER);v.setPadding(dp(12),dp(8),dp(12),dp(8));v.setBackground(Prefs.rounded(Prefs.card(this),dp(14)));v.setOnClickListener(w->r.run());return v;}
 void launch(Intent i){close(false);Prefs.open(this,i);}
 void show(){
  if(panel!=null||locked()||!Settings.canDrawOverlays(this)||!p().getBoolean("enabled",false))return;
  removeHandle();closing=false;confirmGroup="";expanded.clear();
  LinearLayout v=Prefs.vertical(this);int bg=Prefs.backdrop(this);int opacity=p().getInt("opacity",98);v.setBackgroundColor((bg&0xffffff)|((opacity*255/100)<<24));v.setPadding(dp(14),dp(12),dp(14),dp(10));
  LinearLayout header=Prefs.vertical(this);header.setPadding(dp(4),0,dp(4),dp(8));v.addView(header);
  TextView grip=Prefs.text(this,"━━━━",13,Prefs.secondary(this));grip.setGravity(Gravity.CENTER);header.addView(grip);
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);header.addView(top);
  LinearLayout time=Prefs.vertical(this);top.addView(time,new LinearLayout.LayoutParams(0,-2,1));
  clock=Prefs.text(this,"",40,Prefs.fg(this));clock.setTypeface(null,Typeface.BOLD);time.addView(clock);
  date=Prefs.text(this,"",14,Prefs.secondary(this));time.addView(date);updateClock();
  top.addView(action("Close",()->close(true)));
  TextView heading=Prefs.text(this,"Notification Centre",22,Prefs.fg(this));heading.setTypeface(null,Typeface.BOLD);header.addView(heading);
  summary=Prefs.text(this,"",12,Prefs.secondary(this));header.addView(summary);
  View.OnTouchListener up=new View.OnTouchListener(){float sy;public boolean onTouch(View w,MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN){sy=e.getRawY();return true;}if(e.getActionMasked()==MotionEvent.ACTION_UP){if(sy-e.getRawY()>dp(35))close(true);return true;}return true;}};
  header.setOnTouchListener(up);grip.setOnTouchListener(up);clock.setOnTouchListener(up);date.setOnTouchListener(up);heading.setOnTouchListener(up);
  if(p().getBoolean("quick",true))addQuick(v);
  scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);list=Prefs.vertical(this);scroll.addView(list);v.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  TextView footer=Prefs.text(this,"Swipe up to close  •  Original Android shade remains available",11,Prefs.secondary(this));footer.setGravity(Gravity.CENTER);footer.setPadding(0,dp(8),0,dp(4));footer.setOnTouchListener(up);v.addView(footer);
  WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);lp.gravity=Gravity.TOP;
  try{wm.addView(v,lp);panel=v;render();v.setTranslationY(-Math.max(dp(250),wm.getCurrentWindowMetrics().getBounds().height()));v.setAlpha(.55f);v.animate().translationY(0).alpha(1).setDuration(Prefs.duration(this)).setInterpolator(new DecelerateInterpolator(2f)).start();}catch(Exception e){panel=null;ensureHandle();}
 }
 void addQuick(LinearLayout v){
  LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER);String[] labels={"Wi-Fi","Bluetooth","Sound","Settings"};String[] intents={Settings.ACTION_WIFI_SETTINGS,Settings.ACTION_BLUETOOTH_SETTINGS,Settings.ACTION_SOUND_SETTINGS,Settings.ACTION_SETTINGS};
  for(int i=0;i<labels.length;i++){final String a=intents[i];TextView b=action(labels[i],()->launch(new Intent(a)));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(43),1);lp.setMargins(dp(2),0,dp(2),0);row.addView(b,lp);}v.addView(row);
  if(Settings.System.canWrite(this)){SeekBar b=new SeekBar(this);b.setMax(245);int value=Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,100);b.setProgress(Math.max(0,value-10));b.setContentDescription("Brightness");b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int n,boolean user){if(user)try{Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,n+10);}catch(Exception ignored){}}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});v.addView(b);}
  else{TextView b=action("Brightness settings",()->launch(new Intent(Settings.ACTION_DISPLAY_SETTINGS)));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(38));lp.topMargin=dp(5);v.addView(b,lp);}
 }
 void close(boolean animate){if(panel==null||closing)return;if(!animate){hideNow();ensureHandle();return;}closing=true;LinearLayout v=panel;v.animate().cancel();v.animate().translationY(-v.getHeight()).alpha(0).setDuration(Prefs.duration(this)).setInterpolator(new AccelerateInterpolator(1.4f)).withEndAction(()->{if(panel==v){hideNow();ensureHandle();}}).start();}
 void hideNow(){if(panel!=null){LinearLayout old=panel;panel=null;old.animate().cancel();try{wm.removeView(old);}catch(Exception ignored){}}closing=false;list=null;scroll=null;clock=null;date=null;summary=null;expanded.clear();confirmGroup="";}
 String name(String pkg){try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception e){return pkg;}}
 Drawable icon(String pkg){try{return getPackageManager().getApplicationIcon(pkg);}catch(Exception e){return getDrawable(com.pulsestack.app.R.drawable.ic_stack);}}
 String age(long time){long m=Math.max(0,(System.currentTimeMillis()-time)/60000);return m<1?"now":m<60?m+"m":m<1440?(m/60)+"h":(m/1440)+"d";}
 TextView bold(String s,int size){TextView t=Prefs.text(this,s,size,Prefs.fg(this));t.setTypeface(null,Typeface.BOLD);return t;}
 void render(){
  if(panel==null||list==null||closing||locked())return;
  int y=scroll.getScrollY();list.removeAllViews();StackListener l=StackListener.live;ArrayList<StatusBarNotification> data=l==null?new ArrayList<>():l.snapshot();
  summary.setText(l==null?"Notification access not connected":data.size()+" notifications");
  if(data.isEmpty()){TextView empty=Prefs.text(this,l==null?"Grant notification access in PulseStack settings.":"All caught up",17,Prefs.secondary(this));empty.setGravity(Gravity.CENTER);empty.setPadding(dp(16),dp(64),dp(16),dp(16));list.addView(empty);return;}
  LinkedHashMap<String,ArrayList<StatusBarNotification>> groups=new LinkedHashMap<>();
  for(StatusBarNotification n:data){String key=p().getBoolean("group",true)&&!Prefs.ungrouped(this,n.getPackageName())?n.getPackageName():n.getKey();groups.computeIfAbsent(key,k->new ArrayList<>()).add(n);}
  expanded.retainAll(groups.keySet());
  for(Map.Entry<String,ArrayList<StatusBarNotification>> e:groups.entrySet()){
   String key=e.getKey();ArrayList<StatusBarNotification> ns=e.getValue();
   if(ns.size()==1){list.addView(card(ns.get(0),true),margin());continue;}
   boolean open=expanded.contains(key);LinearLayout stack=Prefs.vertical(this);
   LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);head.setPadding(dp(12),dp(10),dp(10),dp(10));head.setBackground(Prefs.rounded(Prefs.card(this),Prefs.radius(this)));
   ImageView im=new ImageView(this);im.setImageDrawable(icon(ns.get(0).getPackageName()));head.addView(im,new LinearLayout.LayoutParams(dp(38),dp(38)));
   LinearLayout text=Prefs.vertical(this);text.setPadding(dp(10),0,0,0);text.addView(bold(name(ns.get(0).getPackageName()),16));text.addView(Prefs.text(this,ns.size()+" notifications",13,Prefs.secondary(this)));head.addView(text,new LinearLayout.LayoutParams(0,-2,1));
   TextView arrow=Prefs.text(this,open?"⌃":"⌄",21,Prefs.accent(this));head.addView(arrow);stack.addView(head,new LinearLayout.LayoutParams(-1,-2));
   head.setOnClickListener(v->{if(expanded.contains(key))expanded.remove(key);else expanded.add(key);confirmGroup="";render();View group=list.findViewWithTag(key);if(group!=null){group.setAlpha(.6f);group.setTranslationY(-dp(5));group.animate().alpha(1).translationY(0).setDuration(Prefs.duration(this)).start();}});
   stack.setTag(key);
   if(!open){for(int k=0;k<Math.min(2,ns.size()-1);k++){View layer=new View(this);layer.setBackground(Prefs.rounded(k==0?0xff62728a:0xff445267,dp(10)));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(4));lp.setMargins(dp(8+k*8),dp(2),dp(8+k*8),0);stack.addView(layer,lp);}}
   else{TextView clear=action(confirmGroup.equals(key)&&SystemClock.elapsedRealtime()<confirmUntil?"Tap again to clear group":"Clear group",()->{if(confirmGroup.equals(key)&&SystemClock.elapsedRealtime()<confirmUntil){StackListener active=StackListener.live;if(active!=null)for(StatusBarNotification n:ns)active.dismiss(n.getKey());confirmGroup="";scheduleRefresh();}else{confirmGroup=key;confirmUntil=SystemClock.elapsedRealtime()+4000;render();h.postDelayed(()->{if(confirmGroup.equals(key)){confirmGroup="";render();}},4100);}});LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,dp(36));cp.topMargin=dp(5);stack.addView(clear,cp);
    for(StatusBarNotification n:ns){LinearLayout.LayoutParams lp=margin();lp.leftMargin=dp(8);lp.rightMargin=dp(4);stack.addView(card(n,false),lp);}
   }
   list.addView(stack,margin());
  }ScrollView current=scroll;current.post(()->{if(scroll==current)current.scrollTo(0,y);});
 }
 LinearLayout.LayoutParams margin(){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(9);return lp;}
 View card(StatusBarNotification n,boolean appHeading){
  LinearLayout v=Prefs.vertical(this);v.setPadding(dp(13),dp(11),dp(13),dp(11));v.setBackground(Prefs.rounded(Prefs.card(this),Prefs.radius(this)));
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);v.addView(top);
  ImageView im=new ImageView(this);im.setImageDrawable(icon(n.getPackageName()));top.addView(im,new LinearLayout.LayoutParams(dp(27),dp(27)));
  TextView app=bold(name(n.getPackageName()),14);app.setPadding(dp(7),0,dp(4),0);app.setSingleLine(true);app.setEllipsize(android.text.TextUtils.TruncateAt.END);top.addView(app,new LinearLayout.LayoutParams(0,-2,1));top.addView(Prefs.text(this,age(n.getPostTime()),12,Prefs.secondary(this)));
  Notification no=n.getNotification();String title="New notification",body="Tap to open original app";
  if(p().getBoolean("previews",false)&&no.extras!=null){CharSequence t=no.extras.getCharSequence(Notification.EXTRA_TITLE),b=no.extras.getCharSequence(Notification.EXTRA_BIG_TEXT);if(b==null)b=no.extras.getCharSequence(Notification.EXTRA_TEXT);if(t!=null&&!t.toString().trim().isEmpty())title=limit(t.toString(),140);if(b!=null&&!b.toString().trim().isEmpty())body=limit(b.toString(),500);}
  TextView headline=bold(title,15);headline.setMaxLines(2);headline.setPadding(0,dp(6),0,dp(2));v.addView(headline);TextView msg=Prefs.text(this,body,14,Prefs.secondary(this));msg.setMaxLines(5);msg.setEllipsize(android.text.TextUtils.TruncateAt.END);v.addView(msg);
  v.setOnClickListener(w->{try{if(no.contentIntent!=null){no.contentIntent.send();close(false);}else{Intent open=getPackageManager().getLaunchIntentForPackage(n.getPackageName());if(open!=null)launch(open);else Prefs.toast(this,"Open this notification in Android's original shade");}}catch(Exception e){Prefs.toast(this,"Open original notification shade to view");}});
  v.setOnTouchListener(new View.OnTouchListener(){float x,y;boolean swiping=false;
   public boolean onTouch(View w,MotionEvent e){float dx=e.getRawX()-x,dy=e.getRawY()-y;switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:x=e.getRawX();y=e.getRawY();swiping=false;return true;
    case MotionEvent.ACTION_MOVE:if(!swiping&&Math.abs(dx)>dp(14)&&Math.abs(dx)>Math.abs(dy)*1.25f){swiping=true;w.getParent().requestDisallowInterceptTouchEvent(true);}if(swiping){w.setTranslationX(dx);w.setAlpha(Math.max(.25f,1-Math.abs(dx)/Math.max(1,w.getWidth())));}return true;
    case MotionEvent.ACTION_UP:w.getParent().requestDisallowInterceptTouchEvent(false);if(swiping&&Math.abs(dx)>dp(65)){w.animate().translationX(dx>0?w.getWidth():-w.getWidth()).alpha(0).setDuration(170).withEndAction(()->{StackListener l=StackListener.live;if(l!=null)l.dismiss(n.getKey());scheduleRefresh();}).start();}else{w.animate().translationX(0).alpha(1).setDuration(150).start();if(!swiping&&Math.abs(dx)<dp(12)&&Math.abs(dy)<dp(12))w.performClick();}return true;
    case MotionEvent.ACTION_CANCEL:w.animate().translationX(0).alpha(1).setDuration(150).start();return true;
   }return true;}
  });return v;
 }
 String limit(String s,int n){return s.substring(0,Math.min(n,s.length()));}
}
