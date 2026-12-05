package com.caustic.launcher;
import android.app.Notification;
import android.service.notification.*;
import java.util.*;
public class Badges extends NotificationListenerService {
 static volatile Map<String,Integer> counts=Collections.emptyMap();
 static volatile boolean connected;
 @Override public void onListenerConnected(){connected=true;update();}
 @Override public void onListenerDisconnected(){connected=false;counts=Collections.emptyMap();}
 @Override public void onDestroy(){connected=false;counts=Collections.emptyMap();super.onDestroy();}
 @Override public void onNotificationPosted(StatusBarNotification n){update();}
 @Override public void onNotificationRemoved(StatusBarNotification n){update();}
 void update(){HashMap<String,Integer> map=new HashMap<>();try{StatusBarNotification[] a=getActiveNotifications();if(a!=null)for(StatusBarNotification n:a){Notification x=n.getNotification();if(!n.isClearable()||n.isOngoing()||x==null||(x.flags&Notification.FLAG_GROUP_SUMMARY)!=0||x.visibility==Notification.VISIBILITY_SECRET)continue;String pkg=n.getPackageName();map.put(pkg,map.getOrDefault(pkg,0)+1);}}catch(Exception ignored){}counts=Collections.unmodifiableMap(map);}
}
