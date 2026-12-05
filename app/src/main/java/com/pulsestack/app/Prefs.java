package com.pulsestack.app;
import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

final class Prefs {
 static android.content.SharedPreferences p(Context c){return c.getSharedPreferences("stack",0);}
 static int dp(Context c,float v){return Math.round(v*c.getResources().getDisplayMetrics().density);}
 static int fg(Context c){return p(c).getBoolean("light",false)?0xff152238:0xfff1f4fa;}
 static int secondary(Context c){return p(c).getBoolean("light",false)?0xff506078:0xffb2bfd3;}
 static int accent(Context c){return p(c).getInt("accent",0xff91b8ff);}
 static int card(Context c){return p(c).getBoolean("light",false)?0xffe1e7f1:0xff343e50;}
 static int backdrop(Context c){return p(c).getBoolean("light",false)?0xffeaf0f8:0xff151e2e;}
 static int radius(Context c){return dp(c,p(c).getInt("radius",22));}
 static int mix(int a,int b,float f){return Color.argb(Color.alpha(a),Math.round(Color.red(a)*(1-f)+Color.red(b)*f),Math.round(Color.green(a)*(1-f)+Color.green(b)*f),Math.round(Color.blue(a)*(1-f)+Color.blue(b)*f));}
 static GradientDrawable rounded(int color,int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{mix(color,0xffbddeff,.23f),color,mix(color,0xff17233d,.15f),mix(color,0xffacc9ff,.09f)});d.setCornerRadius(radius);d.setStroke(1,0x66b9d4ff);return d;}
 static TextView text(Context c,String s,int size,int color){TextView t=new TextView(c);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
 static int duration(Context c){return p(c).getInt("speed",300);}
 static LinearLayout vertical(Context c){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
 static void toast(Context c,String s){Toast.makeText(c,s,Toast.LENGTH_SHORT).show();}
 static boolean listener(Context c){return c.getSystemService(android.app.NotificationManager.class).isNotificationListenerAccessGranted(new ComponentName(c,StackListener.class));}
 static void open(Context c,Intent i){try{c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(Exception e){toast(c,"Action unavailable");}}
 static boolean ungrouped(Context c,String pkg){return p(c).getStringSet("ungrouped",java.util.Collections.emptySet()).contains(pkg);}
 static boolean excluded(Context c,String pkg){return p(c).getStringSet("excluded",java.util.Collections.emptySet()).contains(pkg);}
}
