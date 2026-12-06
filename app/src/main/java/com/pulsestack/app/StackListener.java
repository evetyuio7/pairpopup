package com.pulsestack.app;
import android.app.Notification;
import android.content.pm.*;
import android.service.notification.*;
import java.util.*;

public class StackListener extends NotificationListenerService {
 static volatile StackListener live;
 @Override public void onListenerConnected(){super.onListenerConnected();live=this;changed();}
 @Override public void onListenerDisconnected(){if(live==this)live=null;changed();super.onListenerDisconnected();}
 @Override public void onDestroy(){if(live==this)live=null;changed();super.onDestroy();}
 @Override public void onNotificationPosted(StatusBarNotification n){changed();ShadeService service=ShadeService.live;if(service!=null)service.incoming(n);}
 @Override public void onNotificationRemoved(StatusBarNotification n){changed();}
 void changed(){OpenShade a=OpenShade.live;if(a!=null)a.scheduleRefresh();}
 static boolean eligible(StatusBarNotification n){
  if(n==null||!n.isClearable()||n.isOngoing())return false;
  String pkg=n.getPackageName().toLowerCase(Locale.ROOT);
  if(pkg.equals("android")||pkg.equals("com.pulsestack.app")||pkg.equals("com.android.systemui")||pkg.contains("familylink")||pkg.contains("parental")||pkg.contains("digitalwellbeing")||pkg.contains("devicepolicy"))return false;
  Notification x=n.getNotification();
  if(x==null||x.visibility==Notification.VISIBILITY_SECRET||(x.flags&Notification.FLAG_GROUP_SUMMARY)!=0||(x.flags&Notification.FLAG_FOREGROUND_SERVICE)!=0)return false;
  if(x.fullScreenIntent!=null)return false;
  String cat=x.category;
  if(cat!=null&&Arrays.asList("call","alarm","sys","service","transport","progress","navigation","err","emergency","security","health","location_sharing","stopwatch").contains(cat))return false;
  return true;
 }
 ArrayList<StatusBarNotification> snapshot(){
  ArrayList<StatusBarNotification> out=new ArrayList<>();
  try{StatusBarNotification[] ns=getActiveNotifications();if(ns!=null)for(StatusBarNotification n:ns)if(eligible(n)&&!Prefs.excluded(this,n.getPackageName()))out.add(n);}catch(Exception ignored){}
  out.sort((a,b)->Long.compare(b.getPostTime(),a.getPostTime()));return out;
 }
 void dismiss(String k){if(getSystemService(android.app.KeyguardManager.class).isKeyguardLocked())return;try{for(StatusBarNotification n:snapshot())if(n.getKey().equals(k)){cancelNotification(k);return;}}catch(Exception ignored){}}
}
