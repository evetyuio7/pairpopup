package com.thumbarc.app;
import android.content.*;
import android.content.pm.*;
import org.json.*;
import java.util.*;

final class Store {
 static final int MAX=6;
 static android.content.SharedPreferences p(Context c){return c.getSharedPreferences("arc",0);}
 static class Target {
  String id,name,screen;float x,y;int w,h,rotation;
  Target(String id,String name,String screen,float x,float y,int w,int h,int rotation){this.id=id;this.name=name;this.screen=screen;this.x=x;this.y=y;this.w=w;this.h=h;this.rotation=rotation;}
  JSONObject json()throws JSONException{return new JSONObject().put("id",id).put("name",name).put("screen",screen).put("x",x).put("y",y).put("w",w).put("h",h).put("rotation",rotation);}
  static Target read(JSONObject j)throws JSONException{return new Target(j.getString("id"),j.getString("name"),j.getString("screen"),(float)j.getDouble("x"),(float)j.getDouble("y"),j.getInt("w"),j.getInt("h"),j.getInt("rotation"));}
 }
 static List<Target> targets(Context c,String pkg){ArrayList<Target> a=new ArrayList<>();try{JSONArray j=new JSONArray(p(c).getString("profile:"+pkg,"[]"));for(int i=0;i<j.length();i++)a.add(Target.read(j.getJSONObject(i)));}catch(Exception ignored){}return a;}
 static void save(Context c,String pkg,List<Target> list){try{JSONArray a=new JSONArray();for(Target t:list)a.put(t.json());p(c).edit().putString("profile:"+pkg,a.toString()).apply();}catch(Exception ignored){}}
 static void upsert(Context c,String pkg,Target t){List<Target> a=targets(c,pkg);for(int i=0;i<a.size();i++)if(a.get(i).id.equals(t.id)){a.set(i,t);save(c,pkg,a);return;}if(a.size()<MAX){a.add(t);save(c,pkg,a);}}
 static void remove(Context c,String pkg,String id){List<Target>a=targets(c,pkg);a.removeIf(t->t.id.equals(id));save(c,pkg,a);}
 static boolean sensitive(String text){String s=text==null?"":text.toLowerCase(Locale.ROOT);for(String t:new String[]{"familylink","parental","digitalwellbeing","devicepolicy","permission","credential","password","keyguard","lockscreen","setupwizard","payment","billing","checkout","purchase","bank","wallet","authenticator","accountsettings","security","ageverification","agegate","supervision","systemui","com.android.settings","packageinstaller","installer","incall","emergency","telecom","inputmethod","keyboard","vpn","restricted","consent","biometric","login","signin","signup","verification","administrator","permissioncontroller","dialog","webview","creditcard","financial"})if(s.contains(t))return true;return false;}
 static boolean allowed(Context c,String pkg){if(pkg==null||pkg.equals(c.getPackageName())||sensitive(pkg))return false;try{ApplicationInfo a=c.getPackageManager().getApplicationInfo(pkg,0);boolean system=(a.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0;boolean everyday=java.util.Arrays.asList("com.android.chrome","com.google.android.gm","com.google.android.apps.maps","com.google.android.apps.photos","com.google.android.youtube","com.google.android.apps.docs","com.google.android.calendar","com.google.android.apps.messaging","com.google.android.keep","com.android.gallery3d").contains(pkg);return (!system||everyday)&&c.getPackageManager().getLaunchIntentForPackage(pkg)!=null;}catch(Exception e){return false;}}
}
