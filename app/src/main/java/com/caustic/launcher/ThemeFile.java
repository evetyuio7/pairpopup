package com.caustic.launcher;
import android.net.Uri;
import android.util.Base64;
import java.io.*;
import org.json.JSONObject;
final class ThemeFile {
 static void write(Home h,Uri uri){try{JSONObject o=new JSONObject().put("format","caustic-glass-1").put("wall",h.p.getInt("wall",0)).put("tint",h.p.getInt("tint",0xffa5baff)).put("refraction",h.p.getInt("refraction",85)).put("shine",h.p.getInt("shine",85)).put("reduce_motion",h.p.getBoolean("reduce_motion",false)).put("hq",h.p.getBoolean("hq",false));if(h.p.getBoolean("photo",false)){File f=new File(h.getFilesDir(),"wall.jpg");if(f.isFile())o.put("wallpaper",Base64.encodeToString(Backup.read(new FileInputStream(f),12*1024*1024),Base64.NO_WRAP));}try(OutputStream out=h.getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException();out.write(o.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}h.toast("Appearance exported");}catch(Exception e){h.toast("Appearance export failed");}}
}
