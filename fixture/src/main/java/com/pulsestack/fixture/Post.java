package com.pulsestack.fixture;
import android.app.*;import android.content.*;import android.os.*;
public class Post extends Activity {
 @Override public void onCreate(Bundle b){super.onCreate(b);NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("test","Test",NotificationManager.IMPORTANCE_DEFAULT));
 PendingIntent p=PendingIntent.getActivity(this,1,new Intent(this,Destination.class).putExtra("marker","Exact notification destination"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
 nm.notify(7,new Notification.Builder(this,"test").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("PulseStack fixture message").setContentText("Runtime test content").setContentIntent(p).setVisibility(Notification.VISIBILITY_PRIVATE).build());finish();}
}