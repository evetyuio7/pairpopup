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
import android.view.inputmethod.*;
import android.text.InputType;
import java.util.*;

public final class ArcService extends AccessibilityService {
 static volatile ArcService live;
 final Handler h=new Handler(Looper.getMainLooper());
 WindowManager wm;TextView bubble;WindowManager.LayoutParams bp;FrameLayout menu,cal;String foreground="",screen="";
 String pendingPkg="",pendingName="",pendingId="";boolean pendingWide=false;int menuPage=0;boolean capturing=false,dispatching=false;float selectedX=-1,selectedY=-1;long lastTap=0;int tapCount=0;boolean right=true,heldMenu=false,typingMenu=false,keyboard=false;int hovered=-1;final ArrayList<TextView> menuButtons=new ArrayList<>();final ArrayList<Runnable> menuActions=new ArrayList<>();final Runnable finishTaps=()->{int n=tapCount;tapCount=0;lastTap=0;if(n==2&&valid())openSettings();};
 final Runnable check=new Runnable(){public void run(){refresh();h.postDelayed(this,400);}};
 final Runnable dismissMenu=()->closeMenu();
 final BroadcastReceiver power=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){foreground="";screen="";clearPending();closeMenu();removeBubble();}else refresh();}};
 int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
 boolean locked(){PowerManager pm=getSystemService(PowerManager.class);KeyguardManager k=getSystemService(KeyguardManager.class);return pm==null||!pm.isInteractive()||k==null||k.isKeyguardLocked();}
 boolean enabled(){return Store.p(this).getBoolean("enabled",false);}
 boolean valid(){return enabled()&&!locked()&&Store.allowed(this,foreground)&&!Store.sensitive(screen)&&!privateEditor();}
 boolean isKeyboard(String pkg){try{String id=android.provider.Settings.Secure.getString(getContentResolver(),android.provider.Settings.Secure.DEFAULT_INPUT_METHOD);ComponentName c=ComponentName.unflattenFromString(id==null?"":id);return c!=null&&c.getPackageName().equals(pkg);}catch(Exception e){return false;}}
 boolean privateEditor(){if(Build.VERSION.SDK_INT<33)return false;try{android.accessibilityservice.InputMethod m=getInputMethod();EditorInfo e=m==null?null:m.getCurrentInputEditorInfo();if(e==null||!foreground.equals(e.packageName))return false;int type=e.inputType,cl=type&InputType.TYPE_MASK_CLASS,v=type&InputType.TYPE_MASK_VARIATION;return (e.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0||(cl==InputType.TYPE_CLASS_TEXT&&(v==InputType.TYPE_TEXT_VARIATION_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))||(cl==InputType.TYPE_CLASS_NUMBER&&v==InputType.TYPE_NUMBER_VARIATION_PASSWORD);}catch(Exception ex){return true;}}
 boolean editable(){if(Build.VERSION.SDK_INT<33||!valid()||!Store.p(this).getBoolean("typing",false))return false;try{android.accessibilityservice.InputMethod m=getInputMethod();EditorInfo e=m==null?null:m.getCurrentInputEditorInfo();return e!=null&&foreground.equals(e.packageName)&&m.getCurrentInputConnection()!=null&&e.inputType!=InputType.TYPE_NULL&&!privateEditor();}catch(Exception e){return false;}}
 void inputFlag(){if(Build.VERSION.SDK_INT>=33){AccessibilityServiceInfo i=getServiceInfo();if(i==null)return;int before=i.flags;if(Store.p(this).getBoolean("typing",false))i.flags|=AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR;else i.flags&=~AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR;if(i.flags!=before)setServiceInfo(i);}}
 void pulse(int ms){if(!Store.p(this).getBoolean("haptic",true))return;try{Vibrator v=getSystemService(Vibrator.class);if(v!=null&&v.hasVibrator())v.vibrate(VibrationEffect.createOneShot(ms,VibrationEffect.DEFAULT_AMPLITUDE));}catch(Exception ignored){}}
 void typeKey(int code){closeMenu();if(!editable()){toast("Focus a normal text field first");return;}try{android.accessibilityservice.InputMethod.AccessibilityInputConnection c=getInputMethod().getCurrentInputConnection();if(c==null)return;long t=SystemClock.uptimeMillis();c.sendKeyEvent(new KeyEvent(t,t,KeyEvent.ACTION_DOWN,code,0,0,KeyCharacterMap.VIRTUAL_KEYBOARD,0,KeyEvent.FLAG_SOFT_KEYBOARD));c.sendKeyEvent(new KeyEvent(t,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,code,0,0,KeyCharacterMap.VIRTUAL_KEYBOARD,0,KeyEvent.FLAG_SOFT_KEYBOARD));pulse(22);}catch(Exception e){toast("Editing action unavailable");}}
 void space(){closeMenu();if(!editable()){toast("Focus a normal text field first");return;}try{getInputMethod().getCurrentInputConnection().commitText(" ",1,null);pulse(22);}catch(Exception e){toast("Space unavailable");}}
 Rect bounds(){return wm.getCurrentWindowMetrics().getBounds();}
 Rect safe(){Rect r=new Rect(bounds());android.graphics.Insets i=wm.getCurrentWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());r.left+=i.left;r.right-=i.right;r.top+=i.top;r.bottom-=i.bottom;return r;}
 int rotation(){return getResources().getConfiguration().orientation;}
 @Override protected void onServiceConnected(){super.onServiceConnected();live=this;wm=getSystemService(WindowManager.class);inputFlag();IntentFilter f=new IntentFilter();f.addAction(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_USER_PRESENT);if(Build.VERSION.SDK_INT>=33)registerReceiver(power,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(power,f);h.post(check);}
 @Override public void onAccessibilityEvent(AccessibilityEvent e){
  if(e.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)return;
  String pkg=e.getPackageName()==null?"":e.getPackageName().toString(),cls=e.getClassName()==null?"":e.getClassName().toString();
  if(pkg.equals(getPackageName())&&!cls.equals(MainActivity.class.getName()))return;
  // A real selected IME is not a replacement foreground application.
  if(isKeyboard(pkg)){keyboard=true;refresh();return;}
  keyboard=false;
  if(pkg.equals(foreground)&&!Store.sensitive(cls)&&(cls.startsWith("android.widget.")||cls.startsWith("android.view."))){refresh();return;}
  if(!pkg.equals(foreground)||!cls.equals(screen)){closeMenu();if(capturing)closeCapture();foreground=pkg;screen=cls;}
  refresh();
 }
 @Override public void onInterrupt(){closeMenu();clearPending();removeBubble();}
 @Override public void onDestroy(){h.removeCallbacksAndMessages(null);closeMenu();clearPending();removeBubble();try{unregisterReceiver(power);}catch(Exception ignored){}if(live==this)live=null;super.onDestroy();}
 void refresh(){if(wm==null)return;if(!enabled()||locked()){closeMenu();clearPending();removeBubble();return;}if(!valid()){closeMenu();if(capturing)closeCapture();removeBubble();return;}if(!pendingPkg.isEmpty()&&!pendingPkg.equals(foreground)&&capturing)closeCapture();if(!capturing&&!dispatching){ensureBubble();if(bubble!=null&&menu==null)repositionForKeyboard();}}
 void applyState(){h.post(()->{inputFlag();if(!enabled()){closeMenu();clearPending();removeBubble();}else refresh();});}
 GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{color,0xf0203048});d.setCornerRadius(dp(radius));d.setStroke(dp(1),0x88b8d9ff);return d;}
 TextView text(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xffeef6ff);t.setGravity(Gravity.CENTER);t.setPadding(dp(5),dp(3),dp(5),dp(3));return t;}
 WindowManager.LayoutParams params(int w,int he,int x,int y,boolean outside){WindowManager.LayoutParams l=new WindowManager.LayoutParams(w,he,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|(outside?WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH:0),PixelFormat.TRANSLUCENT);l.gravity=Gravity.TOP|Gravity.LEFT;l.x=x;l.y=y;l.setFitInsetsTypes(0);return l;}
 void repositionForKeyboard(){if(bubble==null||bp==null||touchActive)return;Rect r=safe();int y=r.top+Math.round((r.height()-bp.height)*Store.p(this).getFloat("position",.60f));if(keyboard||editable()){android.graphics.Insets ime=wm.getCurrentWindowMetrics().getWindowInsets().getInsets(WindowInsets.Type.ime());int bottom=ime.bottom>0?bounds().bottom-ime.bottom:r.top+Math.round(r.height()*.55f);y=Math.min(y,bottom-bp.height-dp(8));}y=Math.max(r.top,Math.min(r.bottom-bp.height,y));if(bp.y!=y){bp.y=y;try{wm.updateViewLayout(bubble,bp);}catch(Exception ignored){}}}
 boolean touchActive=false;
 void ensureBubble(){if(bubble!=null||wm==null||capturing||dispatching)return;Rect r=safe();int size=dp(Store.p(this).getInt("size",54));right=Store.p(this).getBoolean("right",true);int y=r.top+Math.round((r.height()-size)*Store.p(this).getFloat("position",.60f));bp=params(size,size,right?r.right-size:r.left,y,false);
  TextView v=text("◉",25);v.setContentDescription("ThumbArc. Hold, slide and release for shortcuts. Double tap settings. Triple tap typing. Drag to move.");v.setBackground(shape(0xc14e729d,100));v.setElevation(dp(6));v.setAlpha(Store.p(this).getFloat("opacity",.90f));
  v.setOnTouchListener(new View.OnTouchListener(){float x,y;int ox,oy;boolean moved,held;final Runnable hold=()->{if(bubble!=v||!touchActive||!valid())return;held=true;tapCount=0;h.removeCallbacks(finishTaps);openMenu(false,true);pulse(18);};public boolean onTouch(View w,MotionEvent e){switch(e.getActionMasked()){
   case MotionEvent.ACTION_DOWN:touchActive=true;x=e.getRawX();y=e.getRawY();ox=bp.x;oy=bp.y;moved=false;held=false;h.removeCallbacks(finishTaps);h.postDelayed(hold,340);return true;
   case MotionEvent.ACTION_MOVE:if(held){hover(e.getRawX(),e.getRawY());return true;}if(moved||Math.hypot(e.getRawX()-x,e.getRawY()-y)>dp(10)){moved=true;tapCount=0;h.removeCallbacks(hold);Rect r=safe();bp.x=Math.max(r.left,Math.min(r.right-bp.width,ox+Math.round(e.getRawX()-x)));bp.y=Math.max(r.top,Math.min(r.bottom-bp.height,oy+Math.round(e.getRawY()-y)));try{wm.updateViewLayout(bubble,bp);}catch(Exception ignored){}}return true;
   case MotionEvent.ACTION_UP:touchActive=false;h.removeCallbacks(hold);if(held){hover(e.getRawX(),e.getRawY());Runnable run=hovered>=0&&hovered<menuActions.size()?menuActions.get(hovered):null;closeMenu();if(run!=null&&valid()){pulse(32);run.run();}}else if(moved){Rect r=safe();right=bp.x+bp.width/2>=r.centerX();bp.x=right?r.right-bp.width:r.left;Store.p(ArcService.this).edit().putBoolean("right",right).putFloat("position",Math.max(0,Math.min(1,(bp.y-r.top)/(float)Math.max(1,r.height()-bp.height)))).apply();try{wm.updateViewLayout(bubble,bp);}catch(Exception ignored){}tapCount=0;lastTap=0;}else{long now=SystemClock.elapsedRealtime();tapCount=now-lastTap<=330?tapCount+1:1;lastTap=now;if(tapCount>=3){tapCount=0;lastTap=0;h.removeCallbacks(finishTaps);pulse(18);openMenu(true,false);}else h.postDelayed(finishTaps,340);}return true;
   case MotionEvent.ACTION_CANCEL:touchActive=false;h.removeCallbacks(hold);h.removeCallbacks(finishTaps);tapCount=0;closeMenu();return true;
  }return true;}});try{wm.addView(v,bp);bubble=v;}catch(Exception ignored){}
 }
 void hover(float x,float y){if(!heldMenu||menu==null)return;int hit=-1;float best=Float.MAX_VALUE;for(int i=0;i<menuButtons.size();i++){TextView b=menuButtons.get(i);int[] loc=new int[2];b.getLocationOnScreen(loc);float dx=x-(loc[0]+b.getWidth()/2f),dy=y-(loc[1]+b.getHeight()/2f);if(Math.abs(dx)<=b.getWidth()/2f+dp(5)&&Math.abs(dy)<=b.getHeight()/2f+dp(5)){float d=dx*dx+dy*dy;if(d<best){hit=i;best=d;}}}if(hit==hovered)return;hovered=hit;for(int i=0;i<menuButtons.size();i++){TextView b=menuButtons.get(i);b.setBackground(shape(i==hit?0xff78a9dd:0xf047678d,21));}if(hit>=0)pulse(15);}
 void removeBubble(){touchActive=false;h.removeCallbacks(finishTaps);tapCount=0;if(bubble!=null){try{wm.removeView(bubble);}catch(Exception ignored){}bubble=null;}}
 void openSettings(){closeMenu();try{startActivity(new Intent(this,MainActivity.class).putExtra("profile",foreground).putExtra("screen",screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP));}catch(Exception e){toast("Open ThumbArc from your launcher");}}
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 void closeMenu(){heldMenu=false;typingMenu=false;hovered=-1;menuButtons.clear();menuActions.clear();h.removeCallbacks(dismissMenu);if(menu!=null){try{wm.removeView(menu);}catch(Exception ignored){}menu=null;}}
 void openMenu(boolean typing,boolean hold){openMenuPage(typing,hold,0);}
 void openMenuPage(boolean typing,boolean hold,int requestedPage){
  if(!valid()||bubble==null)return;if(menu!=null)closeMenu();if(typing&&!editable()){toast(Build.VERSION.SDK_INT<33?"Quick Type needs Android 13+":!Store.p(this).getBoolean("typing",false)?"Enable Quick Type in ThumbArc settings":"Focus a normal text field first");return;}heldMenu=hold;typingMenu=typing;
  String pkg=foreground,cls=screen;List<Store.Target> targets=Store.visible(this,pkg,cls);boolean setup=pendingPkg.equals(pkg)&&!pendingName.isEmpty();Rect r=safe();
  int w=Math.min(dp(266),r.width()),he=Math.min(dp(376),r.height());int mx=right?r.right-w:r.left,my=Math.max(r.top,Math.min(r.bottom-he,bp.y+bp.height/2-he/2));
  FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(0x00000000);frame.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_OUTSIDE){closeMenu();return true;}if(e.getActionMasked()==MotionEvent.ACTION_UP){closeMenu();return true;}return true;});
  final float cx=right?w-dp(27):dp(27),cy=he/2f;float radius=Math.min(dp(126),he*.37f);
  View ring=new View(this){Paint p=new Paint(3);@Override protected void onDraw(Canvas c){p.setColor(0x8820324b);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(65));p.setStrokeCap(Paint.Cap.ROUND);c.drawArc(cx-radius,cy-radius,cx+radius,cy+radius,right?90:-90,180,false,p);p.setStrokeWidth(dp(1));p.setColor(0x88b9d9ff);c.drawArc(cx-radius-dp(32),cy-radius-dp(32),cx+radius+dp(32),cy+radius+dp(32),right?90:-90,180,false,p);}};
  frame.addView(ring,new FrameLayout.LayoutParams(-1,-1));
  ArrayList<String> names=new ArrayList<>();ArrayList<Runnable> actions=new ArrayList<>();
  if(typing){names.add("⌫ Delete");actions.add(()->typeKey(KeyEvent.KEYCODE_DEL));names.add("↵ Enter");actions.add(()->typeKey(KeyEvent.KEYCODE_ENTER));names.add("← Cursor");actions.add(()->typeKey(KeyEvent.KEYCODE_DPAD_LEFT));names.add("→ Cursor");actions.add(()->typeKey(KeyEvent.KEYCODE_DPAD_RIGHT));names.add("Space");actions.add(()->space());}
  else if(setup){names.add("Set target");actions.add(()->{closeMenu();startCapture();});}
  else {int pages=Math.max(1,(targets.size()+3)/4);int p=Math.max(0,Math.min(requestedPage,pages-1));if(targets.size()<=5){for(Store.Target t:targets){names.add(t.name);actions.add(()->execute(pkg,cls,t));}}else{for(int i=p*4;i<Math.min(targets.size(),p*4+4);i++){Store.Target t=targets.get(i);names.add(t.name);actions.add(()->execute(pkg,cls,t));}names.add("More "+(p+1)+"/"+pages);actions.add(()->{closeMenu();openMenuPage(false,false,(p+1)%pages);});}names.add("Add / edit");actions.add(()->openSettings());}
  if(names.isEmpty()){names.add("Configure");actions.add(()->openSettings());}
  int n=names.size();for(int i=0;i<n;i++){double angle=Math.toRadians(n==1?0:-76+152.0*i/(n-1));float x=cx+(right?-1:1)*(float)Math.cos(angle)*radius,y=cy+(float)Math.sin(angle)*radius;int bw=dp(102),bh=dp(43);TextView b=text(names.get(i),12);b.setMaxLines(2);b.setBackground(shape(0xf047678d,21));FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(bw,bh);lp.leftMargin=Math.max(0,Math.min(w-bw,Math.round(x-bw/2f)));lp.topMargin=Math.max(0,Math.min(he-bh,Math.round(y-bh/2f)));frame.addView(b,lp);menuButtons.add(b);Runnable action=actions.get(i);menuActions.add(action);b.setOnClickListener(v->{if(!hold){pulse(22);action.run();}});}
  TextView center=text("×",24);center.setBackground(shape(0xf03a5477,100));FrameLayout.LayoutParams c=new FrameLayout.LayoutParams(dp(46),dp(46));c.leftMargin=Math.round(cx-dp(23));c.topMargin=Math.round(cy-dp(23));frame.addView(center,c);center.setOnClickListener(v->closeMenu());center.setOnLongClickListener(v->{openSettings();return true;});center.setContentDescription("Close shortcuts");
  try{WindowManager.LayoutParams mp=params(w,he,mx,my,!hold);if(hold)mp.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;wm.addView(frame,mp);menu=frame;frame.setAlpha(0);frame.setScaleX(.86f);frame.setScaleY(.86f);frame.setPivotX(cx);frame.setPivotY(cy);frame.animate().alpha(1).scaleX(1).scaleY(1).setDuration(155).start();if(!hold)h.postDelayed(dismissMenu,12000);}catch(Exception ignored){}
 }
 void prepare(String pkg,String name,String id,boolean wide){clearPending();pendingPkg=pkg;pendingName=name;pendingId=id;pendingWide=wide;h.postDelayed(()->{if(pendingId.equals(id)){clearPending();toast("Target setup expired");}},120000);}
 void clearPending(){closeCapture();pendingPkg="";pendingName="";pendingId="";}
 void closeCapture(){capturing=false;if(cal!=null){try{wm.removeView(cal);}catch(Exception ignored){}cal=null;}}
 void startCapture(){
  if(!valid()||!foreground.equals(pendingPkg))return;removeBubble();Rect r=safe();String pkg=foreground,cls=screen;capturing=true;selectedX=-1;selectedY=-1;
  FrameLayout f=new FrameLayout(this);f.setBackgroundColor(0x22000000);
  View marker=new View(this){Paint p=new Paint(3);@Override protected void onDraw(Canvas c){if(selectedX<0)return;p.setColor(0xffa9e2ff);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));float x=selectedX-r.left,y=selectedY-r.top;c.drawCircle(x,y,dp(15),p);c.drawLine(x-dp(24),y,x+dp(24),y,p);c.drawLine(x,y-dp(24),x,y+dp(24),p);}};
  f.addView(marker,new FrameLayout.LayoutParams(-1,-1));LinearLayout bar=new LinearLayout(this);bar.setOrientation(1);bar.setPadding(dp(4),dp(3),dp(4),dp(3));bar.setBackground(shape(0xf0203048,12));bar.setClickable(true);TextView hint=text("Tap the navigation target. No actual tap is sent.",13);bar.addView(hint,new LinearLayout.LayoutParams(-1,dp(34)));LinearLayout row=new LinearLayout(this);bar.addView(row);TextView cancel=text("Cancel",14),move=text("Move bar",14),save=text("Save",14);for(TextView b:new TextView[]{cancel,move,save})row.addView(b,new LinearLayout.LayoutParams(0,dp(44),1));FrameLayout.LayoutParams barParams=new FrameLayout.LayoutParams(-1,dp(84),Gravity.TOP);f.addView(bar,barParams);move.setOnClickListener(v->{barParams.gravity=barParams.gravity==Gravity.TOP?Gravity.BOTTOM:Gravity.TOP;bar.setLayoutParams(barParams);});
  f.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_UP){float x=e.getRawX(),y=e.getRawY();if(x>=r.left+dp(3)&&x<=r.right-dp(3)&&y>=r.top+dp(3)&&y<=r.bottom-dp(3)){selectedX=x;selectedY=y;marker.invalidate();hint.setText("Target selected. Save or tap another position.");}return true;}return true;});
  cancel.setOnClickListener(v->{clearPending();refresh();});save.setOnClickListener(v->{if(selectedX<0){toast("Select a target first");return;}if(!valid()||!foreground.equals(pkg)||!screen.equals(cls)){clearPending();refresh();return;}Rect all=bounds();Store.Target target=new Store.Target(pendingId,pendingName,cls,(selectedX-all.left)/all.width(),(selectedY-all.top)/all.height(),all.width(),all.height(),rotation());target.appWide=pendingWide;Store.upsert(this,pkg,target);clearPending();refresh();toast("Shortcut saved");});
  try{wm.addView(f,params(r.width(),r.height(),r.left,r.top,false));cal=f;}catch(Exception e){clearPending();refresh();toast("Target picker unavailable");}
 }
 void execute(String pkg,String cls,Store.Target t){
  closeMenu();if(keyboard||editable()){toast("Close the keyboard before using mapped navigation targets");return;}if(!valid()||!foreground.equals(pkg)||!screen.equals(cls)||!Store.matches(t,screen)){toast("Wrong screen. Open the mapped page first.");return;}Rect all=bounds(),r=safe();
  if(t.rotation!=rotation()||Math.abs(all.width()-t.w)>dp(4)||Math.abs(all.height()-t.h)>dp(4)){toast("Screen size changed. Recalibrate this shortcut.");return;}
  float x=all.left+t.x*all.width(),y=all.top+t.y*all.height();if(!r.contains((int)x,(int)y)){toast("Target outside app area");return;}
  dispatching=true;removeBubble();h.postDelayed(()->{if(!valid()||!foreground.equals(pkg)||!screen.equals(cls)||!Store.targets(this,pkg).stream().anyMatch(x1->x1.id.equals(t.id))){dispatching=false;refresh();return;}Path path=new Path();path.moveTo(x,y);GestureDescription g=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(path,0,70)).build();try{if(!dispatchGesture(g,new GestureResultCallback(){@Override public void onCompleted(GestureDescription d){dispatching=false;h.postDelayed(()->refresh(),180);}@Override public void onCancelled(GestureDescription d){dispatching=false;toast("Tap canceled");refresh();}},h)){dispatching=false;toast("Android declined the tap");refresh();}}catch(Exception e){dispatching=false;toast("Tap unavailable");refresh();}},100);
 }
}
