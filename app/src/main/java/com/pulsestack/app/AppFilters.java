package com.pulsestack.app;
import android.app.*;
import android.content.pm.*;
import android.os.Bundle;
import android.widget.*;
import java.util.*;

public class AppFilters extends Activity {
 @Override public void onCreate(Bundle b){super.onCreate(b);
  ScrollView sc=new ScrollView(this);LinearLayout root=Prefs.vertical(this);root.setPadding(Prefs.dp(this,20),Prefs.dp(this,22),Prefs.dp(this,20),Prefs.dp(this,28));root.setBackgroundColor(Prefs.backdrop(this));sc.addView(root);setContentView(sc);
  root.addView(Prefs.text(this,"App exclusions",29,Prefs.fg(this)));root.addView(Prefs.text(this,"Excluded apps stay in your normal Android shade. Only apps with current eligible notifications and previously excluded apps are listed.",14,Prefs.secondary(this)));
  Set<String> pkgs=new TreeSet<>(Prefs.p(this).getStringSet("excluded",Collections.emptySet()));
  StackListener l=StackListener.live;if(l!=null)for(android.service.notification.StatusBarNotification n:l.snapshot())pkgs.add(n.getPackageName());
  if(pkgs.isEmpty())root.addView(Prefs.text(this,"No eligible notifications yet. Return after receiving one.",15,Prefs.fg(this)));
  for(String pkg:pkgs){String label=pkg;try{label=getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception ignored){}
   Switch s=new Switch(this);s.setText(label);s.setTextColor(Prefs.fg(this));s.setChecked(Prefs.excluded(this,pkg));s.setOnCheckedChangeListener((v,on)->{Set<String> set=new HashSet<>(Prefs.p(this).getStringSet("excluded",Collections.emptySet()));if(on)set.add(pkg);else set.remove(pkg);Prefs.p(this).edit().putStringSet("excluded",set).apply();ShadeService service=ShadeService.live;if(service!=null)service.scheduleRefresh();});root.addView(s,new LinearLayout.LayoutParams(-1,Prefs.dp(this,52)));}
 }
}
