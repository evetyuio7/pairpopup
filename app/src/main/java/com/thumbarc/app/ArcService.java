package com.thumbarc.app;
import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.widget.*;
import java.util.*;

public final class ArcService extends AccessibilityService {
 static volatile ArcService live;
 final Handler h=new Handler(Looper.getMainLooper());
 WindowManager wm;TextView bubble;WindowManager.LayoutParams bp;FrameLayout menu,cal;String foreground="",screen="";
 String pendingPkg="",pendingName="",pendingId="";boolean capturing=false,dispatching=false;float selectedX=-1,selectedY=-1;long lastTap=0;boolean right=true;
 final Runnable check=new Runnable(){public void run(){refresh();h.postDelayed(this,400);}};
 final Runnable dismissMenu=()->closeMenu();
 final BroadcastReceiver power=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){foreground="";screen="";clearPending();closeMenu();removeBubble();}else refresh();}};
 int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
 boolean locked(){PowerManager pm=getSystemService(PowerManager.class);KeyguardManager k=getSystemService(KeyguardManager.class);return pm==null||!pm.isInteractive()||k==null||k.isKeyguardLocked();}
 boolean enabled(){return Store.p(this).getBoolean("enabled",false);}
 boolean valid(){return enabled()&&!locked()&&Store.allowed(this,foreground)&&!Store.sensitive(screen);}
 Rect bounds(){return wm.getCurrentWindowMetrics().getBounds();}
 Rect safe(){Rect r=new Rect(bounds());android.graphics.Insets i=wm.getCurrentWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());r.left+=i.left;r.right-=i.right;r.top+=i.top;r.bottom-=i.bottom;return r;}
 int rotation(){return getResources().getConfiguration().orientation;}
 @Override protected void onServiceConnected(){super.onServiceConnected();live=this;wm=getSystemService(WindowManager.class);IntentFilter f=new IntentFilter();f.addAction(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_USER_PRESENT);if(Build.VERSION.SDK_INT>=33)registerReceiver(power,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(power,f);h.post(check);}
 @Override public void onAccessibilityEvent(AccessibilityEvent e){
  if(e.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)return;
  String pkg=e.getPackageName()==null?"":e.getPackageName().toString(),cls=e.getClassName()==null?"":e.getClassName().toString();
  if(pkg.equals(getPackageName())&&!cls.equals(MainActivity.class.getName()))return;
  if(!pkg.equals(foreground)||!cls.equals(screen)){closeMenu();if(capturing)closeCapture();foreground=pkg;screen=cls;}
  refresh();
 }
 @Override public void onInterrupt(){closeMenu();clearPending();removeBubble();}
 @Override public void onDestroy(){h.removeCallbacksAndMessages(null);closeMenu();clearPending();removeBubble();try{unregisterReceiver(power);}catch(Exception ignored){}if(live==this)live=null;super.onDestroy();}
 void refresh(){if(wm==null)return;if(!enabled()||locked()){closeMenu();clearPending();removeBubble();return;}if(!valid()){closeMenu();if(capturing)closeCapture();removeBubble();return;}if(!pendingPkg.isEmpty()&&!pendingPkg.equals(foreground)&&capturing)closeCapture();if(!capturing&&!dispatching)ensureBubble();}
 void applyState(){h.post(()->{if(!enabled()){closeMenu();clearPending();removeBubble();}else refresh();});}
 GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{color,0xf0203048});d.setCornerRadius(dp(radius));d.setStroke(dp(1),0x88b8d9ff);return d;}
 TextView text(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xffeef6ff);t.setGravity(Gravity.CENTER);t.setPadding(dp(5),dp(3),dp(5),dp(3));return t;}
 WindowManager.LayoutParams params(int w,int he,int x,int y,boolean outside){WindowManager.LayoutParams l=new WindowManager.LayoutParams(w,he,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|(outside?WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH:0),PixelFormat.TRANSLUCENT);l.gravity=Gravity.TOP|Gravity.LEFT;l.x=x;l.y=y;l.setFitInsetsTypes(0);return l;}
 void ensureBubble(){if(bubble!=null||wm==null||capturing||dispatching)return;Rect r=safe();int size=dp(Store.p(this).getInt("size",54));right=Store.p(this).getBoolean("right",true);int y=r.top+Math.round((r.height()-size)*Store.p(this).getFloat("position",.60f));bp=params(size,size,right?r.right-size:r.left,y,false);
  TextView v=text("◉",25);v.setContentDescription("ThumbArc. Hold for shortcuts. Double tap for settings. Drag to move.");v.setBackground(shape(0xc14e729d,100));v.setElevation(dp(6));v.setAlpha(Store.p(this).getFloat("opacity",.90f));
  v.setOnTouchListener(new View.OnTouchListener(){float x,y;int ox,oy;boolean moved,held;final Runnable hold=()->{held=true;openMenu();};public boolean onTouch(View w,MotionEvent e){switch(e.getActionMasked()){
   case MotionEvent.ACTION_DOWN:x=e.getRawX();y=e.getRawY();ox=bp.x;oy=bp.y;moved=false;held=false;h.postDelayed(hold,380);return true;
   case MotionEvent.ACTION_MOVE:if(!held&&(moved||Math.hypot(e.getRawX()-x,e.getRawY()-y)>dp(10))){moved=true;h.removeCallbacks(hold);Rect r=safe();bp.x=Math.max(r.left,Math.min(r.right-bp.width,ox+Math.round(e.getRawX()-x)));bp.y=Math.max(r.top,Math.min(r.bottom-bp.height,oy+Math.round(e.getRawY()-y)));try{wm.updateViewLayout(bubble,bp);}catch(Exception ignored){}}return true;
   case MotionEvent.ACTION_UP:h.removeCallbacks(hold);if(moved){Rect r=safe();right=bp.x+bp.width/2>=r.centerX();bp.x=right?r.right-bp.width:r.left;Store.p(ArcService.this).edit().putBoolean("right",right).putFloat("position",Math.max(0,Math.min(1,(bp.y-r.top)/(float)Math.max(1,r.height()-bp.height)))).apply();try{wm.updateViewLayout(bubble,bp);}catch(Exception ignored){}lastTap=0;}else if(!held){long now=SystemClock.elapsedRealtime();if(now-lastTap<300){lastTap=0;openSettings();}else lastTap=now;}return true;
   case MotionEvent.ACTION_CANCEL:h.removeCallbacks(hold);return true;
  }return true;}});try{wm.addView(v,bp);bubble=v;}catch(Exception ignored){}
 }
 void removeBubble(){if(bubble!=null){try{wm.removeView(bubble);}catch(Exception ignored){}bubble=null;}}
 void openSettings(){closeMenu();try{startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP));}catch(Exception e){toast("Open ThumbArc from your launcher");}}
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 void closeMenu(){h.removeCallbacks(dismissMenu);if(menu!=null){try{wm.removeView(menu);}catch(Exception ignored){}menu=null;}}
 void openMenu(){
  if(!valid()||bubble==null)return;if(menu!=null){closeMenu();return;}
  String pkg=foreground,cls=screen;List<Store.Target> targets=Store.targets(this,pkg);boolean setup=pendingPkg.equals(pkg)&&!pendingName.isEmpty();Rect r=safe();
  int w=Math.min(dp(266),r.width()),he=Math.min(dp(376),r.height());int mx=right?r.right-w:r.left,my=Math.max(r.top,Math.min(r.bottom-he,bp.y+bp.height/2-he/2));
  FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(0x00000000);frame.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_OUTSIDE){closeMenu();return true;}if(e.getActionMasked()==MotionEvent.ACTION_UP){closeMenu();return true;}return true;});
  final float cx=right?w-dp(27):dp(27),cy=he/2f;float radius=Math.min(dp(126),he*.37f);
  View ring=new View(this){Paint p=new Paint(3);@Override protected void onDraw(Canvas c){p.setColor(0x8820324b);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(65));p.setStrokeCap(Paint.Cap.ROUND);c.drawArc(cx-radius,cy-radius,cx+radius,cy+radius,right?90:-90,180,false,p);p.setStrokeWidth(dp(1));p.setColor(0x88b9d9ff);c.drawArc(cx-radius-dp(32),cy-radius-dp(32),cx+radius+dp(32),cy+radius+dp(32),right?90:-90,180,false,p);}};
  frame.addView(ring,new FrameLayout.LayoutParams(-1,-1));
  ArrayList<String> names=new ArrayList<>();ArrayList<Runnable> actions=new ArrayList<>();
  if(setup){names.add("Set target");actions.add(()->{closeMenu();startCapture();});}
  else for(Store.Target t:targets){names.add(t.name);actions.add(()->execute(pkg,cls,t));}
  if(names.isEmpty()){names.add("Configure");actions.add(()->openSettings());}
  int n=names.size();for(int i=0;i<n;i++){double angle=Math.toRadians(n==1?0:-76+152.0*i/(n-1));float x=cx+(right?-1:1)*(float)Math.cos(angle)*radius,y=cy+(float)Math.sin(angle)*radius;int bw=dp(102),bh=dp(43);TextView b=text(names.get(i),12);b.setMaxLines(2);b.setBackground(shape(0xf047678d,21));FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(bw,bh);lp.leftMargin=Math.max(0,Math.min(w-bw,Math.round(x-bw/2f)));lp.topMargin=Math.max(0,Math.min(he-bh,Math.round(y-bh/2f)));frame.addView(b,lp);Runnable action=actions.get(i);b.setOnClickListener(v->action.run());}
  TextView center=text("×",24);center.setBackground(shape(0xf03a5477,100));FrameLayout.LayoutParams c=new FrameLayout.LayoutParams(dp(46),dp(46));c.leftMargin=Math.round(cx-dp(23));c.topMargin=Math.round(cy-dp(23));frame.addView(center,c);center.setOnClickListener(v->closeMenu());center.setOnLongClickListener(v->{openSettings();return true;});center.setContentDescription("Close shortcuts");
  try{wm.addView(frame,params(w,he,mx,my,true));menu=frame;frame.setAlpha(0);frame.setScaleX(.86f);frame.setScaleY(.86f);frame.setPivotX(cx);frame.setPivotY(cy);frame.animate().alpha(1).scaleX(1).scaleY(1).setDuration(155).start();h.postDelayed(dismissMenu,12000);}catch(Exception ignored){}
 }
 void prepare(String pkg,String name,String id){clearPending();pendingPkg=pkg;pendingName=name;pendingId=id;h.postDelayed(()->{if(pendingId.equals(id)){clearPending();toast("Target setup expired");}},120000);}
 void clearPending(){closeCapture();pendingPkg="";pendingName="";pendingId="";}
 void closeCapture(){capturing=false;if(cal!=null){try{wm.removeView(cal);}catch(Exception ignored){}cal=null;}}
 void startCapture(){
  if(!valid()||!foreground.equals(pendingPkg))return;removeBubble();Rect r=safe();String pkg=foreground,cls=screen;capturing=true;selectedX=-1;selectedY=-1;
  FrameLayout f=new FrameLayout(this);f.setBackgroundColor(0x22000000);
  View marker=new View(this){Paint p=new Paint(3);@Override protected void onDraw(Canvas c){if(selectedX<0)return;p.setColor(0xffa9e2ff);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));float x=selectedX-r.left,y=selectedY-r.top;c.drawCircle(x,y,dp(15),p);c.drawLine(x-dp(24),y,x+dp(24),y,p);c.drawLine(x,y-dp(24),x,y+dp(24),p);}};
  f.addView(marker,new FrameLayout.LayoutParams(-1,-1));LinearLayout bar=new LinearLayout(this);bar.setOrientation(1);bar.setPadding(dp(4),dp(3),dp(4),dp(3));bar.setBackground(shape(0xf0203048,12));bar.setClickable(true);TextView hint=text("Tap the navigation target. No actual tap is sent.",13);bar.addView(hint,new LinearLayout.LayoutParams(-1,dp(34)));LinearLayout row=new LinearLayout(this);bar.addView(row);TextView cancel=text("Cancel",14),move=text("Move bar",14),save=text("Save",14);for(TextView b:new TextView[]{cancel,move,save})row.addView(b,new LinearLayout.LayoutParams(0,dp(44),1));FrameLayout.LayoutParams barParams=new FrameLayout.LayoutParams(-1,dp(84),Gravity.TOP);f.addView(bar,barParams);move.setOnClickListener(v->{barParams.gravity=barParams.gravity==Gravity.TOP?Gravity.BOTTOM:Gravity.TOP;bar.setLayoutParams(barParams);});
  f.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_UP){float x=e.getRawX(),y=e.getRawY();if(x>=r.left+dp(3)&&x<=r.right-dp(3)&&y>=r.top+dp(3)&&y<=r.bottom-dp(3)){selectedX=x;selectedY=y;marker.invalidate();hint.setText("Target selected. Save or tap another position.");}return true;}return true;});
  cancel.setOnClickListener(v->{clearPending();refresh();});save.setOnClickListener(v->{if(selectedX<0){toast("Select a target first");return;}if(!valid()||!foreground.equals(pkg)||!screen.equals(cls)){clearPending();refresh();return;}Rect all=bounds();Store.upsert(this,pkg,new Store.Target(pendingId,pendingName,cls,(selectedX-all.left)/all.width(),(selectedY-all.top)/all.height(),all.width(),all.height(),rotation()));clearPending();refresh();toast("Shortcut saved");});
  try{wm.addView(f,params(r.width(),r.height(),r.left,r.top,false));cal=f;}catch(Exception e){clearPending();refresh();toast("Target picker unavailable");}
 }
 void execute(String pkg,String cls,Store.Target t){
  closeMenu();if(!valid()||!foreground.equals(pkg)||!screen.equals(cls)||!t.screen.equals(screen)){toast("Wrong screen. Open the mapped page first.");return;}Rect all=bounds(),r=safe();
  if(t.rotation!=rotation()||Math.abs(all.width()-t.w)>dp(4)||Math.abs(all.height()-t.h)>dp(4)){toast("Screen size changed. Recalibrate this shortcut.");return;}
  float x=all.left+t.x*all.width(),y=all.top+t.y*all.height();if(!r.contains((int)x,(int)y)){toast("Target outside app area");return;}
  dispatching=true;removeBubble();h.postDelayed(()->{if(!valid()||!foreground.equals(pkg)||!screen.equals(cls)||!Store.targets(this,pkg).stream().anyMatch(x1->x1.id.equals(t.id))){dispatching=false;refresh();return;}Path path=new Path();path.moveTo(x,y);GestureDescription g=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(path,0,70)).build();try{if(!dispatchGesture(g,new GestureResultCallback(){@Override public void onCompleted(GestureDescription d){dispatching=false;h.postDelayed(()->refresh(),180);}@Override public void onCancelled(GestureDescription d){dispatching=false;toast("Tap canceled");refresh();}},h)){dispatching=false;toast("Android declined the tap");refresh();}}catch(Exception e){dispatching=false;toast("Tap unavailable");refresh();}},100);
 }
}
