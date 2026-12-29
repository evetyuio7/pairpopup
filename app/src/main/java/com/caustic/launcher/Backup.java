package com.caustic.launcher;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class Backup {
 static final int LIMIT=24*1024*1024;
 static final Set<String> KEYS=new HashSet<>(Arrays.asList("pages","dock","folders","mode","wall","photo","tint","refraction","shine","large","hq","clock","auto_add","show_dock","badges","default_page","reduce_motion","layout_lock"));
 static byte[] read(InputStream in,int max)throws IOException{if(in==null)throw new IOException("No file");try(InputStream a=in;ByteArrayOutputStream o=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=a.read(b))!=-1){if(o.size()+n>max)throw new IOException("File too large");o.write(b,0,n);}return o.toByteArray();}}
 static void exportFile(Home h,Uri uri){
  if(!h.pro())return;
  h.save();
  Layout snapshot=h.layout.copy();
  HomeStore.IO.execute(()->exportSnapshot(h,uri,snapshot.widgets));
 }
 static void exportSnapshot(Home h,Uri uri,List<Home.Widget> current){try{JSONObject root=new JSONObject().put("format","caustic-2").put("prefs",new JSONObject());JSONObject p=root.getJSONObject("prefs");for(Map.Entry<String,?> e:h.p.getAll().entrySet())if(KEYS.contains(e.getKey())||(e.getKey().startsWith("original:")||e.getKey().startsWith("experimental:")))p.put(e.getKey(),e.getValue());JSONArray widgets=new JSONArray(h.p.getString("restore_widgets","[]"));for(Home.Widget w:current){AppWidgetProviderInfo i=h.wm.getAppWidgetInfo(w.id);if(i!=null)widgets.put(new JSONObject().put("key",UUID.randomUUID().toString()).put("provider",i.provider.flattenToString()).put("page",w.page).put("height",w.height));}root.put("widgetProviders",widgets);File photo=new File(h.getFilesDir(),"wall.jpg");if(h.p.getBoolean("photo",false)&&photo.isFile())root.put("wallpaper",Base64.encodeToString(read(new FileInputStream(photo),12*1024*1024),Base64.NO_WRAP));byte[] data=root.toString().getBytes(StandardCharsets.UTF_8);if(data.length>LIMIT)throw new IOException("Backup too large");try(OutputStream o=h.getContentResolver().openOutputStream(uri,"wt")){if(o==null)throw new IOException();o.write(data);}h.toast("Layout exported");}catch(Exception e){h.toast("Export failed: "+e.getClass().getSimpleName());}}
 static void importFile(Home h,Uri uri){if(!h.pro())return;try{JSONObject root=new JSONObject(new String(read(h.getContentResolver().openInputStream(uri),LIMIT),StandardCharsets.UTF_8));if(!"caustic-2".equals(root.getString("format")))throw new IOException("Wrong format");JSONObject p=root.getJSONObject("prefs");Iterator<String> pk=p.keys();while(pk.hasNext()){String k=pk.next();Object v=p.get(k);if(Arrays.asList("pages","dock","folders","mode").contains(k)&&!(v instanceof String))throw new IOException();if(Arrays.asList("wall","tint","refraction","shine","default_page").contains(k)&&!(v instanceof Integer))throw new IOException();if((Arrays.asList("photo","large","hq","clock","auto_add","show_dock","badges","reduce_motion","layout_lock").contains(k)||(k.startsWith("original:")||k.startsWith("experimental:")))&&!(v instanceof Boolean))throw new IOException();}if(p.has("mode")&&!Arrays.asList(Home.MODES).contains(p.getString("mode")))throw new IOException();if(p.optInt("wall",0)<0||p.optInt("wall",0)>3||p.optInt("refraction",85)<0||p.optInt("refraction",85)>150||p.optInt("shine",85)<0||p.optInt("shine",85)>150)throw new IOException();JSONArray pages=new JSONArray(p.getString("pages"));if(pages.length()<1||pages.length()>100)throw new IOException();for(int i=0;i<pages.length();i++){JSONArray pg=pages.getJSONArray(i);if(pg.length()>240)throw new IOException();for(int j=0;j<pg.length();j++)if(pg.getString(j).length()>500)throw new IOException();}JSONArray dock=new JSONArray(p.getString("dock"));if(dock.length()>4)throw new IOException();for(int j=0;j<dock.length();j++)dock.getString(j);JSONArray folders=new JSONArray(p.getString("folders"));if(folders.length()>200)throw new IOException();for(int i=0;i<folders.length();i++){JSONObject f=folders.getJSONObject(i);if(f.getString("id").length()>500||f.getString("name").length()>200||f.getJSONArray("items").length()>500)throw new IOException();JSONArray items=f.getJSONArray("items");for(int j=0;j<items.length();j++)items.getString(j);}JSONArray restore=root.optJSONArray("widgetProviders");if(restore==null)restore=new JSONArray();if(restore.length()>100)throw new IOException();for(int i=0;i<restore.length();i++){JSONObject w=restore.getJSONObject(i);if(ComponentName.unflattenFromString(w.getString("provider"))==null||w.getInt("page")<-1||w.getInt("page")>=pages.length()||w.getInt("height")<80||w.getInt("height")>400)throw new IOException();w.put("key",UUID.randomUUID().toString());}byte[] photo=root.has("wallpaper")?Base64.decode(root.getString("wallpaper"),Base64.DEFAULT):null;if(photo!=null){BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(photo,0,photo.length,o);if(o.outWidth<1||o.outHeight<1||o.outWidth>4000||o.outHeight>4000||photo.length>12*1024*1024)throw new IOException();}
 final JSONArray queue=restore;
 HomeStore.MAIN.post(()->{
  if(h.isDestroyed()||!h.active||!h.pro())return;
  new AlertDialog.Builder(h).setTitle("Restore this layout?")
   .setMessage("Replaces Home layout and appearance. Android widgets need to be authorized again. Apps remain in App Library.")
   .setPositiveButton("Restore",(d,i)->{
    List<Home.Widget> previous=new ArrayList<>(h.widgets);
    h.restoring=true;
    h.photoRequest++;
    HomeStore.IO.execute(()->apply(h,p,queue,photo,previous));
   }).setNegativeButton("Cancel",null).show();
 });
 }catch(Exception e){h.toast("Invalid or unsupported backup");}
 }

 static void apply(Home h,JSONObject p,JSONArray queue,byte[] photo,List<Home.Widget> previous){
  try{
   if(photo!=null){
    android.util.AtomicFile file=new android.util.AtomicFile(new File(h.getFilesDir(),"wall.jpg"));
    FileOutputStream out=file.startWrite();
    try{out.write(photo);file.finishWrite(out);}
    catch(Exception e){file.failWrite(out);throw e;}
   }
   SharedPreferences.Editor e=h.p.edit();
   for(String k:h.p.getAll().keySet())if(allowed(k))e.remove(k);
   Iterator<String> it=p.keys();
   while(it.hasNext()){
    String k=it.next();
    if(!allowed(k))continue;
    Object v=p.get(k);
    if(v instanceof Boolean)e.putBoolean(k,(Boolean)v);
    else if(v instanceof Integer)e.putInt(k,(Integer)v);
    else if(v instanceof String)e.putString(k,(String)v);
   }
   e.putBoolean("photo",photo!=null&&p.optBoolean("photo")).putBoolean("initialized",true)
       .putBoolean("auto_add",false).remove("known").putString("widgets","[]")
       .putString("restore_widgets",queue.toString());
   if(!e.commit())throw new IOException();
   Layout restored=Layout.read(h.p);
   HomeStore.MAIN.post(()->{
    h.restoring=false;
    h.store.layout=restored;
    h.store.publish();
    h.toast("Layout restored. Restore widget providers separately.");
    for(Home.Widget w:previous)try{h.host.deleteAppWidgetId(w.id);}catch(RuntimeException ignored){}
   });
  }catch(Exception e){
   HomeStore.MAIN.post(()->{h.restoring=false;h.toast("Restore failed");});
  }
 }
 static boolean allowed(String k){
  return KEYS.contains(k)||k.startsWith("original:")||k.startsWith("experimental:");
 }

 static void removeWidget(Home h,String key){
  HomeStore.IO.execute(()->{
   try{
    JSONArray a=new JSONArray(h.p.getString("restore_widgets","[]"));
    for(int i=a.length()-1;i>=0;i--)if(key.equals(a.getJSONObject(i).optString("key")))a.remove(i);
    h.p.edit().putString("restore_widgets",a.toString()).apply();
   }catch(Exception ignored){}
  });
 }
 static void restoreWidgets(Home h){
  if(!h.pro())return;
  HomeStore.WIDGETS.execute(()->{
   try{
    JSONArray a=new JSONArray(h.p.getString("restore_widgets","[]"));
    if(a.length()==0){h.toast("No widgets waiting to restore");return;}
    String[] labels=new String[a.length()];
    for(int i=0;i<labels.length;i++)labels[i]=a.getJSONObject(i).getString("provider");
    List<AppWidgetProviderInfo> providers=h.wm.getInstalledProviders();
    HomeStore.MAIN.post(()->{
     if(h.isDestroyed()||!h.active)return;
     new AlertDialog.Builder(h).setTitle("Restore a widget").setItems(labels,(d,i)->{
      try{
       JSONObject o=a.getJSONObject(i);
       ComponentName c=ComponentName.unflattenFromString(o.getString("provider"));
       for(AppWidgetProviderInfo info:providers)if(info.provider.equals(c)){
        h.pendingHeight=o.getInt("height");h.pendingRestore=o.getString("key");
        h.bindWidget(info,Math.max(-1,Math.min(h.pages.size()-1,o.getInt("page"))));return;
       }
       h.toast("Widget app unavailable");
      }catch(Exception ex){h.toast("Widget restore unavailable");}
     }).setNegativeButton("Cancel",null).show();
    });
   }catch(Exception e){h.toast("Widget list unavailable");}
  });
 }
}
