package com.pulsestack.app;
import android.app.*;
import android.content.*;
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

public class OpenShade extends Activity {
 static volatile OpenShade live;
 final Handler h=new Handler(Looper.getMainLooper());
 SharedGlass.Scene glassScene;SharedGlass.Wallpaper glassWall;FrameLayout shadeRoot; android.animation.ValueAnimator shadeMotion; float reveal=1;LinearLayout panel,list; ScrollView scroll; TextView clock,date,summary; MediaPanel media; ControlPanel quick; boolean openingDestination; int launchToken;
 final Set<String> expanded=new HashSet<>();
 boolean closing=false,wasLocked=false,receiverRegistered=false,foreground=false,startupFailed=false;
 String confirmGroup="";long confirmUntil=0;
 int dp(float n){return Prefs.dp(this,n);}
 android.content.SharedPreferences p(){return Prefs.p(this);}
 boolean locked(){KeyguardManager k=getSystemService(KeyguardManager.class);return k==null||k.isDeviceLocked()||k.isKeyguardLocked();}
 final Runnable refresh=()->safeRender();
 final Runnable tick=new Runnable(){public void run(){if(!foreground||closing||isFinishing())return;try{boolean k=locked();if(k!=wasLocked){wasLocked=k;expanded.clear();confirmGroup="";safeRender();}updateClock();if(media!=null)media.update(k);if(quick!=null)quick.update(k);}catch(RuntimeException e){android.util.Log.e("PulseStack","Live update failed",e);}h.postDelayed(this,700);}};
 final BroadcastReceiver screen=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){if(!getSystemService(PowerManager.class).isInteractive())redact();}else if(Intent.ACTION_USER_PRESENT.equals(i.getAction())&&foreground){wasLocked=locked();safeRender();if(media!=null)media.update(wasLocked);}}};
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
 live=this;try{setShowWhenLocked(p().getBoolean("lock_entry",false));wasLocked=locked();show();}catch(RuntimeException e){startupFallback(e);}
 try{IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_USER_PRESENT);if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screen,f);receiverRegistered=true;}catch(RuntimeException e){android.util.Log.w("PulseStack","Screen receiver unavailable",e);}
 }
 @Override protected void onResume(){super.onResume();foreground=true;if(closing||isFinishing())return;wasLocked=locked();safeRender();h.removeCallbacks(tick);h.post(tick);}
 @Override protected void onPause(){foreground=false;h.removeCallbacks(tick);redact();if(quick!=null)quick.update(true);super.onPause();if(openingDestination){openingDestination=false;finish();}}
 void redact(){if(list!=null)list.removeAllViews();if(summary!=null)summary.setText("Notifications hidden");if(media!=null)media.reset();expanded.clear();confirmGroup="";}
 void safeRender(){if(startupFailed||!foreground||closing||isFinishing())return;try{render();}catch(RuntimeException e){android.util.Log.e("PulseStack","Notification render failed",e);redact();if(list!=null)list.addView(Prefs.text(this,"Unable to load notifications. Reopen shade or check access.",15,Prefs.secondary(this)),margin());}}
 void startupFallback(RuntimeException e){startupFailed=true;android.util.Log.e("PulseStack","Shade startup failed",e);redact();panel=null;list=null;scroll=null;media=null;clock=null;date=null;summary=null;LinearLayout fallback=new LinearLayout(this);fallback.setOrientation(1);fallback.setPadding(dp(24),dp(60),dp(24),dp(24));fallback.setBackgroundColor(0xff151e2e);TextView title=new TextView(this);title.setText("PulseStack");title.setTextSize(30);title.setTextColor(0xfff1f4fa);fallback.addView(title);TextView info=new TextView(this);info.setText("The shade could not start. Open settings or close this screen.");info.setTextColor(0xffb2bfd3);fallback.addView(info);Button setup=new Button(this);setup.setText("Open settings");setup.setOnClickListener(v->{if(!locked())launch(new Intent(this,MainActivity.class));});fallback.addView(setup);Button close=new Button(this);close.setText("Close");close.setOnClickListener(v->finish());fallback.addView(close);setContentView(fallback);}
 @Override protected void onDestroy(){if(live==this)live=null;h.removeCallbacksAndMessages(null);if(receiverRegistered)try{unregisterReceiver(screen);}catch(Exception ignored){}super.onDestroy();}
 @Override public void onBackPressed(){close(true);}
 void scheduleRefresh(){h.removeCallbacks(refresh);h.postDelayed(refresh,120);}
 class ShadeLayout extends LinearLayout{
  float x,y;boolean edge;
  ShadeLayout(Context c){super(c);}
  @Override public boolean onInterceptTouchEvent(MotionEvent e){switch(e.getActionMasked()){case MotionEvent.ACTION_DOWN:x=e.getX();y=e.getY();edge=x<dp(20)||x>getWidth()-dp(20)||y>getHeight()-dp(85);break;case MotionEvent.ACTION_MOVE:if(edge&&y-e.getY()>dp(32)&&Math.abs(e.getX()-x)<dp(60))return true;break;}return super.onInterceptTouchEvent(e);}
  @Override public boolean onTouchEvent(MotionEvent e){if(edge&&e.getActionMasked()==MotionEvent.ACTION_UP&&y-e.getY()>dp(25)){close(true);return true;}return edge||super.onTouchEvent(e);}
 }
 void updateClock(){if(clock!=null)clock.setText(new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date()));if(date!=null)date.setText(new SimpleDateFormat("EEEE, MMMM d",Locale.getDefault()).format(new Date()));}
 TextView action(String text,Runnable r){TextView v=Prefs.text(this,text,13,Prefs.fg(this));v.setGravity(Gravity.CENTER);v.setPadding(dp(12),dp(8),dp(12),dp(8));v.setBackground(Prefs.rounded(Prefs.card(this),dp(14)));SharedGlass.attach(this,v,dp(14));v.setOnClickListener(w->r.run());return v;}
 void launch(Intent i){if(locked()||!foreground)return;try{openingDestination=true;startActivity(i);checkLaunch(++launchToken,null);}catch(Exception e){openingDestination=false;Prefs.toast(this,"Unable to open app");}}
 void checkLaunch(int token,String pkg){h.postDelayed(()->{if(token!=launchToken||!foreground||!openingDestination||isFinishing()||locked())return;openingDestination=false;if(pkg!=null)offerFallback(pkg);else Prefs.toast(this,"Android did not open the destination.");},1700);}
 void offerFallback(String pkg){if(!foreground||locked()||isFinishing())return;Intent intent=getPackageManager().getLaunchIntentForPackage(pkg);if(intent==null){Prefs.toast(this,"Open this notification in the original Android shade");return;}
  new AlertDialog.Builder(this).setTitle("Open "+name(pkg)+"?").setMessage("The original notification destination could not be opened. You can open the app itself instead.").setNegativeButton("Cancel",null).setPositiveButton("Open app",(d,w)->launch(intent)).show();
 }
 void openNotification(StatusBarNotification n){if(locked()||!foreground||openingDestination||closing)return;
  PendingIntent pi=n.getNotification().contentIntent;String pkg=n.getPackageName();
  if(pi==null){Intent i=getPackageManager().getLaunchIntentForPackage(pkg);if(i!=null)launch(i);else Prefs.toast(this,"Open this notification in Android's original shade");return;}
  try{
   ActivityOptions options=ActivityOptions.makeBasic();
   if(Build.VERSION.SDK_INT>=34){int mode=ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED;if(Build.VERSION.SDK_INT>=36)try{mode=ActivityOptions.class.getField("MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE").getInt(null);}catch(ReflectiveOperationException ignored){}options.setPendingIntentBackgroundActivityStartMode(mode);}
   openingDestination=true;int token=++launchToken;
   pi.send(this,0,null,null,null,null,options.toBundle());
   checkLaunch(token,pkg);
  }catch(Exception e){openingDestination=false;android.util.Log.w("PulseStack","Notification destination unavailable",e);offerFallback(pkg);}
 }
 void show(){
  if(panel!=null)return;
  closing=false;confirmGroup="";expanded.clear();
  ShadeLayout v=new ShadeLayout(this);v.setOrientation(1);int bg=Prefs.backdrop(this);int opacity=p().getInt("opacity",98);v.setBackgroundColor(android.graphics.Color.TRANSPARENT);v.setPadding(dp(14),dp(12),dp(14),dp(10));
  LinearLayout header=Prefs.vertical(this);header.setPadding(dp(4),0,dp(4),dp(8));v.addView(header);
  TextView grip=Prefs.text(this,"━━━━",13,Prefs.secondary(this));grip.setGravity(Gravity.CENTER);header.addView(grip);
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);header.addView(top);
  LinearLayout time=Prefs.vertical(this);top.addView(time,new LinearLayout.LayoutParams(0,-2,1));
  clock=Prefs.text(this,"",58,0xffd9e8ff);clock.setAlpha(.72f);clock.setTypeface(null,Typeface.BOLD);time.addView(clock);
  date=Prefs.text(this,"",14,Prefs.secondary(this));time.addView(date);updateClock();
  TextView exit=action("×",()->close(true));exit.setTextSize(26);exit.setContentDescription("Close shade");top.addView(exit,new LinearLayout.LayoutParams(dp(52),dp(52)));
  TextView heading=Prefs.text(this,"Notification Centre",22,Prefs.fg(this));heading.setTypeface(null,Typeface.BOLD);header.addView(heading);
  summary=Prefs.text(this,"",12,Prefs.secondary(this));header.addView(summary);
  View.OnTouchListener up=new View.OnTouchListener(){float sy;public boolean onTouch(View w,MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN){sy=e.getRawY();return true;}if(e.getActionMasked()==MotionEvent.ACTION_MOVE){if(sy-e.getRawY()>dp(8))setReveal(1-(sy-e.getRawY())/Math.max(1,panel.getHeight()));return true;}if(e.getActionMasked()==MotionEvent.ACTION_UP){if(sy-e.getRawY()>dp(80))close(true);else animateReveal(1,false);return true;}if(e.getActionMasked()==MotionEvent.ACTION_CANCEL)animateReveal(1,false);return true;}};
  header.setOnTouchListener(up);grip.setOnTouchListener(up);clock.setOnTouchListener(up);date.setOnTouchListener(up);heading.setOnTouchListener(up);
  try{quick=new ControlPanel(this);v.addView(quick,new LinearLayout.LayoutParams(-1,-2));quick.update(locked());}catch(RuntimeException e){quick=null;android.util.Log.w("PulseStack","Controls unavailable",e);}
  try{media=new MediaPanel(this);v.addView(media,new LinearLayout.LayoutParams(-1,-2));}catch(RuntimeException e){media=null;android.util.Log.w("PulseStack","Media panel unavailable",e);}try{if(p().getBoolean("brightness",true)&&Settings.System.canWrite(this))addBrightness(v);}catch(RuntimeException e){android.util.Log.w("PulseStack","Brightness unavailable",e);}
  scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);list=Prefs.vertical(this);scroll.addView(list);v.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  TextView footer=action("⌃   Close shade",()->close(true));footer.setContentDescription("Close shade");footer.setTextSize(16);footer.setOnTouchListener(new View.OnTouchListener(){float sy;public boolean onTouch(View w,MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN){sy=e.getRawY();return true;}if(e.getActionMasked()==MotionEvent.ACTION_UP){if(Math.abs(sy-e.getRawY())<dp(15)||sy-e.getRawY()>dp(25))close(true);return true;}return true;}});v.addView(footer,new LinearLayout.LayoutParams(-1,dp(54)));
  panel=v;shadeRoot=new FrameLayout(this);glassScene=SharedGlass.scene(this);glassWall=new SharedGlass.Wallpaper(this,glassScene);shadeRoot.addView(glassWall,new FrameLayout.LayoutParams(-1,-1));shadeRoot.addView(v,new FrameLayout.LayoutParams(-1,-1));setContentView(shadeRoot);scroll.setOnScrollChangeListener((view,x,y,ox,oy)->SharedGlass.refresh(list));if(quick!=null)SharedGlass.attach(this,quick,Prefs.radius(this));if(media!=null)SharedGlass.attach(this,media,Prefs.radius(this));
  v.setOnApplyWindowInsetsListener((w,ins)->{android.graphics.Insets a=ins.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());w.setPadding(dp(14)+a.left,dp(10)+a.top,dp(14)+a.right,dp(8)+a.bottom);return ins;});v.requestApplyInsets();
  summary.setText("Loading notifications…");float start=getIntent().getFloatExtra("reveal",0f);start=Math.max(0,Math.min(.95f,start));if(locked())start=1;final float initial=start;v.post(()->{if(!closing){setReveal(initial);animateReveal(1,false);}});
 }
 void addBrightness(LinearLayout v){
  SeekBar b=new SeekBar(this);b.setMax(245);int value=Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,100);b.setProgress(Math.max(0,value-10));b.setContentDescription("Brightness");b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int n,boolean user){if(user&&!locked())try{Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,n+10);}catch(Exception ignored){}}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});v.addView(b);
 }
 void setReveal(float f){reveal=Math.max(0,Math.min(1,f));if(panel==null||glassWall==null)return;glassWall.setAlpha(reveal*reveal);panel.setTranslationY(-(1-reveal)*Math.max(dp(260),panel.getHeight()));panel.setAlpha(Math.min(1,reveal*2.5f));SharedGlass.refresh(panel);}
 void animateReveal(float to,boolean finish){if(shadeMotion!=null){shadeMotion.removeAllListeners();shadeMotion.cancel();}shadeMotion=android.animation.ValueAnimator.ofFloat(reveal,to);shadeMotion.setDuration(Prefs.p(this).getBoolean("shared_reduce",false)?0:Math.max(120,Math.min(340,Prefs.duration(this))));shadeMotion.setInterpolator(new PathInterpolator(.18f,.85f,.27f,1));shadeMotion.addUpdateListener(a->setReveal((float)a.getAnimatedValue()));if(finish)shadeMotion.addListener(new android.animation.AnimatorListenerAdapter(){public void onAnimationEnd(android.animation.Animator a){finish();overridePendingTransition(0,0);}});shadeMotion.start();}
 void close(boolean animate){if(closing)return;closing=true;if(!animate||panel==null||locked()){finish();return;}animateReveal(0,true);}
 String name(String pkg){try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception e){return pkg;}}
 Drawable icon(String pkg){try{return getPackageManager().getApplicationIcon(pkg);}catch(Exception e){return getDrawable(com.pulsestack.app.R.drawable.ic_stack);}}
 String age(long time){long m=Math.max(0,(System.currentTimeMillis()-time)/60000);return m<1?"now":m<60?m+"m":m<1440?(m/60)+"h":(m/1440)+"d";}
 TextView bold(String s,int size){TextView t=Prefs.text(this,s,size,Prefs.fg(this));t.setTypeface(null,Typeface.BOLD);return t;}
 void render(){
  if(panel==null||list==null||closing||!foreground)return;
  int y=scroll.getScrollY();list.removeAllViews();if(locked()){if(quick!=null)quick.update(true);summary.setText("Locked · notifications are private");TextView lockedText=Prefs.text(this,"Unlock your phone normally to view notifications.",17,Prefs.secondary(this));lockedText.setGravity(Gravity.CENTER);lockedText.setPadding(dp(12),dp(35),dp(12),dp(18));list.addView(lockedText);list.addView(action("Unlock with Android",()->{try{getSystemService(KeyguardManager.class).requestDismissKeyguard(this,new KeyguardManager.KeyguardDismissCallback(){@Override public void onDismissSucceeded(){safeRender();}});}catch(Exception e){Prefs.toast(this,"Unlock normally on your lock screen");}}),margin());list.addView(action("Return to lock screen",()->close(false)),margin());return;}StackListener l=StackListener.live;ArrayList<StatusBarNotification> data=l==null?new ArrayList<>():l.snapshot();
  summary.setText(l==null?"Notification access not connected":data.size()+" notifications");
  if(data.isEmpty()){TextView empty=Prefs.text(this,l==null?"Grant notification access in PulseStack settings.":"All caught up",17,Prefs.secondary(this));empty.setGravity(Gravity.CENTER);empty.setPadding(dp(16),dp(64),dp(16),dp(16));list.addView(empty);if(l==null)list.addView(action("Notification access setup",()->launch(new Intent(this,MainActivity.class))),margin());return;}
  LinkedHashMap<String,ArrayList<StatusBarNotification>> groups=new LinkedHashMap<>();
  for(StatusBarNotification n:data){String key=p().getBoolean("group",true)&&!Prefs.ungrouped(this,n.getPackageName())?n.getPackageName():n.getKey();groups.computeIfAbsent(key,k->new ArrayList<>()).add(n);}
  expanded.retainAll(groups.keySet());
  for(Map.Entry<String,ArrayList<StatusBarNotification>> e:groups.entrySet()){
   String key=e.getKey();ArrayList<StatusBarNotification> ns=e.getValue();
   if(ns.size()==1){list.addView(card(ns.get(0),true),margin());continue;}
   boolean open=expanded.contains(key);LinearLayout stack=Prefs.vertical(this);
   LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);head.setPadding(dp(12),dp(10),dp(10),dp(10));head.setBackground(Prefs.rounded(Prefs.card(this),Prefs.radius(this)));SharedGlass.attach(this,head,Prefs.radius(this));
   ImageView im=new ImageView(this);im.setImageDrawable(icon(ns.get(0).getPackageName()));head.addView(im,new LinearLayout.LayoutParams(dp(38),dp(38)));
   LinearLayout text=Prefs.vertical(this);text.setPadding(dp(10),0,0,0);text.addView(bold(name(ns.get(0).getPackageName()),16));text.addView(Prefs.text(this,ns.size()+" notifications",13,Prefs.secondary(this)));head.addView(text,new LinearLayout.LayoutParams(0,-2,1));
   TextView arrow=Prefs.text(this,open?"⌃":"⌄",21,Prefs.accent(this));head.addView(arrow);stack.addView(head,new LinearLayout.LayoutParams(-1,-2));
   head.setOnClickListener(v->{if(expanded.contains(key))expanded.remove(key);else expanded.add(key);confirmGroup="";render();View group=list.findViewWithTag(key);if(group!=null){group.setAlpha(.6f);group.setTranslationY(-dp(5));group.animate().alpha(1).translationY(0).setDuration(Prefs.duration(this)).start();}});
   stack.setTag(key);
   if(!open){for(int k=0;k<Math.min(2,ns.size()-1);k++){View layer=new View(this);layer.setBackground(Prefs.rounded(k==0?0xff62728a:0xff445267,dp(10)));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(4));lp.setMargins(dp(8+k*8),dp(2),dp(8+k*8),0);stack.addView(layer,lp);}}
   else{TextView clear=action(confirmGroup.equals(key)&&SystemClock.elapsedRealtime()<confirmUntil?"Tap again to clear group":"Clear group",()->{if(confirmGroup.equals(key)&&SystemClock.elapsedRealtime()<confirmUntil){StackListener active=StackListener.live;if(active!=null&&!locked())for(StatusBarNotification n:ns)active.dismiss(n.getKey());confirmGroup="";scheduleRefresh();}else{confirmGroup=key;confirmUntil=SystemClock.elapsedRealtime()+4000;render();h.postDelayed(()->{if(confirmGroup.equals(key)){confirmGroup="";render();}},4100);}});LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,dp(36));cp.topMargin=dp(5);stack.addView(clear,cp);
    for(StatusBarNotification n:ns){LinearLayout.LayoutParams lp=margin();lp.leftMargin=dp(8);lp.rightMargin=dp(4);stack.addView(card(n,false),lp);}
   }
   list.addView(stack,margin());
  }ScrollView current=scroll;current.post(()->{if(scroll==current)current.scrollTo(0,y);});
 }
 LinearLayout.LayoutParams margin(){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(9);return lp;}
 View card(StatusBarNotification n,boolean appHeading){
  LinearLayout v=Prefs.vertical(this);v.setPadding(dp(13),dp(11),dp(13),dp(11));v.setBackground(Prefs.rounded(Prefs.card(this),Prefs.radius(this)));SharedGlass.attach(this,v,Prefs.radius(this));
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);v.addView(top);
  ImageView im=new ImageView(this);im.setImageDrawable(icon(n.getPackageName()));top.addView(im,new LinearLayout.LayoutParams(dp(27),dp(27)));
  TextView app=bold(name(n.getPackageName()),14);app.setPadding(dp(7),0,dp(4),0);app.setSingleLine(true);app.setEllipsize(android.text.TextUtils.TruncateAt.END);top.addView(app,new LinearLayout.LayoutParams(0,-2,1));top.addView(Prefs.text(this,age(n.getPostTime()),12,Prefs.secondary(this)));
  Notification no=n.getNotification();String title="New notification",body="Tap to open original app";
  if(p().getBoolean("previews",true)&&no.extras!=null){CharSequence t=no.extras.getCharSequence(Notification.EXTRA_TITLE),b=no.extras.getCharSequence(Notification.EXTRA_BIG_TEXT);if(b==null)b=no.extras.getCharSequence(Notification.EXTRA_TEXT);if(t!=null&&!t.toString().trim().isEmpty())title=limit(t.toString(),140);if(b!=null&&!b.toString().trim().isEmpty())body=limit(b.toString(),500);}
  TextView headline=bold(title,15);headline.setMaxLines(2);headline.setPadding(0,dp(6),0,dp(2));v.addView(headline);TextView msg=Prefs.text(this,body,14,Prefs.secondary(this));msg.setMaxLines(5);msg.setEllipsize(android.text.TextUtils.TruncateAt.END);v.addView(msg);
  v.setOnClickListener(w->openNotification(n));
  v.setOnTouchListener(new View.OnTouchListener(){float x,y;boolean swiping=false;
   public boolean onTouch(View w,MotionEvent e){float dx=e.getRawX()-x,dy=e.getRawY()-y;switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:x=e.getRawX();y=e.getRawY();swiping=false;return true;
    case MotionEvent.ACTION_MOVE:if(!swiping&&Math.abs(dx)>dp(14)&&Math.abs(dx)>Math.abs(dy)*1.25f){swiping=true;w.getParent().requestDisallowInterceptTouchEvent(true);}if(swiping){w.setTranslationX(dx);w.setAlpha(Math.max(.25f,1-Math.abs(dx)/Math.max(1,w.getWidth())));}return true;
    case MotionEvent.ACTION_UP:w.getParent().requestDisallowInterceptTouchEvent(false);if(swiping&&Math.abs(dx)>dp(65)){w.animate().translationX(dx>0?w.getWidth():-w.getWidth()).alpha(0).setDuration(170).withEndAction(()->{StackListener l=StackListener.live;if(l!=null&&!locked())l.dismiss(n.getKey());scheduleRefresh();}).start();}else{w.animate().translationX(0).alpha(1).setDuration(150).start();if(!swiping&&Math.abs(dx)<dp(12)&&Math.abs(dy)<dp(12))w.performClick();}return true;
    case MotionEvent.ACTION_CANCEL:w.animate().translationX(0).alpha(1).setDuration(150).start();return true;
   }return true;}
  });return v;
 }

 String limit(String s,int n){return s.substring(0,Math.min(n,s.length()));}
}
