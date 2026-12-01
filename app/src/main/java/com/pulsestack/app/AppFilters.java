package com.pulsestack.app;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.Bundle;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.widget.*;
import java.util.*;

public class AppFilters extends Activity {
 LinearLayout list;
 ArrayList<String> packages=new ArrayList<>();
 final HashMap<String,String> names=new HashMap<>();
 int dp(int n){return Prefs.dp(this,n);}
 String label(String pkg){String found=names.get(pkg);if(found!=null)return found;String s=pkg;try{s=getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception ignored){}names.put(pkg,s);return s;}
 @Override public void onCreate(Bundle b){super.onCreate(b);
  LinearLayout root=Prefs.vertical(this);root.setPadding(dp(20),dp(22),dp(20),dp(24));root.setBackgroundColor(Prefs.backdrop(this));setContentView(root);
  root.addView(Prefs.text(this,"Per-app rules",29,Prefs.fg(this)));root.addView(Prefs.text(this,"Choose whether each app appears grouped, individually, or only in Android's original shade.",14,Prefs.secondary(this)));
  EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Search apps");root.addView(search);
  ScrollView sc=new ScrollView(this);list=Prefs.vertical(this);sc.addView(list);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
  Set<String> pkgs=new HashSet<>(Prefs.p(this).getStringSet("excluded",Collections.emptySet()));pkgs.addAll(Prefs.p(this).getStringSet("ungrouped",Collections.emptySet()));
  Intent q=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
  for(ResolveInfo r:getPackageManager().queryIntentActivities(q,0))pkgs.add(r.activityInfo.packageName);
  StackListener l=StackListener.live;if(l!=null)for(android.service.notification.StatusBarNotification n:l.snapshot())pkgs.add(n.getPackageName());
  pkgs.remove(getPackageName());packages.addAll(pkgs);packages.sort((a,c)->label(a).compareToIgnoreCase(label(c)));
  search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int z){}public void onTextChanged(CharSequence s,int a,int b,int c){render(s.toString());}public void afterTextChanged(Editable e){}});
  render("");
 }
 void render(String filter){list.removeAllViews();String term=filter.toLowerCase(Locale.ROOT);
  for(String pkg:packages){if(!label(pkg).toLowerCase(Locale.ROOT).contains(term)&&!pkg.toLowerCase(Locale.ROOT).contains(term))continue;
   LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);row.setPadding(0,dp(6),0,dp(6));
   ImageView im=new ImageView(this);try{im.setImageDrawable(getPackageManager().getApplicationIcon(pkg));}catch(Exception ignored){}row.addView(im,new LinearLayout.LayoutParams(dp(34),dp(34)));
   TextView t=Prefs.text(this,label(pkg),15,Prefs.fg(this));t.setPadding(dp(8),0,dp(8),0);row.addView(t,new LinearLayout.LayoutParams(0,-2,1));
   Spinner s=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Grouped","Individual","Excluded"});s.setAdapter(a);
   int initial=Prefs.excluded(this,pkg)?2:Prefs.ungrouped(this,pkg)?1:0;s.setSelection(initial);row.addView(s,new LinearLayout.LayoutParams(dp(125),dp(46)));
   s.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> v){}public void onItemSelected(AdapterView<?> v,android.view.View w,int n,long id){int old=Prefs.excluded(AppFilters.this,pkg)?2:Prefs.ungrouped(AppFilters.this,pkg)?1:0;if(n==old)return;
    Set<String> ex=new HashSet<>(Prefs.p(AppFilters.this).getStringSet("excluded",Collections.emptySet())),un=new HashSet<>(Prefs.p(AppFilters.this).getStringSet("ungrouped",Collections.emptySet()));ex.remove(pkg);un.remove(pkg);if(n==2)ex.add(pkg);if(n==1)un.add(pkg);Prefs.p(AppFilters.this).edit().putStringSet("excluded",ex).putStringSet("ungrouped",un).apply();ShadeService live=ShadeService.live;if(live!=null)live.scheduleRefresh();
   }});list.addView(row);
  }
 }
}
