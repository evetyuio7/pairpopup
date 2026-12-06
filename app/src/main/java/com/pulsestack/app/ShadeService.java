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
 WindowManager wm; View handle,preview,banner; boolean registered;float progress;long lastBanner;
 int dp(float n){return Prefs.dp(this,n);}
 android.content.SharedPreferences p(){return Prefs.p(this);}
 boolean locked(){return !getSystemService(PowerManager.class).isInteractive()||getSystemService(KeyguardManager.class).isKeyguardLocked();}
 final Runnable tick=new Runnable(){public void run(){if(!Settings.canDrawOverlays(ShadeService.this)){stopSelf();return;}if(locked()||(OpenShade.live!=null&&OpenShade.live.foreground)){removeHandle();removePreview();removeBanner();}else ensureHandle();h.postDelayed(this,450);}};
 final BroadcastReceiver screen=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){removeHandle();removePreview();removeBanner();}else if(!locked())ensureHandle();}};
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
 @Override public void onDestroy(){if(live==this)live=null;h.removeCallbacksAndMessages(null);removeHandle();removePreview();removeBanner();if(registered)try{unregisterReceiver(screen);}catch(Exception ignored){}super.onDestroy();}
 @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);configChanged();}
 void configChanged(){h.post(()->{removeHandle();ensureHandle();getSystemService(NotificationManager.class).notify(42,notice());});}
 void scheduleRefresh(){OpenShade a=OpenShade.live;if(a!=null)a.scheduleRefresh();}
 void removeHandle(){if(handle!=null){try{wm.removeView(handle);}catch(Exception ignored){}handle=null;}}
 void open(){open(0);}
 void open(float reveal){
  if(locked())return;
  try{startActivity(new Intent(this,OpenShade.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("reveal",reveal));overridePreview();}catch(Exception e){Prefs.toast(this,"Tap the PulseStack notification or launcher icon");}
 }
 void ensureHandle(){
  if(handle!=null||(OpenShade.live!=null&&OpenShade.live.foreground)||locked()||!Settings.canDrawOverlays(this)||!p().getBoolean("handle",true))return;
  TextView v=Prefs.text(this,"⌄",21,Prefs.accent(this));v.setGravity(Gravity.CENTER);v.setBackground(Prefs.rounded(0xe62b3445,dp(16)));v.setContentDescription("PulseStack: tap or pull down");
  WindowManager.LayoutParams lp=new WindowManager.LayoutParams(dp(p().getInt("handle_w",42)),dp(40),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
  lp.gravity=Gravity.TOP|(p().getBoolean("left",false)?Gravity.LEFT:Gravity.RIGHT);lp.x=dp(6);lp.y=dp(p().getInt("offset",8));
  v.setOnTouchListener(new View.OnTouchListener(){float x,y;boolean moved;
   public boolean onTouch(View w,MotionEvent e){switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:x=e.getRawX();y=e.getRawY();moved=false;progress=0;return true;
    case MotionEvent.ACTION_MOVE:if(Math.abs(e.getRawX()-x)<dp(100)&&(moved||e.getRawY()-y>dp(10))){moved=true;progress=Math.max(0,Math.min(.94f,(e.getRawY()-y)/Math.max(1,getResources().getDisplayMetrics().heightPixels*.8f)));showPreview(progress);}return true;
    case MotionEvent.ACTION_UP:if(moved&&e.getRawY()-y>dp(p().getInt("threshold",38)))open(progress);else if(!moved&&Math.abs(e.getRawX()-x)<dp(85)&&Math.abs(e.getRawY()-y)<dp(15))open();else removePreview();return true;
    case MotionEvent.ACTION_CANCEL:removePreview();return true;
   }return true;}
  });try{wm.addView(v,lp);handle=v;}catch(Exception ignored){}
 }
 void overridePreview(){h.postDelayed(()->removePreview(),220);}
 void removePreview(){if(preview!=null){try{wm.removeView(preview);}catch(Exception ignored){}preview=null;}}
 void showPreview(float f){if(locked())return;if(preview==null){FrameLayout layer=new FrameLayout(this);SharedGlass.Wallpaper w=new SharedGlass.Wallpaper(this,SharedGlass.scene(this));layer.addView(w,new FrameLayout.LayoutParams(-1,-1));TextView title=Prefs.text(this,"Notification Centre",22,0xfff2f6ff);title.setGravity(Gravity.CENTER);layer.addView(title,new FrameLayout.LayoutParams(-1,dp(110),Gravity.TOP));WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);lp.gravity=Gravity.TOP;lp.alpha=.7f;try{wm.addView(layer,lp);preview=layer;}catch(Exception e){return;}}preview.setTranslationY(-(1-f)*getResources().getDisplayMetrics().heightPixels);preview.setAlpha(Math.min(1,f*1.6f));}
 void removeBanner(){if(banner!=null){try{wm.removeView(banner);}catch(Exception ignored){}banner=null;}}
 void incoming(android.service.notification.StatusBarNotification n){if(n==null)return;h.post(()->{if(locked()||!p().getBoolean("custom_banners",false)||!Settings.canDrawOverlays(this)||!p().getBoolean("enabled",false)||!StackListener.eligible(n)||Prefs.excluded(this,n.getPackageName())||OpenShade.live!=null&&OpenShade.live.foreground||SystemClock.elapsedRealtime()-lastBanner<1300)return;lastBanner=SystemClock.elapsedRealtime();removeBanner();String app;try{app=getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(n.getPackageName(),0)).toString();}catch(Exception e){app="App";}LinearLayout v=Prefs.vertical(this);v.setPadding(dp(18),dp(10),dp(18),dp(10));v.setBackground(SharedGlass.banner(dp(24),p().getInt("shared_tint",0xffa5baff)));TextView name=Prefs.text(this,app,15,0xfff6f8ff);name.setTypeface(null,1);v.addView(name);v.addView(Prefs.text(this,"New notification · open centre",13,0xffe5eeff));WindowManager.LayoutParams lp=new WindowManager.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels-dp(24),dp(420)),-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);lp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;lp.y=dp(62);v.setOnClickListener(w->{removeBanner();open();});v.setOnTouchListener(new View.OnTouchListener(){float x,y;public boolean onTouch(View w,MotionEvent e){if(e.getActionMasked()==0){x=e.getRawX();y=e.getRawY();return true;}if(e.getActionMasked()==1){float dy=e.getRawY()-y,dx=e.getRawX()-x;if(dy>dp(25)||Math.hypot(dx,dy)<dp(12)){removeBanner();open();}else removeBanner();return true;}return true;}});try{wm.addView(v,lp);banner=v;v.setTranslationY(-dp(90));v.setAlpha(0);v.animate().translationY(0).alpha(1).setDuration(280).setInterpolator(new android.view.animation.OvershootInterpolator(.75f)).start();h.postDelayed(()->{if(banner==v){v.animate().translationY(-dp(90)).alpha(0).setDuration(180).withEndAction(()->{if(banner==v)removeBanner();}).start();}},4200);}catch(Exception ignored){}});}
}
