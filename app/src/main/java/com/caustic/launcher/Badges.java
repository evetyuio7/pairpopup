package com.caustic.launcher;

import android.app.Notification;
import android.service.notification.*;
import java.util.*;
import java.util.concurrent.ExecutorService;

public class Badges extends NotificationListenerService {
    private static final ExecutorService READER=HomeStore.worker("Caustic badges");
    static Map<String,Integer> counts=Collections.emptyMap();
    static boolean connected;
    private int generation;
    private boolean reading,dirty,live;
    private final Runnable refresh=this::read;

    @Override public void onListenerConnected(){ connected=live=true; changed(); }
    @Override public void onListenerDisconnected(){ disconnect(); }
    @Override public void onDestroy(){ disconnect(); super.onDestroy(); }
    @Override public void onNotificationPosted(StatusBarNotification n){ changed(); }
    @Override public void onNotificationRemoved(StatusBarNotification n){ changed(); }

    private void disconnect(){
        if(!live) return;
        generation++;
        live=connected=dirty=false;
        HomeStore.MAIN.removeCallbacks(refresh);
        counts=Collections.emptyMap();
        HomeStore.INSTANCE.notifyBadges();
    }

    private void changed() {
        if(!live || dirty) return;
        dirty=true;
        if(!reading) HomeStore.MAIN.postDelayed(refresh,80);
    }

    private void read(){
        if(!live || reading) return;
        int token=generation;
        reading=true;
        dirty=false;
        READER.execute(()->{
            long t=Perf.start();
            Map<String,Integer> result=new HashMap<>();
            try {
                StatusBarNotification[] all=getActiveNotifications();
                if(all!=null) for(StatusBarNotification n:all){
                    Notification x=n.getNotification();
                    if(!n.isClearable() || n.isOngoing() || x==null ||
                        (x.flags&Notification.FLAG_GROUP_SUMMARY)!=0 || x.visibility==Notification.VISIBILITY_SECRET) continue;
                    result.merge(n.getPackageName(),1,Integer::sum);
                }
            } catch(RuntimeException ignored) { /* Access was revoked. */ }
            Perf.end("badge_refresh",t);
            HomeStore.MAIN.post(()->{
                reading=false;
                if(live && token==generation) {
                    counts=Collections.unmodifiableMap(result);
                    HomeStore.INSTANCE.notifyBadges();
                }
                if(live && dirty) HomeStore.MAIN.postDelayed(refresh,80);
            });
        });
    }
}
