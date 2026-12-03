package com.pulsestack.app;
import android.Manifest;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.view.*;
import android.widget.*;

final class ControlPanel extends LinearLayout {
 final OpenShade a; final AudioManager audio; TextView wifi,data,bt,volumeLabel; SeekBar volume; boolean dragging;
 int dp(float x){return Prefs.dp(a,x);}
 ControlPanel(OpenShade a){super(a);this.a=a;audio=a.getSystemService(AudioManager.class);setOrientation(VERTICAL);setPadding(dp(9),dp(6),dp(9),dp(6));setBackground(Prefs.rounded(Prefs.card(a),Prefs.radius(a)));
  LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER);addView(row);
  wifi=tile("Wi-Fi",()->systemPanel(Settings.Panel.ACTION_WIFI,Settings.ACTION_WIFI_SETTINGS));data=tile("Mobile data",()->systemPanel(Settings.Panel.ACTION_INTERNET_CONNECTIVITY,Settings.ACTION_WIRELESS_SETTINGS));bt=tile("Bluetooth",()->bluetooth());
  for(TextView t:new TextView[]{wifi,data,bt}){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(53),1);lp.setMargins(dp(2),0,dp(2),0);row.addView(t,lp);}
  LinearLayout sound=new LinearLayout(a);sound.setGravity(Gravity.CENTER_VERTICAL);addView(sound);
  volumeLabel=Prefs.text(a,"Media volume",12,Prefs.fg(a));sound.addView(volumeLabel,new LinearLayout.LayoutParams(dp(88),-2));
  volume=new SeekBar(a);volume.setContentDescription("Media volume");volume.setMax(Math.max(1,audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)));sound.addView(volume,new LinearLayout.LayoutParams(0,dp(38),1));
  volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int v,boolean user){if(user&&!a.locked())try{audio.setStreamVolume(AudioManager.STREAM_MUSIC,v,0);}catch(Exception ignored){}}public void onStartTrackingTouch(SeekBar b){dragging=true;}public void onStopTrackingTouch(SeekBar b){dragging=false;}});
  TextView more=tile("Sound",()->{try{audio.adjustVolume(AudioManager.ADJUST_SAME,AudioManager.FLAG_SHOW_UI);}catch(Exception e){Prefs.toast(a,"Sound control unavailable");}});sound.addView(more,new LinearLayout.LayoutParams(dp(64),dp(38)));
 }
 TextView tile(String text,Runnable r){TextView t=Prefs.text(a,text,12,Prefs.fg(a));t.setGravity(Gravity.CENTER);t.setBackground(Prefs.rounded(Prefs.backdrop(a),dp(12)));t.setOnClickListener(v->{if(!a.locked())r.run();});return t;}
 void systemPanel(String action,String fallback){try{a.startActivity(new Intent(action));}catch(Exception e){try{a.startActivity(new Intent(fallback));}catch(Exception ignored){Prefs.toast(a,"Control unavailable");}}}
 BluetoothAdapter adapter(){BluetoothManager m=a.getSystemService(BluetoothManager.class);return m==null?null:m.getAdapter();}
 boolean btAllowed(){return a.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED;}
 void bluetooth(){try{if(btAllowed()){BluetoothAdapter b=adapter();if(b!=null&&!b.isEnabled()){a.startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));return;}}a.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));}catch(Exception e){Prefs.toast(a,"Bluetooth control unavailable");}}
 void update(boolean lock){if(lock||!Prefs.p(a).getBoolean("controls",true)){setVisibility(GONE);return;}setVisibility(VISIBLE);
  String w="Wi-Fi";try{WifiManager m=a.getApplicationContext().getSystemService(WifiManager.class);if(m!=null)w+=m.isWifiEnabled()?" · On":" · Off";}catch(Exception ignored){}wifi.setText(w+"\nSystem panel");
  String d="Mobile data";try{TelephonyManager m=a.getSystemService(TelephonyManager.class);if(m!=null)d+=m.isDataEnabled()?" · On":" · Off";}catch(Exception ignored){}data.setText(d+"\nSystem panel");
  String b="Bluetooth";try{if(btAllowed()&&adapter()!=null)b+=adapter().isEnabled()?" · On":" · Off";}catch(Exception ignored){}bt.setText(b+"\nSystem control");
  try{int v=audio.getStreamVolume(AudioManager.STREAM_MUSIC);if(!dragging)volume.setProgress(v);volumeLabel.setText("Media "+v+"/"+volume.getMax());}catch(Exception ignored){}
 }
}
