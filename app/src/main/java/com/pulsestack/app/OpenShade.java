package com.pulsestack.app;
import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.provider.Settings;
public class OpenShade extends Activity {
 @Override public void onCreate(Bundle b){super.onCreate(b);
  if(!getSystemService(KeyguardManager.class).isKeyguardLocked()){
   if(Settings.canDrawOverlays(this)&&Prefs.listener(this)&&(android.os.Build.VERSION.SDK_INT<33||checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==android.content.pm.PackageManager.PERMISSION_GRANTED)){Prefs.p(this).edit().putBoolean("enabled",true).apply();try{startForegroundService(new Intent(this,ShadeService.class).setAction("OPEN"));}catch(Exception e){Prefs.toast(this,"Open PulseStack settings first");}}
   else startActivity(new Intent(this,MainActivity.class));
  }finish();
 }
}
