package com.caustic.launcher;

import android.content.*;
import android.content.pm.*;
import android.os.Handler;
import android.os.Looper;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static com.caustic.launcher.Home.App;

/** One catalog, package receiver and layout per process, including while Home is stopped. */
final class HomeStore {
    static final Handler MAIN = new Handler(Looper.getMainLooper());
    static ExecutorService worker(String name) {
        return Executors.newSingleThreadExecutor(r -> new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        },name));
    }
    static final ExecutorService IO=worker("Caustic files"), GRAPHICS=worker("Caustic wallpaper"),
            PACKAGES=worker("Caustic packages"), WIDGETS=worker("Caustic widgets");
    static final HomeStore INSTANCE = new HomeStore();
    final Optics.Scene scene = new Optics.Scene();
    final Icons icons = new Icons();
    private android.app.Application context;
    private java.lang.ref.WeakReference<Home> owner=new java.lang.ref.WeakReference<>(null);
    private boolean started;
    private final Set<String> dirty = new HashSet<>();
    private boolean fullReady;
    private final Map<String,App> index = new HashMap<>(); // package thread only
    private final AtomicReference<Layout> nextSave=new AtomicReference<>();
    private final Runnable flush=()->{
        Layout snapshot=nextSave.getAndSet(null);
        if(snapshot!=null) try { snapshot.write(preferences()); }
        catch(Exception e) { android.util.Log.e("Caustic","Layout save failed",e); }
    };
    SharedPreferences prefs;
    Layout layout;
    Catalog catalog;
    boolean pro;

    static final class Catalog {
        final LinkedHashMap<String,App> apps=new LinkedHashMap<>();
        final TreeMap<String,ArrayList<String>> categories=new TreeMap<>();
        Catalog(Collection<App> source) {
            ArrayList<App> sorted=new ArrayList<>(source);
            sorted.sort(Comparator.comparing((App a)->a.sortKey).thenComparing(a->a.id));
            for(App a:sorted) {
                apps.put(a.id,a);
                categories.computeIfAbsent(a.group,k->new ArrayList<>()).add(a.id);
            }
        }
    }

    private SharedPreferences preferences() { return context.getSharedPreferences("caustic",0); }

    void attach(Home home) {
        owner=new java.lang.ref.WeakReference<>(home);
        if(!started) {
            started=true;
            context=home.getApplication();
            scene.start(context);
            IO.execute(this::load);
            PACKAGES.execute(()->{
                IntentFilter filter=new IntentFilter();
                filter.addAction(Intent.ACTION_PACKAGE_ADDED);
                filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
                filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
                filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
                filter.addDataScheme("package");
                context.registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);
                refresh(null);
            });
        }
        publish();
    }

    void detach(Home home) { if(owner.get()==home) owner.clear(); }

    void retryLayout(){ IO.execute(this::load); }
    private void load() {
        try {
            SharedPreferences preferences=preferences();
            Layout read=Layout.read(preferences);
            boolean valid=License.valid(BuildConfig.PRO_PUBLIC_KEY,preferences.getString("pro_license",""));
            MAIN.post(()->{
                layout=read;
                prefs=preferences;
                pro=valid;
                publish();
            });
        } catch(Exception e) {
            MAIN.post(()->{ Home current=owner.get(); if(current!=null) current.loadError(); });
        }
    }

    void save() {
        if(nextSave.getAndSet(layout.copy())==null) IO.execute(flush);
    }

    void publish() {
        Home current=owner.get();
        if(current!=null && layout!=null && catalog!=null) current.bindStore();
    }

    void notifyBadges() {
        Home current=owner.get();
        if(current!=null) current.onCountsChanged();
    }

    private final BroadcastReceiver receiver=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            if(i.getData()==null || (Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction())
                    && i.getBooleanExtra(Intent.EXTRA_REPLACING,false))) return;
            String pkg=i.getData().getSchemeSpecificPart();
            if(pkg==null || pkg.equals(c.getPackageName())) return;
            dirty.add(pkg);
            MAIN.removeCallbacks(drain);
            MAIN.postDelayed(drain,180);
        }
    };
    private final Runnable drain=()->{
        Set<String> batch=new HashSet<>(dirty);
        dirty.clear();
        PACKAGES.execute(()->refresh(batch));
    };

    private void refresh(Set<String> batch) {
        long t=Perf.start();
        try {
            PackageManager pm=context.getPackageManager();
            if(batch==null) {
                Map<String,App> initial=query(pm,null);
                // A locked user or transient PackageManager failure must never wipe a saved layout.
                if(initial.isEmpty() && !preferences().getStringSet("known",Collections.emptySet()).isEmpty())
                    throw new IllegalStateException("Empty catalog");
                index.clear();
                index.putAll(initial);
                fullReady=true;
            } else {
                if(!fullReady)return; // A failed initial query is already queued for retry.
                boolean changed=false;
                for(String pkg:batch) {
                    Map<String,App> updates=query(pm,pkg);
                    changed|=index.values().removeIf(a -> a.pkg.equals(pkg)) || !updates.isEmpty();
                    index.putAll(updates);
                }
                if(!changed)return;
            }
            Catalog result=new Catalog(index.values());
            MAIN.post(()->{ catalog=result; publish(); });
        } catch(RuntimeException e) {
            android.util.Log.w("Caustic","Retrying package refresh",e);
            MAIN.postDelayed(()->PACKAGES.execute(()->refresh(batch)),3000);
        } finally {
            Perf.end(batch==null?"app_list_full":"app_list_delta",t);
        }
    }

    private Map<String,App> query(PackageManager pm,String pkg) {
        Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg);
        Map<String,App> result=new HashMap<>();
        for(ResolveInfo r:pm.queryIntentActivities(launcher,0)) {
            if(r.activityInfo==null || context.getPackageName().equals(r.activityInfo.packageName)) continue;
            App a=new App(r,pm);
            result.put(a.id,a);
        }
        return result;
    }
}
