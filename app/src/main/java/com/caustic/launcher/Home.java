package com.caustic.launcher;

import android.animation.*;
import android.app.*;
import android.app.role.RoleManager;
import android.appwidget.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.animation.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.text.SimpleDateFormat;

public class Home extends Activity {
 static final int PHOTO=51,BIND=52,CONFIG=53,ROLE=54,EXPORT=55,IMPORT=56,THEME_EXPORT=57,HOST=905,EMPTY=-1,ROWS=6;
 static final String[] MODES={"Clear","Dark glass","Tinted","Color"};
 static final class App {
  final String id,label,pkg,group,sortKey,searchText;
  final ComponentName component;
  final ResolveInfo info;
  final int category;
  App(ResolveInfo r,PackageManager pm){
   info=r;
   component=new ComponentName(r.activityInfo.packageName,r.activityInfo.name);
   id=component.flattenToString();
   pkg=component.getPackageName();
   String name;
   try{name=r.loadLabel(pm).toString();}catch(RuntimeException error){name=pkg;}
   label=name;
   category=r.activityInfo.applicationInfo.category;
   sortKey=label.toLowerCase(Locale.ROOT);
   group=classify(this);
   searchText=(label+" "+pkg+" "+group).toLowerCase(Locale.ROOT);
  }
 }
 static class Folder{String id,name;ArrayList<String> items=new ArrayList<>();Folder(String id,String name){this.id=id;this.name=name;}}
 static class Widget{String label="Widget";java.lang.ref.WeakReference<TextView> title;int id,page,height;Widget(int i,int p,int h){id=i;page=p;height=h;}}
 static class Badge{String key;TextView v;Badge(String k,TextView v){key=k;this.v=v;}}
 LinkedHashMap<String,App> apps;
 ArrayList<ArrayList<String>> pages;
 ArrayList<String> dock;
 LinkedHashMap<String,Folder> folders;
 HashSet<String> known;
 ArrayList<Widget> widgets;
 final HashMap<Integer,Integer> stacks=new HashMap<>();final ArrayList<Badge> badges=new ArrayList<>();final ArrayList<TextView> clocks=new ArrayList<>(), dates=new ArrayList<>();
 android.content.SharedPreferences p; final Optics.Scene scene=HomeStore.INSTANCE.scene;Optics.Wall wall;FrameLayout root,viewport,overlay;LinearLayout content;View current,neighbor;int page=0,neighborPage=0;int columns=4,rows=ROWS;boolean edit=false,search=false,drag=false,sliding=false,settling=false,active=false;String selectedMove=null;LinearLayout bottomBar;Map<String,Integer> lastBadgeCounts=Collections.emptyMap();boolean lastBadgeEnabled=false;float sx,sy,delta;int direction;String folderOpen=null;EditText field;LinearLayout results;String filter="All";AppWidgetManager wm;AppWidgetHost host;int pending=-1,pendingPage=-1,pendingHeight=170;String pendingRestore="";TextView pageDots;ValueAnimator pageMotion;final Handler handler=new Handler(Looper.getMainLooper());final DragMotion motion=new DragMotion(this);
 final HomeStore store=HomeStore.INSTANCE;
 final FrameBudget budget=new FrameBudget();
 HomeStore.Catalog catalog;
 Layout layout;
 boolean restoring,ready,frameReady,interactive,hostStarted,wasStopped,centerOpen;
 int epoch;
 long resumeTime;
 TextView island;
 LinearLayout centerList;
 final ArrayList<Runnable> pendingActions=new ArrayList<>();
 final Runnable applyChanges=this::bindStore;
 final Runnable tick=new Runnable(){
  @Override public void run(){
   if(!active || !ready || !frameReady) return;
   if(!clocks.isEmpty()){
    String now=new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date());
    for(TextView clock:clocks) if(!now.contentEquals(clock.getText())) clock.setText(now);
    String today=new SimpleDateFormat("EEEE, MMMM d",Locale.getDefault()).format(new Date());
    for(TextView date:dates) if(!today.contentEquals(date.getText())) date.setText(today);
   }
   handler.postDelayed(this,60010-System.currentTimeMillis()%60000);
  }
 };
 final Window.OnFrameMetricsAvailableListener frames=(window,metrics,drops)->{
  if(active && frameReady && metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME)==0)
   scene.performance(budget.sample(metrics.getMetric(FrameMetrics.TOTAL_DURATION),
       metrics.getMetric(FrameMetrics.DEADLINE)));
 };

 int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
 boolean pro(){return store.pro;}
 int optic(String key){return pro()?p.getInt(key,85):85;}
 int tintColor(){return pro()?p.getInt("tint",0xffa5baff):0xffa5baff;}
 boolean highQuality(){return pro()&&p.getBoolean("hq",false);}
 String mode(){String m=p.getString("mode","Clear");return pro()||m.equals("Color")?m:"Clear";}
 int slots(){return columns*rows;}

 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  getWindow().setDecorFitsSystemWindows(false);
  getWindow().setNavigationBarContrastEnforced(false);
  if(b!=null){
   pending=b.getInt("pending",-1);
   pendingPage=b.getInt("pendingPage",-1);
   pendingHeight=b.getInt("pendingHeight",170);
   pendingRestore=b.getString("pendingRestore","");
  }
  store.attach(this);
  if(!ready){
   root=new FrameLayout(this);
   wall=new Optics.Wall(this,scene);
   root.addView(wall,new FrameLayout.LayoutParams(-1,-1));
   TextClock clock=new TextClock(this);
   clock.setTextSize(45);
   clock.setGravity(Gravity.CENTER);
   clock.setTextColor(Color.WHITE);
   root.addView(clock,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));
   setContentView(root);
  }
  getWindow().addOnFrameMetricsAvailableListener(frames,handler);
 }

 void loadError(){
  if(isDestroyed())return;
  new AlertDialog.Builder(this).setTitle("Could not read the saved layout")
      .setMessage("Your saved layout was left intact. You can retry or choose a different Home app.")
      .setPositiveButton("Retry",(d,i)->store.retryLayout())
      .setNegativeButton("Home settings",(d,i)->startActivity(new Intent(Settings.ACTION_HOME_SETTINGS))).show();
 }

 void bindStore(){
  if(isDestroyed() || store.catalog==null || store.layout==null) return;
  if(restoring)return;
  if(ready && layout==store.layout && catalog==store.catalog) return;
  handler.removeCallbacks(applyChanges);
  if(ready){
   if(!active || !frameReady) return;
   if(sliding || settling || drag || motion.candidate!=null || overlay!=null || edit){
    if(overlay==null && !edit)handler.postDelayed(applyChanges,120);
    return;
   }
  }
  // New library-only apps should not evict a perfectly usable page or widget.
  boolean redraw=layout!=store.layout || page<0 || library() || p.getBoolean("auto_add",false)
      || visibleAppsChanged(store.catalog);
  boolean libraryBefore=ready && library();
  boolean initialize=layout!=store.layout;
  if(initialize){
   p=store.prefs;
   layout=store.layout;
   pages=layout.pages; dock=layout.dock; folders=layout.folders;
   widgets=layout.widgets; known=layout.known;
   stacks.clear();
   scene.configure(p,ready);
  }
  catalog=store.catalog;
  apps=catalog.apps;
  reconcile();
  if(initialize) page=homePage();
  else if(libraryBefore) page=pages.size();
  ready=true;
  if(!redraw)return;
  render();
  if(active) watchFrame();
 }

 boolean visibleAppsChanged(HomeStore.Catalog next){
  for(String k:dock)if(apps.get(k)!=next.apps.get(k))return true;
  for(String k:pages.get(page)){
   if(apps.get(k)!=next.apps.get(k))return true;
   Folder f=folders.get(k);
   if(f!=null)for(String child:f.items)if(apps.get(child)!=next.apps.get(child))return true;
  }
  return false;
 }

 void reconcile(){
  if(layout.initialized && known.equals(apps.keySet())) return;
  if(!layout.initialized){
   for(String hint:new String[]{"phone","message","chrome","camera"})
    for(App a:apps.values())if(a.sortKey.contains(hint)&&!dock.contains(a.id)&&dock.size()<4){dock.add(a.id);break;}
   for(App a:apps.values())if(!dock.contains(a.id))append(a.id);
   layout.initialized=true;
  } else if(p.getBoolean("auto_add",false)){
   for(App a:apps.values())if(!known.contains(a.id))append(a.id);
  }
  known.clear();
  known.addAll(apps.keySet());
  for(ArrayList<String> row:pages)for(int i=0;i<row.size();i++)
   if(!apps.containsKey(row.get(i))&&!folders.containsKey(row.get(i)))row.set(i,"");
  dock.removeIf(k->!apps.containsKey(k));
  for(Folder f:folders.values())f.items.removeIf(k->!apps.containsKey(k));
  save();
 }

 @Override protected void onSaveInstanceState(Bundle b){
  b.putInt("pending",pending);b.putInt("pendingPage",pendingPage);
  b.putInt("pendingHeight",pendingHeight);b.putString("pendingRestore",pendingRestore);
  super.onSaveInstanceState(b);
 }

 @Override protected void onResume(){
  resumeTime=Perf.start();
  super.onResume();
  active=true; wasStopped=false; frameReady=false; interactive=false;
  watchFrame();
  Perf.end("activity_resume",resumeTime);
 }

 void watchFrame(){
  if(!ready || frameReady) return;
  int token=++epoch;
  View decor=getWindow().getDecorView();
  Runnable committed=()->{
   if(token!=epoch || !active || frameReady || isDestroyed()) return;
   frameReady=true;
   Perf.end("first_frame",resumeTime);
   checkInteractive();
   handler.post(()->{if(active && token==epoch)afterFrame();});
  };
  if(decor.isHardwareAccelerated())decor.getViewTreeObserver().registerFrameCommitCallback(committed);
  else {
   decor.getViewTreeObserver().addOnDrawListener(new ViewTreeObserver.OnDrawListener(){
    boolean posted;
    public void onDraw(){
     if(posted)return;
     posted=true;
     decor.post(()->{
      if(decor.getViewTreeObserver().isAlive())decor.getViewTreeObserver().removeOnDrawListener(this);
      committed.run();
     });
    }
   });
  }
  decor.invalidate();
 }

 @Override public void onWindowFocusChanged(boolean focus){
  super.onWindowFocusChanged(focus);
  if(focus) checkInteractive();
 }

 void checkInteractive(){
  if(active && frameReady && hasWindowFocus() && !interactive && ready && !settling && root.isShown()){
   interactive=true;
   Perf.end("interactive",resumeTime);
  }
 }

 void afterFrame(){
  bindStore();
  for(Runnable action:new ArrayList<>(pendingActions)) action.run();
  pendingActions.clear();
  if(!widgets.isEmpty()) startWidgets();
  onCountsChanged();
  handler.removeCallbacks(tick);
  handler.post(tick);
  if(!p.getBoolean("welcome",false)){
   p.edit().putBoolean("welcome",true).apply();
   new AlertDialog.Builder(this).setTitle("Welcome to Caustic")
       .setMessage("Set Caustic as your Home app using Android's normal chooser, or explore first. The gear next to Search always opens customization.")
       .setPositiveButton("Set default launcher",(d,i)->defaultHome()).setNegativeButton("Explore",null).show();
  }
 }

 void afterReady(Runnable action){
  if(active && ready && frameReady) action.run();
  else pendingActions.add(action);
 }

 @Override protected void onPause(){
  active=false; frameReady=false; epoch++;
  if(drag || motion.candidate!=null)motion.cancel();
  if(sliding || settling)cancelSlide();
  handler.removeCallbacks(tick);
  handler.removeCallbacks(applyChanges);
  super.onPause();
 }

 void cancelSlide(){
  if(pageMotion!=null){pageMotion.removeAllListeners();pageMotion.cancel();pageMotion=null;}
  sliding=settling=false;
  if(neighbor!=null)viewport.removeView(neighbor);
  neighbor=null;
  current.setTranslationX(0);
  pruneDetached();
 }

 @Override protected void onStop(){wasStopped=true;super.onStop();}

 @Override protected void onDestroy(){
  store.detach(this);
  getWindow().removeOnFrameMetricsAvailableListener(frames);
  if(hostStarted)try{host.stopListening();}catch(RuntimeException ignored){}
  handler.removeCallbacksAndMessages(null);
  super.onDestroy();
 }

 @Override public void onTrimMemory(int level){
  super.onTrimMemory(level);
  if(level>=TRIM_MEMORY_RUNNING_LOW && level!=TRIM_MEMORY_UI_HIDDEN)store.icons.trim();
 }

 @Override public void onNewIntent(Intent i){
  long t=Perf.start();
  super.onNewIntent(i);
  if(!ready)return;
  if(overlay!=null)closeOverlay();
  // Preserve the exact normal page on app return. A deliberate second Home goes to default.
  int dest=wasStopped && page>=0 && page<pages.size()?page:homePage();
  if(edit || page!=dest){page=dest;edit=false;selectedMove=null;render();}
  Perf.end("home_intent",t);
 }

 @Override public void onConfigurationChanged(Configuration c){
  super.onConfigurationChanged(c);
  if(ready)render();
 }
 @Override public void onBackPressed(){
  if(overlay!=null){closeOverlay();return;}
  if(!ready)return;
  if(edit){edit=false;render();return;}
  if(page!=homePage()){page=homePage();render();return;}
  super.onBackPressed();
 }

 void toast(String s){
  if(Looper.myLooper()!=Looper.getMainLooper()){HomeStore.MAIN.post(()->toast(s));return;}
  if(!isDestroyed()) Toast.makeText(this,s,Toast.LENGTH_SHORT).show();
 }
 TextView text(String s,int size,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextColor(0xfff7f8ff);t.setTextSize(size);t.setGravity(Gravity.CENTER);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
 LinearLayout vert(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
 LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 Optics.Lens lens(float r){return new Optics.Lens(this,r,false);}
 View pill(String s,Runnable run){Optics.Lens l=lens(25);TextView t=text(s,13,true);t.setPadding(dp(14),dp(9),dp(14),dp(9));l.addView(t,new FrameLayout.LayoutParams(-2,-2));l.setContentDescription(s);l.setOnClickListener(v->run.run());return l;}
 void section(LinearLayout l,String s){TextView t=text(s,16,true);t.setGravity(Gravity.START);t.setPadding(dp(9),dp(12),dp(4),dp(6));l.addView(t);}
 void save(){store.save();}
 void pruneDetached(){
  motion.slots.removeIf(slot->!slot.v.isAttachedToWindow());
  badges.removeIf(b->!b.v.isAttachedToWindow());
  clocks.removeIf(c->!c.isAttachedToWindow());
  dates.removeIf(d->!d.isAttachedToWindow());
 }
 void append(String key){for(ArrayList<String> l:pages){for(int i=0;i<24;i++){if(i>=l.size()){l.add(key);return;}if(l.get(i).isEmpty()){l.set(i,key);return;}}}ArrayList<String> l=new ArrayList<>();l.add(key);pages.add(l);}
 void clearPlacement(String k){for(ArrayList<String> l:pages)for(int i=0;i<l.size();i++)if(l.get(i).equals(k))l.set(i,"");dock.remove(k);for(Folder f:folders.values())f.items.remove(k);}
 void place(String k,int pg,int i){if(p.getBoolean("layout_lock",false)){toast("Unlock layout in Customize");return;}if(pg<0||pg>=pages.size()||i<0)return;ArrayList<String> l=pages.get(pg);while(l.size()<=i)l.add("");String old=l.get(i);int oldPg=-1,oldSlot=-1;for(int a=0;a<pages.size();a++){int b=pages.get(a).indexOf(k);if(b>=0){oldPg=a;oldSlot=b;break;}}clearPlacement(k);l.set(i,k);if(!old.isEmpty()&&!old.equals(k)){if(oldPg>=0)pages.get(oldPg).set(oldSlot,old);else append(old);}save();render();}
 void dockAt(String k,int index){if(p.getBoolean("layout_lock",false)){toast("Unlock layout first");return;}if(!apps.containsKey(k))return;int old=dock.indexOf(k);if(old==index)return;if(old>=0){Collections.swap(dock,old,index);}else{clearPlacement(k);if(index<dock.size()){String displaced=dock.set(index,k);append(displaced);}else if(dock.size()<4)dock.add(k);}selectedMove=null;save();render();}
 void putDock(String k){if(p.getBoolean("layout_lock",false)){toast("Unlock layout first");return;}if(!apps.containsKey(k))return;clearPlacement(k);if(dock.size()==4)append(dock.remove(3));dock.add(k);save();render();}
 boolean library(){return page==pages.size();}
 void render(){
  centerOpen=false;centerList=null;
  if(catalog!=store.catalog&&!edit)handler.post(applyChanges);
  motion.clearViews();if(pageMotion!=null){pageMotion.removeAllListeners();pageMotion.cancel();pageMotion=null;}if(field!=null&&search)getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(),0);overlay=null;search=false;folderOpen=null;field=null;results=null;sliding=false;settling=false;neighbor=null;badges.clear();clocks.clear();dates.clear();page=Math.max(-1,Math.min(page,pages.size()));
  boolean wide=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;columns=wide?6:4;rows=wide?4:6;
  root=new FrameLayout(this);wall=new Optics.Wall(this,scene);root.addView(wall,new FrameLayout.LayoutParams(-1,-1));content=vert();root.addView(content,new FrameLayout.LayoutParams(-1,-1));setContentView(root);
  root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());content.setPadding(dp(12)+a.left,dp(6)+a.top,dp(12)+a.right,dp(5)+a.bottom);return i;});root.requestApplyInsets();
  addIsland();
  if(edit){LinearLayout top=row();top.addView(pill("+ Widget",()->widgetPicker(page>=0&&page<pages.size()?page:-1)));top.addView(pill("Customize",()->settings()));top.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));top.addView(pill("Done",()->{selectedMove=null;edit=false;render();}));content.addView(top);}
  viewport=new FrameLayout(this);viewport.setClipChildren(true);content.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));current=makePage(page);viewport.addView(current,new FrameLayout.LayoutParams(-1,-1));
  bottomBar=vert();content.addView(bottomBar);buildBottom();refreshBadges();
 }
 void buildBottom(){bottomBar.removeAllViews();LinearLayout nav=row();nav.setGravity(Gravity.CENTER);boolean homePage=page>=0&&page<pages.size();
  if(homePage){if(edit){View prev=pill("‹",()->{page=Math.max(0,page-1);render();});dropPage(prev,-1);nav.addView(prev);nav.addView(pill("+ Page",()->{pages.add(new ArrayList<>());page=pages.size()-1;save();render();}));View next=pill("›",()->{page=Math.min(pages.size()-1,page+1);render();});dropPage(next,1);nav.addView(next);nav.addView(pill("Pages",()->managePages()));}
   else {nav.addView(pill("⌕ Search",()->openSearch(false)));nav.addView(pill("⚙ Customize",()->settings()));}pageDots=text(dots(),12,false);pageDots.setContentDescription("Page "+(page+1)+" of "+pages.size());pageDots.setOnClickListener(v->managePages());bottomBar.addView(pageDots,new LinearLayout.LayoutParams(-1,dp(18)));}
  else{nav.addView(pill("Home",()->{page=0;render();}));nav.addView(pill("⚙ Customize",()->settings()));}
  LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,-2);np.bottomMargin=dp(7);bottomBar.addView(nav,np);
  if(edit&&selectedMove!=null){TextView info=text("Select a destination slot or page · tap here to cancel",11,true);info.setOnClickListener(v->{selectedMove=null;render();});bottomBar.addView(info);}
  if(homePage&&p.getBoolean("show_dock",true))bottomBar.addView(makeDock(),new LinearLayout.LayoutParams(-1,dp(82)));
 }
 void dropPage(View v,int step){v.setOnDragListener((view,e)->{if(e.getAction()==DragEvent.ACTION_DRAG_ENTERED)view.setAlpha(.65f);if(e.getAction()==DragEvent.ACTION_DRAG_EXITED||e.getAction()==DragEvent.ACTION_DRAG_ENDED)view.setAlpha(1);if(e.getAction()==DragEvent.ACTION_DROP&&e.getLocalState() instanceof String){String key=(String)e.getLocalState();int dest=page+step;if(dest<0)return false;if(dest>=pages.size())pages.add(new ArrayList<>());drag=false;selectedMove=null;moveToPage(key,dest);return true;}return true;});}
 void moveToPage(String key,int dest){if(p.getBoolean("layout_lock",false)){toast("Unlock layout first");return;}clearPlacement(key);ArrayList<String> list=pages.get(dest);int slot=list.indexOf("");if(slot<0)list.add(key);else list.set(slot,key);page=dest;save();render();}
 View makeDock(){Optics.Lens d=lens(31);LinearLayout r=row();r.setPadding(dp(6),dp(5),dp(6),dp(5));r.setGravity(Gravity.CENTER);d.addView(r,new FrameLayout.LayoutParams(-1,-1));for(int i=0;i<dock.size();i++){final int at=i;String k=dock.get(i);View cell=tile(k,false);motion.slot(cell,-2,at,k,true);cell.setOnDragListener((v,e)->{if(e.getAction()==DragEvent.ACTION_DROP&&e.getLocalState() instanceof String){drag=false;dockAt((String)e.getLocalState(),at);return true;}return true;});r.addView(cell,new LinearLayout.LayoutParams(0,-1,1));}while(r.getChildCount()<4){FrameLayout blank=new FrameLayout(this);motion.slot(blank,-2,r.getChildCount(),"",true);if(edit){TextView t=text("+",27,false);blank.addView(t,new FrameLayout.LayoutParams(-1,-1));blank.setOnClickListener(v->chooseApp("Add to dock",a->putDock(a.id)));}r.addView(blank,new LinearLayout.LayoutParams(0,-1,1));}d.setOnDragListener((v,e)->{if(e.getAction()==DragEvent.ACTION_DROP&&e.getLocalState() instanceof String){drag=false;putDock((String)e.getLocalState());return true;}if(e.getAction()==DragEvent.ACTION_DRAG_ENDED)drag=false;return true;});return d;}
 View makePage(int pg){if(pg<0)return today();if(pg>=pages.size())return libraryView();LinearLayout g=vert();g.setGravity(Gravity.TOP);g.setOnLongClickListener(v->{edit=true;render();return true;});ArrayList<Widget> ww=widgetsFor(pg);boolean date=p.getBoolean("clock",false)&&pg==0;boolean has=!ww.isEmpty()||date;
  if(has){View w=ww.isEmpty()?clock():stack(pg,ww);LinearLayout.LayoutParams wl=new LinearLayout.LayoutParams(-1,dp(ww.isEmpty()?112:Math.min(200,ww.get(Math.floorMod(stacks.getOrDefault(pg,0),ww.size())).height)));wl.bottomMargin=dp(6);g.addView(w,wl);}
  ArrayList<String> list=pages.get(pg);int maxRows=has?Math.max(2,rows-2):rows;int n=Math.max(maxRows,(list.size()+columns-1)/columns);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);LinearLayout rowsView=vert();scroll.addView(rowsView);g.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));int fixed=dp(p.getBoolean("large",false)?88:86);
  for(int r=0;r<n;r++){LinearLayout line=row();rowsView.addView(line,new LinearLayout.LayoutParams(-1,fixed));for(int j=0;j<columns;j++){int index=r*columns+j;String key=index<list.size()?list.get(index):"";View cell=key.isEmpty()?new FrameLayout(this):tile(key,true);if(key.isEmpty())cell.setOnLongClickListener(v->{edit=true;render();return true;});final int slot=index;motion.slot(cell,pg,index,key,false);if(edit&&key.isEmpty())cell.setOnClickListener(v->{if(selectedMove!=null){String k=selectedMove;selectedMove=null;place(k,pg,slot);}else chooseApp("Add to slot",app->place(app.id,pg,slot));});cell.setOnDragListener((v,e)->{if(e.getAction()==DragEvent.ACTION_DROP&&e.getLocalState() instanceof String){String k=(String)e.getLocalState();drag=false;if(!k.equals(key)){if(folders.containsKey(key)&&apps.containsKey(k)){clearPlacement(k);folders.get(key).items.add(k);save();render();}else place(k,pg,slot);}return true;}if(e.getAction()==DragEvent.ACTION_DRAG_ENDED)drag=false;return true;});line.addView(cell,new LinearLayout.LayoutParams(0,-1,1));}}
  if(edit&&list.stream().allMatch(String::isEmpty)){rowsView.addView(pill("Add apps",()->chooseApp("Add to Home",a->{place(a.id,pg,0);})));}return g;
 }
 View tile(String key,boolean label){LinearLayout cell=vert();cell.setGravity(Gravity.CENTER);App a=apps.get(key);Folder f=folders.get(key);int size=p.getBoolean("large",false)?63:57;FrameLayout holder=new FrameLayout(this);cell.addView(holder,new LinearLayout.LayoutParams(dp(size+8),dp(size+6)));Optics.Lens glass=new Optics.Lens(this,size*.27f,true);holder.addView(glass,new FrameLayout.LayoutParams(dp(size),dp(size),Gravity.CENTER));
  if(f!=null){LinearLayout grid=vert();grid.setPadding(dp(6),dp(6),dp(6),dp(6));glass.addView(grid,new FrameLayout.LayoutParams(-1,-1));for(int y=0;y<2;y++){LinearLayout rr=row();grid.addView(rr,new LinearLayout.LayoutParams(-1,0,1));for(int x=0;x<2;x++){int i=y*2+x;App aa=i<f.items.size()?apps.get(f.items.get(i)):null;View iv=aa==null?new View(this):glyph(aa,true);rr.addView(iv,new LinearLayout.LayoutParams(0,-1,1));}}}else if(a!=null){boolean clear=!mode().equals("Color");View icon=glyph(a,clear);int glyph=clear?dp(size*.68f):dp(size-8);glass.addView(icon,new FrameLayout.LayoutParams(glyph,glyph,Gravity.CENTER));}
  TextView badge=text("",11,true);badge.setPadding(dp(5),0,dp(5),0);GradientDrawable bg=new GradientDrawable();bg.setColor(mode().equals("Color")?0xfff2494d:0xffe7e7ef);bg.setCornerRadius(dp(12));badge.setBackground(bg);if(!mode().equals("Color"))badge.setTextColor(0xff6d718a);FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(-2,dp(18),Gravity.TOP|Gravity.RIGHT);holder.addView(badge,bp);badge.setVisibility(View.GONE);Badge marker=new Badge(key,badge);badges.add(marker);
  if(p.getBoolean("badges",false)&&Badges.connected)showBadge(marker,true);
  String name=f!=null?f.name:a!=null?a.label:"App";if(label&&!p.getBoolean("large",false)){TextView t=text(name,11,false);t.setSingleLine(true);t.setEllipsize(TextUtils.TruncateAt.END);t.setShadowLayer(dp(2),0,dp(1),0xaa000000);cell.addView(t,new LinearLayout.LayoutParams(-1,-2));}
  motion.source(cell,key);cell.setContentDescription(name);cell.setOnClickListener(v->{if(edit){if(selectedMove!=null&&!selectedMove.equals(key)){String k=selectedMove;selectedMove=null;int pos=pages.get(Math.max(0,Math.min(page,pages.size()-1))).indexOf(key);if(pos>=0)place(k,page,pos);else if(dock.contains(key))dockAt(k,dock.indexOf(key));else render();}else contextMenu(key);return;}if(f!=null)openFolder(f);else launch(key,glass);});cell.setOnLongClickListener(v->{contextMenu(key);return true;});
  if(edit){TextView minus=text("−",16,true);GradientDrawable b=new GradientDrawable();b.setColor(0xffced5e2);b.setCornerRadius(dp(20));minus.setBackground(b);minus.setTextColor(0xff232c3f);FrameLayout.LayoutParams mp=new FrameLayout.LayoutParams(dp(19),dp(19),Gravity.TOP|Gravity.LEFT);holder.addView(minus,mp);minus.setOnClickListener(v->contextMenu(key));ObjectAnimator jig=ObjectAnimator.ofFloat(glass,"rotation",-1.5f,1.5f);jig.setDuration(170);jig.setRepeatCount(ValueAnimator.INFINITE);jig.setRepeatMode(ValueAnimator.REVERSE);glass.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){jig.start();}public void onViewDetachedFromWindow(View v){jig.cancel();}});}
  return cell;
 }
 void startDrag(View v,String k){if(p.getBoolean("layout_lock",false)){toast("Unlock layout in Customize");return;}selectedMove=null;if(drag)return;drag=v.startDragAndDrop(ClipData.newPlainText("app",k),new View.DragShadowBuilder(v),k,0);}
 View glyph(App a,boolean clear){
  ImageView iv=new ImageView(this);
  store.icons.bind(this,a,clear,iv);
  return iv;
 }
 void refreshBadges(){boolean on=p.getBoolean("badges",false)&&Badges.connected;for(Badge b:badges)showBadge(b,on);}
 void showBadge(Badge b,boolean on){int count=0;App a=apps.get(b.key);Folder f=folders.get(b.key);if(on){if(a!=null)count=Badges.counts.getOrDefault(a.pkg,0);if(f!=null)for(String k:f.items){App aa=apps.get(k);if(aa!=null)count+=Badges.counts.getOrDefault(aa.pkg,0);}}int visibility=count>0?View.VISIBLE:View.GONE;if(b.v.getVisibility()!=visibility)b.v.setVisibility(visibility);if(count>0){String t=count>99?"99+":""+count;if(!t.contentEquals(b.v.getText()))b.v.setText(t);}}
 void launch(String k,View v){if(drag)return;App a=apps.get(k);if(a==null)return;try{Intent i=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);if(search)closeOverlay();if(v!=null&&v.isAttachedToWindow()){v.animate().scaleX(.88f).scaleY(.88f).setDuration(75).withEndAction(()->{v.setScaleX(1);v.setScaleY(1);openApp(i,v);}).start();}else openApp(i,null);}catch(Exception e){toast("App unavailable");}}
 void openApp(Intent i,View source){try{if(source!=null&&source.isAttachedToWindow())startActivity(i,ActivityOptions.makeScaleUpAnimation(source,0,0,source.getWidth(),source.getHeight()).toBundle());else startActivity(i);}catch(Exception e){toast("Android could not open app");}}
 void openFolder(Folder f){closeOverlay();folderOpen=f.id;LinearLayout panel=panel(f.name,32);ScrollView sc=new ScrollView(this);LinearLayout list=vert();sc.addView(list);panel.addView(sc,new LinearLayout.LayoutParams(-1,dp(Math.min(350,Math.max(90,((f.items.size()+2)/3)*88)))));grid(list,f.items,3);panel.addView(pill("Done",()->closeOverlay()));}
 void contextMenu(String key){if(p.getBoolean("layout_lock",false)){toast("Unlock layout in Customize");return;}App a=apps.get(key);Folder f=folders.get(key);if(a==null&&f==null)return;closeOverlay();LinearLayout panel=panel(f!=null?f.name:a.label,26);
  action(panel,"Edit Home Screen",()->{closeOverlay();edit=true;render();});action(panel,"Move to slot (tap destination)",()->{closeOverlay();selectedMove=key;edit=true;page=Math.max(0,Math.min(page,pages.size()-1));render();});
  if(f!=null){action(panel,"Rename folder",()->{closeOverlay();rename(f);});action(panel,"Dissolve folder",()->{closeOverlay();clearPlacement(key);folders.remove(key);for(String k:f.items)append(k);save();render();});}
  else{action(panel,p.getBoolean("experimental:"+a.id,false)?"Disable experimental clear icon":"Try stronger clear icon",()->{closeOverlay();experimentalIcon(a);});action(panel,p.getBoolean("original:"+a.id,false)?"Use automatic clear icon":"Use original icon",()->{closeOverlay();toggle("original:"+a.id,false);});action(panel,"Add / move to Home",()->{closeOverlay();movePage(key);});action(panel,"Move to Dock",()->{closeOverlay();putDock(key);});action(panel,"Add to folder",()->{closeOverlay();chooseFolder(key);});action(panel,"Remove from Home only",()->{closeOverlay();clearPlacement(key);save();render();});action(panel,"App info",()->{closeOverlay();startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+a.pkg)));});}action(panel,"Cancel",()->closeOverlay());}
 LinearLayout panel(String title,int radius){overlay=new FrameLayout(this);overlay.setBackgroundColor(0x45101a30);overlay.setOnClickListener(v->closeOverlay());root.addView(overlay,new FrameLayout.LayoutParams(-1,-1));Optics.Lens card=lens(radius);card.shadeOverride=.23f;FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER);cp.setMargins(dp(35),0,dp(35),0);overlay.addView(card,cp);card.setClickable(true);overlay.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());overlay.setPadding(a.left,a.top,a.right,a.bottom);return insets;});overlay.requestApplyInsets();LinearLayout l=vert();l.setPadding(dp(15),dp(12),dp(15),dp(14));card.addView(l,new FrameLayout.LayoutParams(-1,-2));TextView t=text(title,20,true);t.setPadding(0,0,0,dp(8));l.addView(t);card.setScaleX(.87f);card.setScaleY(.87f);card.setAlpha(.4f);card.animate().scaleX(1).scaleY(1).alpha(1).setInterpolator(new OvershootInterpolator(.55f)).setDuration(p.getBoolean("reduce_motion",false)?0:240).start();return l;}
 void action(LinearLayout panel,String label,Runnable run){TextView t=text(label,15,false);t.setPadding(dp(9),dp(12),dp(9),dp(12));t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);panel.addView(t);t.setOnClickListener(v->run.run());View line=new View(this);line.setBackgroundColor(0x30ffffff);panel.addView(line,new LinearLayout.LayoutParams(-1,1));}
 void closeOverlay(){
  centerOpen=false;centerList=null;
  if(catalog!=store.catalog && !edit)handler.post(applyChanges);
  if(overlay!=null && getCurrentFocus() instanceof EditText)
   getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getCurrentFocus().getWindowToken(),0);
  if(overlay!=null)root.removeView(overlay);overlay=null;search=false;field=null;results=null;folderOpen=null;badges.removeIf(b->!b.v.isAttachedToWindow());}
 void rename(Folder f){closeOverlay();LinearLayout l=panel("Folder name",28);EditText t=new EditText(this);t.setSingleLine(true);t.setTextColor(Color.WHITE);t.setText(f.name);t.selectAll();t.setPadding(dp(12),dp(8),dp(12),dp(8));Optics.Lens input=lens(16);input.shadeOverride=.3f;t.setBackgroundColor(Color.TRANSPARENT);input.addView(t,new FrameLayout.LayoutParams(-1,dp(52)));l.addView(input);action(l,"Save",()->{String n=t.getText().toString().trim();if(!n.isEmpty())f.name=n;closeOverlay();save();render();});action(l,"Cancel",()->closeOverlay());t.requestFocus();t.postDelayed(()->{if(t.isAttachedToWindow())getSystemService(InputMethodManager.class).showSoftInput(t,InputMethodManager.SHOW_IMPLICIT);},220);}
 void chooseFolder(String key){ArrayList<Folder> ff=new ArrayList<>(folders.values());ArrayList<String> labels=new ArrayList<>();for(Folder f:ff)labels.add(f.name);labels.add("New folder");glassChoices("Add to folder",labels.toArray(new String[0]),i->{clearPlacement(key);Folder f;if(i==ff.size()){f=new Folder("folder:"+UUID.randomUUID(),"Folder");folders.put(f.id,f);append(f.id);}else f=ff.get(i);f.items.add(key);save();render();if(i==ff.size())rename(f);});}
 void movePage(String key){ArrayList<String> options=new ArrayList<>();for(int i=0;i<pages.size();i++)options.add("Page "+(i+1));options.add("New page");glassChoices("Choose Home page",options.toArray(new String[0]),i->{if(i==pages.size())pages.add(new ArrayList<>());clearPlacement(key);ArrayList<String> list=pages.get(i);int slot=list.indexOf("");if(slot<0)list.add(key);else list.set(slot,key);page=i;save();render();});}
 void grid(LinearLayout l,List<String> keys,int cols){for(int i=0;i<keys.size();i+=cols){LinearLayout r=row();l.addView(r,new LinearLayout.LayoutParams(-1,dp(84)));for(int j=0;j<cols;j++)r.addView(i+j<keys.size()?tile(keys.get(i+j),true):new View(this),new LinearLayout.LayoutParams(0,-1,1));}}
 String category(App a){return a.group;}
 static String classify(App a){String x=(a.label+" "+a.pkg).toLowerCase(Locale.ROOT);if(a.category==ApplicationInfo.CATEGORY_GAME)return "Games";if(a.category==ApplicationInfo.CATEGORY_SOCIAL||x.matches(".*(message|whatsapp|telegram|discord|instagram|chat|signal).*"))return "Social";if(a.category==ApplicationInfo.CATEGORY_AUDIO||x.matches(".*(music|spotify|sound|podcast).*"))return "Music";if(a.category==ApplicationInfo.CATEGORY_VIDEO||x.matches(".*(youtube|video|netflix).*"))return "Entertainment";if(a.category==ApplicationInfo.CATEGORY_IMAGE||x.matches(".*(camera|gallery|photo).*"))return "Creativity";if(a.category==ApplicationInfo.CATEGORY_MAPS||x.matches(".*(maps|travel|transit|booking).*"))return "Travel";if(a.category==ApplicationInfo.CATEGORY_PRODUCTIVITY||x.matches(".*(calendar|notes|mail|docs|drive|office|school).*"))return "Productivity";if(a.category==ApplicationInfo.CATEGORY_NEWS)return "Information";if(x.matches(".*(settings|clock|calculator|file|phone|tools|system).*"))return "Utilities";return "Other";}
 View libraryView(){ScrollView sc=new ScrollView(this);sc.setVerticalScrollBarEnabled(false);LinearLayout l=vert();sc.addView(l);l.addView(pill("⌕ App Library",()->openSearch(true)));l.addView(pill("Library-only apps",()->libraryOnly()));TreeMap<String,ArrayList<String>> cats=catalog.categories;ArrayList<Map.Entry<String,ArrayList<String>>> entries=new ArrayList<>(cats.entrySet());
  for(int i=0;i<entries.size();i+=2){LinearLayout r=row();r.setGravity(Gravity.TOP);l.addView(r,new LinearLayout.LayoutParams(-1,-2));for(int j=0;j<2;j++){int index=i+j;LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(188),1);lp.setMargins(dp(4),dp(6),dp(4),dp(6));if(index>=entries.size()){r.addView(new View(this),lp);continue;}Map.Entry<String,ArrayList<String>> e=entries.get(index);LinearLayout col=vert();Optics.Lens lens=lens(26);lens.setPadding(dp(4),dp(4),dp(4),dp(4));LinearLayout mini=vert();lens.addView(mini,new FrameLayout.LayoutParams(-1,-1));for(int y=0;y<2;y++){LinearLayout rr=row();mini.addView(rr,new LinearLayout.LayoutParams(-1,0,1));for(int x=0;x<2;x++){int k=y*2+x;if(k<3&&k<e.getValue().size())rr.addView(tile(e.getValue().get(k),false),new LinearLayout.LayoutParams(0,-1,1));else if(k==3&&e.getValue().size()>3){TextView more=text("•••",25,true);more.setOnClickListener(v->categoryPanel(e.getKey(),e.getValue()));rr.addView(more,new LinearLayout.LayoutParams(0,-1,1));}else rr.addView(new View(this),new LinearLayout.LayoutParams(0,-1,1));}}col.addView(lens,new LinearLayout.LayoutParams(-1,0,1));TextView name=text(e.getKey(),13,true);name.setOnClickListener(v->categoryPanel(e.getKey(),e.getValue()));col.addView(name,new LinearLayout.LayoutParams(-1,dp(25)));r.addView(col,lp);}}return sc;
 }
 void categoryPanel(String cat,List<String> ids){closeOverlay();LinearLayout l=panel(cat,27);ScrollView sc=new ScrollView(this);LinearLayout list=vert();sc.addView(list);l.addView(sc,new LinearLayout.LayoutParams(-1,dp(Math.min(420,Math.max(85,((ids.size()+2)/3)*84)))));grid(list,ids,3);l.addView(pill("Close",()->closeOverlay()));}
 void openSearch(boolean alphabetical){closeOverlay();search=true;filter="All";overlay=new FrameLayout(this);root.addView(overlay,new FrameLayout.LayoutParams(-1,-1));overlay.setBackgroundColor(0xb2111a2c);LinearLayout l=vert();overlay.addView(l,new FrameLayout.LayoutParams(-1,-1));overlay.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime()|WindowInsets.Type.displayCutout());l.setPadding(dp(14)+a.left,dp(12)+a.top,dp(14)+a.right,dp(9)+a.bottom);return i;});overlay.requestApplyInsets();
  TextView title=text(alphabetical?"All apps":"Search",23,true);title.setGravity(Gravity.START);l.addView(title);
  HorizontalScrollView hs=new HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);LinearLayout chips=row();hs.addView(chips);l.addView(hs);Set<String> cats=catalog.categories.keySet();ArrayList<String> labels=new ArrayList<>();labels.add("All");labels.addAll(cats);for(String cat:labels)chips.addView(pill(cat,()->{filter=cat;showResults(alphabetical);}));
  ScrollView sc=new ScrollView(this);results=vert();sc.addView(results);l.addView(sc,new LinearLayout.LayoutParams(-1,0,1));LinearLayout r=row();Optics.Lens bar=lens(25);bar.shadeOverride=.25f;field=new EditText(this);field.setSingleLine(true);field.setTextSize(17);field.setHint("Search apps or categories");field.setHintTextColor(0xffc1c8d9);field.setTextColor(Color.WHITE);field.setPadding(dp(16),dp(4),dp(12),dp(4));field.setBackgroundColor(Color.TRANSPARENT);field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);bar.addView(field,new FrameLayout.LayoutParams(-1,-1));r.addView(bar,new LinearLayout.LayoutParams(0,dp(48),1));r.addView(pill("×",()->closeOverlay()));l.addView(r);
  field.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){showResults(alphabetical);}public void afterTextChanged(Editable e){}});field.setOnEditorActionListener((v,id,e)->{List<App> list=matches();if(!list.isEmpty()){launch(list.get(0).id,null);return true;}return false;});showResults(alphabetical);if(!alphabetical){field.requestFocus();field.postDelayed(()->{if(search&&field!=null)getSystemService(InputMethodManager.class).showSoftInput(field,InputMethodManager.SHOW_IMPLICIT);},170);}l.setAlpha(.1f);l.setTranslationY(dp(18));l.animate().alpha(1).translationY(0).setDuration(180).start();
 }
 List<App> matches(){String q=field==null?"":field.getText().toString().trim().toLowerCase(Locale.ROOT);String[] tokens=q.split(" ");ArrayList<App> out=new ArrayList<>();for(App a:apps.values()){if(!filter.equals("All")&&!category(a).equals(filter))continue;String hay=a.searchText;boolean good=true;for(String token:tokens)if(!hay.contains(token))good=false;if(good)out.add(a);}out.sort(Comparator.comparingInt(a->a.sortKey.startsWith(q)?0:1));return out;}
 void showResults(boolean alphabet){if(results==null)return;results.removeAllViews();List<App> found=matches();if(found.isEmpty()){results.addView(text("No apps found",16,false));return;}String prev="";if(!alphabet&&field!=null&&field.getText().length()==0){section(results,"Apps");ArrayList<String> ids=new ArrayList<>();for(App a:found.subList(0,Math.min(8,found.size())))ids.add(a.id);grid(results,ids,4);section(results,"All apps");}
  for(App a:found){String letter=a.label.isEmpty()?"#":a.label.substring(0,1).toUpperCase(Locale.ROOT);if(alphabet&&!letter.equals(prev)){section(results,letter);prev=letter;}LinearLayout r=row();r.setPadding(dp(8),dp(6),dp(8),dp(6));Optics.Lens icon=new Optics.Lens(this,11,true);icon.addView(glyph(a,!mode().equals("Color")),new FrameLayout.LayoutParams(dp(29),dp(29),Gravity.CENTER));r.addView(icon,new LinearLayout.LayoutParams(dp(40),dp(40)));LinearLayout labels=vert();TextView t=text(a.label,16,true);t.setGravity(Gravity.START);labels.addView(t);TextView cat=text(category(a),12,false);cat.setGravity(Gravity.START);cat.setTextColor(0xffbcc7db);labels.addView(cat);labels.setPadding(dp(10),0,0,0);r.addView(labels,new LinearLayout.LayoutParams(0,-2,1));r.addView(text("›",22,false));r.setOnClickListener(v->launch(a.id,icon));r.setOnLongClickListener(v->{contextMenu(a.id);return true;});motion.source(r,a.id);results.addView(r,new LinearLayout.LayoutParams(-1,dp(58)));View line=new View(this);line.setBackgroundColor(0x25ffffff);results.addView(line,new LinearLayout.LayoutParams(-1,1));}
 }
 @Override public boolean dispatchTouchEvent(MotionEvent e){if(restoring)return true;if(!ready)return super.dispatchTouchEvent(e);if(motion.touch(e))return true;int a=e.getActionMasked();if(a==MotionEvent.ACTION_DOWN){sx=e.getX();sy=e.getY();delta=0;direction=0;}else if(a==MotionEvent.ACTION_MOVE&&!drag&&!settling&&overlay==null&&!edit){float dx=e.getX()-sx,dy=e.getY()-sy;if(!sliding&&Math.abs(dy)>dp(68)&&dy>0&&Math.abs(dy)>Math.abs(dx)*1.5f&&page>=0&&page<pages.size()){cancelTouch(e);openSearch(false);return true;}if(!sliding&&Math.abs(dx)>dp(25)&&Math.abs(dx)>Math.abs(dy)*1.4f){int dir=dx<0?1:-1;int dest=page+dir;if(dest>=-1&&dest<=pages.size()){cancelTouch(e);sliding=true;direction=dir;neighborPage=dest;neighbor=makePage(dest);viewport.addView(neighbor,new FrameLayout.LayoutParams(-1,-1));neighbor.setTranslationX(dir*viewport.getWidth());}}
   if(sliding){delta=Math.max(-viewport.getWidth(),Math.min(viewport.getWidth(),dx));if(direction*delta>0)delta=0;current.setTranslationX(delta);neighbor.setTranslationX(direction*viewport.getWidth()+delta);Optics.invalidateLenses(current);Optics.invalidateLenses(neighbor);return true;}}
  if(sliding&&(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)){boolean advance=a==MotionEvent.ACTION_UP&&Math.abs(delta)>Math.min(dp(75),viewport.getWidth()*.20f);settling=true;sliding=false;float end=advance?-direction*viewport.getWidth():0;ValueAnimator va=ValueAnimator.ofFloat(delta,end);pageMotion=va;va.setDuration(p.getBoolean("reduce_motion",false)?0:Math.max(110,Math.min(250,(int)(Math.abs(end-delta)/Math.max(1,viewport.getWidth())*220))));va.setInterpolator(new PathInterpolator(.18f,.85f,.27f,1f));va.addUpdateListener(x->{float d=(float)x.getAnimatedValue();if(current!=null)current.setTranslationX(d);if(neighbor!=null)neighbor.setTranslationX(direction*viewport.getWidth()+d);Optics.invalidateLenses(viewport);});va.addListener(new AnimatorListenerAdapter(){public void onAnimationEnd(Animator a){if(advance){boolean same=page>=0&&page<pages.size()&&neighborPage>=0&&neighborPage<pages.size();if(same&&neighbor!=null){viewport.removeView(current);current=neighbor;current.setTranslationX(0);page=neighborPage;neighbor=null;settling=false;if(pageDots!=null){pageDots.setText(dots());pageDots.setContentDescription("Page "+(page+1)+" of "+pages.size());}pruneDetached();Optics.invalidateLenses(current);refreshBadges();}else{page=neighborPage;render();}}else{if(neighbor!=null)viewport.removeView(neighbor);neighbor=null;if(current!=null){current.setTranslationX(0);Optics.invalidateLenses(current);}settling=false;pruneDetached();}}});va.start();return true;}if(settling)return true;return super.dispatchTouchEvent(e);}
 void cancelTouch(MotionEvent e){MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();}
 View clock(){LinearLayout l=vert();l.setGravity(Gravity.CENTER);TextView date=text(new SimpleDateFormat("EEEE, MMMM d",Locale.getDefault()).format(new Date()),14,true);date.setGravity(Gravity.CENTER);l.addView(date);dates.add(date);GlassClock clock=new GlassClock(this);clock.setText(new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date()));clock.setTextSize(65);clock.setGravity(Gravity.CENTER);clock.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));l.addView(clock,new LinearLayout.LayoutParams(-1,0,1));clocks.add(clock);l.setOnLongClickListener(v->{widgetOptions(null);return true;});clock.setOnLongClickListener(v->{widgetOptions(null);return true;});return l;}
 ArrayList<Widget> widgetsFor(int pg){ArrayList<Widget> out=new ArrayList<>();for(Widget w:widgets)if(w.page==pg)out.add(w);return out;}
 View today(){ScrollView sc=new ScrollView(this);LinearLayout l=vert();sc.addView(l);section(l,"Today");l.addView(clock(),new LinearLayout.LayoutParams(-1,dp(114)));ArrayList<Widget> ww=widgetsFor(-1);if(!ww.isEmpty()){section(l,"Widgets");for(Widget w:ww){View card=hosted(w);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(w.height+32));lp.topMargin=dp(9);l.addView(card,lp);}}l.addView(pill("+ Add widget",()->widgetPicker(-1)));return sc;}
 View stack(int pg,ArrayList<Widget> ww){int index=Math.floorMod(stacks.getOrDefault(pg,0),ww.size());Widget w=ww.get(index);Optics.Lens card=lens(27);LinearLayout l=vert();card.addView(l,new FrameLayout.LayoutParams(-1,-1));LinearLayout top=row();TextView title=text("Widgets  "+(index+1)+"/"+ww.size(),12,true);top.addView(title,new LinearLayout.LayoutParams(0,dp(28),1));top.addView(pill("‹",()->{stacks.put(pg,index-1);render();}));top.addView(pill("›",()->{stacks.put(pg,index+1);render();}));top.addView(pill("•••",()->widgetOptions(w)));l.addView(top);View v=widgetContent(w);l.addView(v,new LinearLayout.LayoutParams(-1,0,1));card.setOnTouchListener(new View.OnTouchListener(){float y;public boolean onTouch(View view,MotionEvent e){if(e.getActionMasked()==0)y=e.getY();if(e.getActionMasked()==1&&Math.abs(e.getY()-y)>dp(38)){stacks.put(pg,index+(e.getY()<y?1:-1));render();return true;}return true;}});return card;}
 View hosted(Widget w){Optics.Lens card=lens(27);LinearLayout l=vert();card.addView(l,new FrameLayout.LayoutParams(-1,-1));LinearLayout top=row();TextView name=text(widgetName(w),13,true);w.title=new java.lang.ref.WeakReference<>(name);top.addView(name,new LinearLayout.LayoutParams(0,dp(32),1));top.addView(pill("•••",()->widgetOptions(w)));l.addView(top);l.addView(widgetContent(w),new LinearLayout.LayoutParams(-1,0,1));return card;}
 void initWidgets(){
  if(host==null){
   wm=AppWidgetManager.getInstance(this);
   host=new AppWidgetHost(this,HOST);
  }
 }
 void startWidgets(){
  initWidgets();
  if(!hostStarted)try{host.startListening();hostStarted=true;}catch(RuntimeException ignored){}
 }
 String widgetName(Widget w){return w.label;}
 View widgetContent(Widget w){
  FrameLayout slot=new FrameLayout(this);
  slot.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
   @Override public void onViewAttachedToWindow(View v){
    slot.removeOnAttachStateChangeListener(this);
    afterReady(()->{
     if(!slot.isAttachedToWindow())return;
     startWidgets();
     HomeStore.WIDGETS.execute(()->{
      try{
       AppWidgetProviderInfo info=wm.getAppWidgetInfo(w.id);
       String label=info==null?"Widget unavailable":info.loadLabel(getPackageManager());
       handler.post(()->{
        if(!slot.isAttachedToWindow()||isDestroyed())return;
        w.label=label;
        TextView title=w.title==null?null:w.title.get();if(title!=null)title.setText(label);
        try{
         if(info==null)throw new IllegalStateException();
         AppWidgetHostView view=host.createView(Home.this,w.id,info);
         int width=Math.max(100,(int)(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density)-40);
         view.updateAppWidgetSize(null,width,w.height,width,w.height);
         slot.addView(view,new FrameLayout.LayoutParams(-1,-1));
        }catch(RuntimeException ex){unavailable(slot,w);}
       });
      }catch(RuntimeException ex){handler.post(()->unavailable(slot,w));}
     });
    });
   }
   @Override public void onViewDetachedFromWindow(View v){}
  });
  return slot;
 }
 void unavailable(FrameLayout slot,Widget w){
  if(slot.isAttachedToWindow())slot.addView(pill("Unavailable · options",()->widgetOptions(w)));
 }
 void widgetPicker(int pg){
  initWidgets();
  HomeStore.WIDGETS.execute(()->{
   try {
    ArrayList<AppWidgetProviderInfo> list=new ArrayList<>(wm.getInstalledProviders());
    Map<AppWidgetProviderInfo,String> names=new HashMap<>();
    for(AppWidgetProviderInfo info:list)names.put(info,info.loadLabel(getPackageManager()));
    list.sort(Comparator.comparing(names::get,String.CASE_INSENSITIVE_ORDER));
    String[] labels=list.stream().map(names::get).toArray(String[]::new);
    handler.post(()->{
     if(isDestroyed() || !active)return;
     if(list.isEmpty()){toast("No Android widgets available");return;}
     glassChoices("Widget gallery",labels,i->bindWidget(list.get(i),pg));
    });
   }catch(RuntimeException ex){toast("Widget gallery unavailable");}
  });
 }
 void bindWidget(AppWidgetProviderInfo info,int pg){initWidgets();if(p.getBoolean("layout_lock",false)){pendingRestore="";pendingHeight=170;toast("Unlock layout first");return;}try{pending=host.allocateAppWidgetId();pendingPage=pg;if(wm.bindAppWidgetIdIfAllowed(pending,info.provider)){configureWidget();return;}startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,pending).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,info.provider),BIND);}catch(Exception e){discard();toast("Android widget binding unavailable");}}
 void configureWidget(){initWidgets();AppWidgetProviderInfo info=wm.getAppWidgetInfo(pending);if(info==null){discard();return;}if(info.configure!=null)try{host.startAppWidgetConfigureActivityForResult(this,pending,0,CONFIG,null);return;}catch(Exception e){discard();toast("Widget configuration unavailable");return;}finishWidget();}
 void finishWidget(){initWidgets();if(pending<0)return;widgets.add(new Widget(pending,pendingPage,pendingHeight));pendingHeight=170;if(!pendingRestore.isEmpty()){Backup.removeWidget(this,pendingRestore);pendingRestore="";}page=pendingPage;pending=-1;edit=false;save();render();}
 void discard(){initWidgets();if(pending>=0)try{host.deleteAppWidgetId(pending);}catch(Exception ignored){}pending=-1;pendingHeight=170;pendingRestore="";}
 void widgetOptions(Widget w){if(w==null){glassChoices("Clock widget",new String[]{"Toggle Home clock","Add Android widget"},i->{if(i==0)toggle("clock",false);else widgetPicker(page);});return;}glassChoices(widgetName(w),new String[]{"Small","Medium","Large","Move to page / Today","Remove"},i->{if(i<3){w.height=new int[]{112,170,240}[i];save();render();}else if(i==3){ArrayList<String> choices=new ArrayList<>();choices.add("Today View");for(int j=0;j<pages.size();j++)choices.add("Page "+(j+1));glassChoices("Move widget",choices.toArray(new String[0]),j->{w.page=j-1;page=w.page;save();render();});}else{try{host.deleteAppWidgetId(w.id);}catch(Exception ignored){}widgets.remove(w);save();render();}});}
 interface Pick{void selected(App a);}
 void chooseApp(String title,Pick pick){ArrayList<App> a=new ArrayList<>(apps.values());String[] names=a.stream().map(x->x.label).toArray(String[]::new);glassChoices(title,names,i->pick.selected(a.get(i)));}
 void pageChooser(){String[] a=new String[pages.size()+2];a[0]="Today View";for(int i=0;i<pages.size();i++)a[i+1]="Page "+(i+1);a[a.length-1]="App Library";glassChoices("Pages",a,i->{page=i-1;render();});}
 void toggle(String key,boolean def){if(key.equals("layout_lock")){edit=false;selectedMove=null;}p.edit().putBoolean(key,!p.getBoolean(key,def)).apply();render();}
 void settings(){closeOverlay();String[] labels={pro()?"Caustic Pro · Unlocked":"Unlock Pro · $4.99 once","Set default launcher",paid("Backup / restore"),"Manage pages","Appearance · "+mode(),paid("Graphics quality · "+(highQuality()?"High":"Balanced")),paid("Glass optics"),paid("Dynamic Island"+(pro()?" · "+on("island",false):"")),paid("Notification Center"),"Wallpaper","Edit Home Screen","Widgets / Today View","Home clock · "+on("clock",false),"New apps on Home · "+on("auto_add",false),"Dock · "+on("show_dock",true),"Notification badges · "+on("badges",false),"Keep only selected apps on Home","Clear Home layout","Restore all apps to Home","Reduce motion · "+on("reduce_motion",false),"Lock layout · "+on("layout_lock",false),"Android settings","Share glass appearance","Renderer · "+(Optics.shaderFailed?"Fallback / shader unavailable":"AGSL refraction")};
 glassChoices("Caustic · Customize",labels,index->{
  if(index==0){unlock();return;}
  if(index==7){paidAction(()->toggle("island",false));return;}
  if(index==8){notificationCenter();return;}
  int i=index>8?index-3:index-1;
  switch(i){case 0:defaultHome();break;case 1:paidAction(this::backupMenu);break;case 2:managePages();break;case 3:appearance();break;case 4:paidAction(()->toggle("hq",false));break;case 5:paidAction(this::optics);break;case 6:wallpaper();break;case 7:if(p.getBoolean("layout_lock",false)){toast("Unlock layout first");break;}page=Math.max(0,Math.min(page,pages.size()-1));edit=true;render();break;case 8:widgetPicker(page>=0&&page<pages.size()?page:-1);break;case 9:toggle("clock",false);break;case 10:toggle("auto_add",false);break;case 11:toggle("show_dock",true);break;case 12:toggle("badges",false);if(p.getBoolean("badges",false)&&!Badges.connected)notificationAccess();break;case 13:selectKeep();break;case 14:clearHome();break;case 15:restore();break;case 16:toggle("reduce_motion",false);break;case 17:toggle("layout_lock",false);break;case 18:startActivity(new Intent(Settings.ACTION_SETTINGS));break;case 19:shareTheme();break;case 20:toast(Optics.shaderFailed?"GPU shader fallback active":"Live wallpaper refraction enabled");break;}});}
 interface Choice{void choose(int i);}
 void glassChoices(String title,String[] labels,Choice callback){closeOverlay();LinearLayout l=panel(title,30);ScrollView sc=new ScrollView(this);sc.setFillViewport(false);LinearLayout list=vert();sc.addView(list);int height=Math.min(dp(440),Math.max(dp(120),root.getHeight()/2));l.addView(sc,new LinearLayout.LayoutParams(-1,Math.min(height,dp(49*labels.length))));for(int i=0;i<labels.length;i++){final int k=i;action(list,labels[i],()->{closeOverlay();callback.choose(k);});}action(l,"Done",()->closeOverlay());}

 String on(String k,boolean def){return p.getBoolean(k,def)?"On":"Off";}
 void appearance(){glassChoices("Icon appearance",new String[]{"Clear glass",paid("Dark glass"),paid("Tinted glass"),"Original color + glass shell","Small / large icons",paid("Tint color")},i->{if((i==1||i==2||i==5)&&!pro()){unlock();return;}if(i<4){p.edit().putString("mode",MODES[i]).apply();render();}else if(i==4)toggle("large",false);else tint();});}
 void tint(){String[] a={"Ice","Lavender","Mint","Rose","White","Gold"};int[] colors={0xffb5d9ff,0xffd9c3ff,0xffb6f2e0,0xffffc9df,0xffeeeeff,0xffffdfaf};glassChoices("Tint color",a,i->{p.edit().putInt("tint",colors[i]).putString("mode","Tinted").apply();render();});}
 void optics(){closeOverlay();LinearLayout l=panel("Clear glass · no frosting",28);TextView a=text("Refraction strength",15,true),b=text("Reflection strength",15,true);SeekBar x=new SeekBar(this),y=new SeekBar(this);x.setMax(150);y.setMax(150);x.setProgress(p.getInt("refraction",85));y.setProgress(p.getInt("shine",85));l.addView(a);l.addView(x);l.addView(b);l.addView(y);action(l,"Apply",()->{p.edit().putInt("refraction",x.getProgress()).putInt("shine",y.getProgress()).apply();closeOverlay();render();});action(l,"Cancel",()->closeOverlay());}
 void wallpaper(){glassChoices("Wallpaper",new String[]{"Prism","Sunset","Lagoon","Graphite","Choose local photo"},i->{if(i==4){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),PHOTO);}else{p.edit().putInt("wall",i).putBoolean("photo",false).apply();photoRequest++;scene.configure(p,false);}});}
 void importPhoto(android.net.Uri uri){
  int token=++photoRequest;
  HomeStore.IO.execute(()->{
   try {
    BitmapFactory.Options o=new BitmapFactory.Options();
    o.inJustDecodeBounds=true;
    try(java.io.InputStream in=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,o);}
    int sample=1;
    while(Math.max(o.outWidth,o.outHeight)/sample>2300)sample*=2;
    o.inJustDecodeBounds=false;
    o.inSampleSize=sample;
    Bitmap b;
    try(java.io.InputStream in=getContentResolver().openInputStream(uri)){b=BitmapFactory.decodeStream(in,null,o);}
    if(b==null)throw new java.io.IOException();
    try{
     if(token!=photoRequest)return;
     android.util.AtomicFile file=new android.util.AtomicFile(new java.io.File(getFilesDir(),"wall.jpg"));
     java.io.FileOutputStream out=file.startWrite();
     try{
      if(!b.compress(Bitmap.CompressFormat.JPEG,93,out))throw new java.io.IOException();
      file.finishWrite(out);
     }catch(Exception e){file.failWrite(out);throw e;}
    }finally{b.recycle();}
    HomeStore.MAIN.post(()->{
     if(token!=photoRequest)return;
     p.edit().putBoolean("photo",true).apply();
     scene.configure(p,true);
    });
   }catch(Exception e){toast("Could not import photo");}
  });
 }
 volatile int photoRequest;
 void selectKeep(){if(p.getBoolean("layout_lock",false)){toast("Unlock layout first");return;}ArrayList<App> list=new ArrayList<>(apps.values());String[] names=list.stream().map(a->a.label).toArray(String[]::new);boolean[] checked=new boolean[list.size()];new AlertDialog.Builder(this).setTitle("Keep only these apps on Home").setMultiChoiceItems(names,checked,(d,i,on)->checked[i]=on).setPositiveButton("Apply",(d,i)->{HashSet<String> keep=new HashSet<>();for(int j=0;j<list.size();j++)if(checked[j])keep.add(list.get(j).id);new AlertDialog.Builder(this).setTitle("Apply Home selection?").setMessage("Only the chosen apps will stay on Home and in the dock. All installed apps, including system apps, remain available in the full App Library and search. Newly installed apps will go to the library only.").setPositiveButton("Apply",(dd,j)->keepOnly(keep)).setNegativeButton("Cancel",null).show();}).setNegativeButton("Cancel",null).show();}
 void keepOnly(Set<String> keep){for(Folder f:folders.values())f.items.removeIf(k->!keep.contains(k));for(ArrayList<String> pg:pages)for(int i=0;i<pg.size();i++){String k=pg.get(i);if(apps.containsKey(k)&&!keep.contains(k)||folders.containsKey(k)&&folders.get(k).items.isEmpty())pg.set(i,"");}dock.removeIf(k->!keep.contains(k));for(String k:keep){boolean found=dock.contains(k);for(ArrayList<String> pg:pages)found|=pg.contains(k);for(Folder f:folders.values())found|=f.items.contains(k);if(!found)append(k);}p.edit().putBoolean("auto_add",false).apply();page=0;selectedMove=null;pruneEmpty();save();render();}
 void clearHome(){if(p.getBoolean("layout_lock",false)){toast("Unlock layout first");return;}closeOverlay();LinearLayout l=panel("Clear Home?",28);TextView note=text("All apps remain installed and accessible in App Library and search.",14,false);l.addView(note);action(l,"Keep dock",()->{closeOverlay();clear(false);});action(l,"Clear dock too",()->{closeOverlay();clear(true);});action(l,"Cancel",()->closeOverlay());}
 void clear(boolean all){pages.clear();pages.add(new ArrayList<>());folders.clear();for(Widget w:widgets)if(w.page>=0)w.page=-1;if(all)dock.clear();p.edit().putBoolean("auto_add",false).apply();page=0;p.edit().putInt("default_page",0).apply();save();render();}
 void restore(){if(p.getBoolean("layout_lock",false)){toast("Unlock layout first");return;}pages.clear();pages.add(new ArrayList<>());folders.clear();for(Widget w:widgets)if(w.page>=0)w.page=-1;for(App a:apps.values())if(!dock.contains(a.id))append(a.id);page=0;save();render();}
 void defaultHome(){try{RoleManager r=getSystemService(RoleManager.class);if(r.isRoleAvailable(RoleManager.ROLE_HOME)&&!r.isRoleHeld(RoleManager.ROLE_HOME)){startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_HOME),ROLE);return;}}catch(Exception ignored){}try{startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));}catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}}
 @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);afterReady(()->receiveResult(req,result,data));}
 void receiveResult(int req,int result,Intent data){
  if((req==EXPORT||req==IMPORT)&&!pro())return;
  if(req==THEME_EXPORT&&result==RESULT_OK&&data!=null&&data.getData()!=null){HomeStore.IO.execute(()->ThemeFile.write(this,data.getData()));return;}if((req==EXPORT||req==IMPORT)&&result==RESULT_OK&&data!=null&&data.getData()!=null){initWidgets();if(req==EXPORT)Backup.exportFile(this,data.getData());else HomeStore.IO.execute(()->Backup.importFile(this,data.getData()));return;}if(req==PHOTO&&result==RESULT_OK&&data!=null&&data.getData()!=null)importPhoto(data.getData());if(req==BIND){if(result==RESULT_OK)configureWidget();else discard();}if(req==CONFIG){if(result==RESULT_OK)finishWidget();else discard();}}

 int homePage(){return Math.max(0,Math.min(pages.size()-1,p.getInt("default_page",0)));}
 String dots(){StringBuilder b=new StringBuilder();for(int i=0;i<Math.min(19,pages.size());i++)b.append(i==page?"● ":"· ");if(pages.size()>19)b.append("…");return b.toString();}
 boolean emptyPage(int i){return pages.get(i).stream().allMatch(String::isEmpty)&&widgetsFor(i).isEmpty()&&!(i==0&&p.getBoolean("clock",false));}
 void deletePage(int i){if(i<0||i>=pages.size())return;for(Widget w:widgets){if(w.page==i)w.page=-1;else if(w.page>i)w.page--;}pages.remove(i);if(pages.isEmpty())pages.add(new ArrayList<>());int def=p.getInt("default_page",0);if(def>i)def--;else if(def==i)def=Math.min(i,pages.size()-1);p.edit().putInt("default_page",Math.max(0,def)).apply();page=Math.max(0,Math.min(page,pages.size()-1));stacks.clear();}
 void pruneEmpty(){for(int i=pages.size()-1;i>=0&&pages.size()>1;i--)if(emptyPage(i))deletePage(i);}
 void managePages(){if(p.getBoolean("layout_lock",false)){pageChooser();return;}String[] items={"Remove empty pages","Consolidate apps","Select default Home page","Delete a page","Reorder pages","Jump to page","Add empty page"};new AlertDialog.Builder(this).setTitle("Home pages · "+pages.size()).setItems(items,(d,i)->{switch(i){case 0:pruneEmpty();save();render();break;case 1:new AlertDialog.Builder(this).setTitle("Consolidate apps?").setMessage("Pack icons into the fewest pages. Widgets will move to Today View.").setPositiveButton("Consolidate",(a,b)->{ArrayList<String> all=new ArrayList<>();for(ArrayList<String> pg:pages)for(String k:pg)if(!k.isEmpty())all.add(k);pages.clear();pages.add(new ArrayList<>());for(Widget w:widgets)if(w.page>=0)w.page=-1;for(String k:all)append(k);page=0;p.edit().putInt("default_page",0).apply();save();render();}).setNegativeButton("Cancel",null).show();break;case 2:pickPage("Default Home",j->{p.edit().putInt("default_page",j).apply();page=j;render();});break;case 3:pickPage("Delete page",j->new AlertDialog.Builder(this).setTitle("Remove page "+(j+1)+"?").setMessage("Apps stay installed in App Library. Widgets move to Today View.").setPositiveButton("Remove",(a,b)->{deletePage(j);save();render();}).setNegativeButton("Cancel",null).show());break;case 4:pickPage("Move which page?",from->pickPage("Move to position",to->{if(from==to)return;int def=homePage();ArrayList<String> old=pages.remove(from);pages.add(to,old);for(Widget w:widgets)w.page=remap(w.page,from,to);p.edit().putInt("default_page",remap(def,from,to)).apply();page=to;stacks.clear();save();render();}));break;case 5:pageChooser();break;case 6:pages.add(new ArrayList<>());page=pages.size()-1;save();render();break;} }).setNegativeButton("Close",null).show();}
 static int remap(int v,int from,int to){if(v==from)return to;if(from<to&&v>from&&v<=to)return v-1;if(to<from&&v>=to&&v<from)return v+1;return v;}
 interface PagePick{void pick(int pg);}
 void pickPage(String title,PagePick cb){String[] a=new String[pages.size()];for(int i=0;i<a.length;i++)a[i]="Page "+(i+1)+(i==homePage()?" · Default":"");glassChoices(title,a,i->cb.pick(i));}
 void backupMenu(){if(!pro()){unlock();return;}initWidgets();glassChoices("Caustic backup",new String[]{"Export .caustic file","Import .caustic file","Restore widget providers"},i->{if(i==2){Backup.restoreWidgets(this);return;}Intent intent=new Intent(i==0?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(i==0?"application/octet-stream":"*/*");if(i==0)intent.putExtra(Intent.EXTRA_TITLE,"Caustic-layout.caustic");try{startActivityForResult(intent,i==0?EXPORT:IMPORT);}catch(Exception e){toast("File picker unavailable");}});}
 String paid(String label){return pro()?label:label+"  ·  Pro";}
 void paidAction(Runnable run){if(pro())run.run();else unlock();}
 void unlock(){
  closeOverlay();
  LinearLayout panel=panel(pro()?"Caustic Pro":"Unlock Caustic Pro",28);
  TextView price=text(pro()?"Lifetime license active":"$4.99 USD  ·  One-time unlock",16,true);
  price.setTextColor(0xffcaddff);
  price.setPadding(0,dp(6),0,dp(12));
  panel.addView(price);
  TextView note=text("Advanced glass optics, extra icon styles, Dynamic Island, Notification Center and layout backup / restore.",14,false);
  note.setPadding(dp(5),0,dp(5),dp(12));
  panel.addView(note);
  if(!pro()){
   panel.addView(text("Enter the key supplied by the seller after purchase. Keep a copy for reinstalls. Activation works offline.",13,false));
   EditText input=new EditText(this);
   input.setSingleLine(true);
   input.setHint("Paste license key");
   input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
   input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
   input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(250)});
   panel.addView(input,new LinearLayout.LayoutParams(-1,dp(50)));
   action(panel,"Activate Pro",()->{
    if(!input.isEnabled())return;
    String token=input.getText().toString().trim();
    input.setEnabled(false);
    HomeStore.IO.execute(()->{
     boolean valid=License.valid(BuildConfig.PRO_PUBLIC_KEY,token);
     boolean saved=valid && p.edit().putString("pro_license",token).commit();
     HomeStore.MAIN.post(()->{
      if(saved)store.pro=true;
      if(isDestroyed())return;
      if(!saved){
       input.setEnabled(true);
       input.setError(valid?"Unable to save key":"This key is invalid for this build");
       input.requestFocus();
       return;
      }
      closeOverlay();
      render();
      toast("Caustic Pro unlocked");
     });
    });
   });
  }
  action(panel,pro()?"Done":"Continue with Free",this::closeOverlay);
 }

 void addIsland(){
  island=null;
  if(!pro() || !p.getBoolean("island",false) || edit)return;
  Optics.Lens capsule=lens(24);
  capsule.shadeOverride=.46f;
  island=text("",13,true);
  island.setPadding(dp(18),dp(7),dp(18),dp(7));
  capsule.addView(island);
  capsule.setOnClickListener(v->notificationCenter());
  capsule.setContentDescription("Open Notification Center");
  LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,-2);
  params.gravity=Gravity.CENTER_HORIZONTAL;
  content.addView(capsule,params);
  updateNotifications();
 }

 void notificationCenter(){
  if(!pro()){unlock();return;}
  closeOverlay();
  LinearLayout panel=panel("Notification Center",28);
  centerOpen=true;
  ScrollView sc=new ScrollView(this);
  centerList=vert();
  sc.addView(centerList);
  panel.addView(sc,new LinearLayout.LayoutParams(-1,Math.min(dp(350),root.getHeight()/2)));
  action(panel,"Done",this::closeOverlay);
  updateNotifications();
 }
 void updateNotifications(){
  if(!pro())return;
  int total=0;
  HashMap<String,App> targets=new HashMap<>();
  if(centerOpen){
   centerList.removeAllViews();
   for(App app:apps.values())targets.putIfAbsent(app.pkg,app);
  }
  for(Map.Entry<String,Integer> entry:Badges.counts.entrySet()){
   total+=entry.getValue();
   if(centerOpen){
    App app=targets.get(entry.getKey());
    String name=app!=null?app.label:entry.getKey();
    action(centerList,name+"   ·   "+entry.getValue(),()->{
     if(app!=null){closeOverlay();launch(app.id,null);}
     else toast("This app has no launcher activity");
    });
   }
  }
  if(island!=null){
   String title=!Badges.connected?"Enable notifications":total==0?"No notifications":
      total==1?"1 notification":total+" notifications";
   if(!title.contentEquals(island.getText())){
    island.setText(title);
    if(island.isShown() && !p.getBoolean("reduce_motion",false)){
     island.setScaleX(.93f);
     island.animate().scaleX(1).setDuration(160).start();
    }
   }
  }
  if(centerOpen && !Badges.connected){
   centerList.addView(text("Allow notification access to show app counts. Caustic does not save messages.",14,false));
   action(centerList,"Notification access",this::notificationAccess);
  }else if(centerOpen && total==0)centerList.addView(text("No clearable notifications",15,false));
 }
 void notificationAccess(){
  try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
  catch(RuntimeException ex){toast("Notification settings unavailable");}
 }
 void onCountsChanged(){
  if(!ready || !active || !frameReady)return;
  if(lastBadgeCounts!=Badges.counts || lastBadgeEnabled!=Badges.connected){
   refreshBadges();
   updateNotifications();
   lastBadgeCounts=Badges.counts;
   lastBadgeEnabled=Badges.connected;
  }
 }
 void libraryOnly(){ArrayList<String> ids=new ArrayList<>();for(App a:apps.values()){boolean placed=dock.contains(a.id);for(ArrayList<String> pg:pages)placed|=pg.contains(a.id);for(Folder f:folders.values())placed|=f.items.contains(a.id);if(!placed)ids.add(a.id);}categoryPanel("Library-only apps",ids);}
 void dragPage(int dest){if(dest<0||dest>=pages.size())return;page=dest;render();}
 void commitDrag(String key,int pg,int index,String target,boolean folder){if(p.getBoolean("layout_lock",false))return;if(pg==-2){if(index<dock.size())dockAt(key,index);else putDock(key);return;}if(pg<0||pg>=pages.size()||index<0)return;
  if(folder&&apps.containsKey(key)&&!key.equals(target)){if(folders.containsKey(target)){clearPlacement(key);folders.get(target).items.add(key);save();render();return;}if(apps.containsKey(target)){clearPlacement(key);clearPlacement(target);Folder f=new Folder("folder:"+UUID.randomUUID(),"Folder");f.items.add(target);f.items.add(key);folders.put(f.id,f);ArrayList<String> list=pages.get(pg);while(list.size()<=index)list.add("");list.set(index,f.id);save();render();return;}}
  ArrayList<String> original=pages.get(pg);ArrayList<String> next=DragMotion.reorder(original,key,index,Math.max(slots(),original.size()));clearPlacement(key);original.clear();original.addAll(next);save();render();
 }
 void shareTheme(){new AlertDialog.Builder(this).setTitle("Share appearance file").setMessage("Export only the current glass settings and wallpaper. If you chose a personal photo, it will be included. No app list, messages or layout is included. Choose where to save the file, then import it from PulseStack.").setPositiveButton("Export",(d,i)->{try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"Caustic.glass"),THEME_EXPORT);}catch(Exception e){toast("File picker unavailable");}}).setNegativeButton("Cancel",null).show();}
 void experimentalIcon(App a){String key="experimental:"+a.id;if(p.getBoolean(key,false)){p.edit().remove(key).apply();render();return;}store.icons.preview(this,a,bitmap->{
  if(isDestroyed()||!active)return;
  if(bitmap==null){toast("No reliable foreground found. Original kept.");return;}
  closeOverlay();
  LinearLayout l=panel("Experimental icon extraction",28);ImageView preview=new ImageView(this);preview.setImageBitmap(bitmap);preview.setColorFilter(0xffeeeeee,PorterDuff.Mode.SRC_IN);l.addView(preview,new LinearLayout.LayoutParams(-1,dp(90)));l.addView(text("This may erase logo details or create an inaccurate symbol. It only changes the local launcher artwork and is reversible.",14,false));action(l,"Use this preview",()->{closeOverlay();p.edit().putBoolean(key,true).putBoolean("original:"+a.id,false).apply();render();});action(l,"Keep current icon",()->closeOverlay());});}
}
