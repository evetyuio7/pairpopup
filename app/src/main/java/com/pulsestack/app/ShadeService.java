package com.pulsestack.app;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public class ShadeService extends Service {
 static volatile ShadeService live;
 final Handler h=new Handler(Looper.getMainLooper());
 WindowManager wm; View handle; boolean registered;
 int dp(float n){return Prefs.dp(this,n);}
 android.content.SharedPreferences p(){return Prefs.p(this);}
 boolean locked(){return !getSystemService(PowerManager.class).isInteractive()||getSystemService(KeyguardManager.class).isKeyguardLocked();}
 final Runnable tick=new Runnable(){public void run(){if(!Settings.canDrawOverlays(ShadeService.this)){stopSelf();return;}if(locked()||(OpenShade.live!=null&&OpenShade.live.foreground))removeHandle();else ensureHandle();h.postDelayed(this,450);}};
 final BroadcastReceiver screen=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))removeHandle();else if(!locked())ensureHandle();}};
 @Override public void onCreate(){super.onCreate();live=this;wm=getSystemService(WindowManager.class);
  NotificationManager nm=getSystemService(NotificationManager.class);NotificationChannel ch=new NotificationChannel("engine","PulseStack engine",NotificationManager.IMPORTANCE_LOW);ch.setSound(null,null);ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);nm.createNotificationChannel(ch);
  if(Build.VERSION.SDK_INT>=34)startForeground(42,notice(),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(42,notice());
  IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_USER_PRESENT);f.addAction(Intent.ACTION_SCREEN_ON);
  if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screen,f);registered=true;h.post(tick);
 }
 Notification notice(){
  boolean lock=p().getBoolean("lock_entry",false);
  PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,OpenShade.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,ShadeService.class).setAction("STOP"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  Notification.Builder b=new Notification.Builder(this,"engine").setSmallIcon(R.drawable.ic_stack).setContentTitle("PulseStack").setContentText(lock?"Tap to open shade · private notifications stay locked":"Tap or drag the handle to open your shade").setContentIntent(open).setVisibility(lock?Notification.VISIBILITY_PUBLIC:Notification.VISIBILITY_SECRET).setOngoing(true).setOnlyAlertOnce(true);
  if(lock)b.addAction(new Notification.Action.Builder(null,"Open shade",open).build());
  if(!lock)b.addAction(new Notification.Action.Builder(null,"Stop",stop).build());
  return b.build();
 }
 @Override public int onStartCommand(Intent i,int flags,int id){
  if(i!=null&&"STOP".equals(i.getAction())){p().edit().putBoolean("enabled",false).apply();stopSelf();return START_NOT_STICKY;}
  if(!p().getBoolean("enabled",false)||!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}
  ensureHandle();return START_STICKY;
 }
 @Override public IBinder onBind(Intent i){return null;}
 @Override public void onDestroy(){if(live==this)live=null;h.removeCallbacksAndMessages(null);removeHandle();if(registered)try{unregisterReceiver(screen);}catch(Exception ignored){}super.onDestroy();}
 @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);configChanged();}
 void configChanged(){h.post(()->{removeHandle();ensureHandle();getSystemService(NotificationManager.class).notify(42,notice());});}
 void scheduleRefresh(){OpenShade a=OpenShade.live;if(a!=null)a.scheduleRefresh();}
 void removeHandle(){if(handle!=null){try{wm.removeView(handle);}catch(Exception ignored){}handle=null;}}
 void open(){
  if(locked())return;
  try{startActivity(new Intent(this,OpenShade.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP));}catch(Exception e){Prefs.toast(this,"Tap the PulseStack notification or launcher icon");}
 }
 void ensureHandle(){
  if(handle!=null||(OpenShade.live!=null&&OpenShade.live.foreground)||locked()||!Settings.canDrawOverlays(this)||!p().getBoolean("handle",true))return;
  TextView v=Prefs.text(this,"⌄",21,Prefs.accent(this));v.setGravity(Gravity.CENTER);v.setBackground(Prefs.rounded(0xe62b3445,dp(16)));v.setContentDescription("PulseStack: tap or pull down");
  WindowManager.LayoutParams lp=new WindowManager.LayoutParams(dp(p().getInt("handle_w",42)),dp(40),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
  lp.gravity=Gravity.TOP|(p().getBoolean("left",false)?Gravity.LEFT:Gravity.RIGHT);lp.x=dp(6);lp.y=dp(p().getInt("offset",8));
  v.setOnTouchListener(new View.OnTouchListener(){float x,y;boolean moved;
   public boolean onTouch(View w,MotionEvent e){switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:x=e.getRawX();y=e.getRawY();moved=false;return true;
    case MotionEvent.ACTION_MOVE:if(!moved&&e.getRawY()-y>dp(p().getInt("threshold",38))&&Math.abs(e.getRawX()-x)<dp(100)){moved=true;open();}return true;
    case MotionEvent.ACTION_UP:if(!moved&&Math.abs(e.getRawX()-x)<dp(85)&&(e.getRawY()-y>dp(18)||Math.abs(e.getRawY()-y)<dp(15)))open();return true;
   }return true;}
  });try{wm.addView(v,lp);handle=v;}catch(Exception ignored){}
 }
}
