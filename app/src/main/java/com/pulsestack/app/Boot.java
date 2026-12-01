package com.pulsestack.app;
import android.content.*;
import android.provider.Settings;
public class Boot extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){if(Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())&&Prefs.p(c).getBoolean("boot",false)&&Prefs.p(c).getBoolean("enabled",false)&&Settings.canDrawOverlays(c))try{c.startForegroundService(new Intent(c,ShadeService.class));}catch(Exception ignored){}}
}
