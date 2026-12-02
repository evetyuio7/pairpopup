package com.pulsestack.app;
import android.content.*;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.util.List;

final class MediaPanel extends LinearLayout {
 final Context c; ImageView art; TextView title,artist,prev,play,next,times; SeekBar seek;
 MediaController controller; boolean dragging=false; Bitmap shown; String sig="";
 int dp(float n){return Prefs.dp(c,n);}
 MediaPanel(Context c){super(c);this.c=c;setOrientation(VERTICAL);setPadding(dp(13),dp(12),dp(13),dp(12));setBackground(Prefs.rounded(Prefs.card(c),Prefs.radius(c)));
  LinearLayout top=new LinearLayout(c);top.setGravity(Gravity.CENTER_VERTICAL);addView(top);
  art=new ImageView(c);art.setScaleType(ImageView.ScaleType.CENTER_CROP);art.setBackground(Prefs.rounded(Prefs.backdrop(c),dp(12)));art.setClipToOutline(true);top.addView(art,new LayoutParams(dp(62),dp(62)));
  LinearLayout text=Prefs.vertical(c);text.setPadding(dp(12),0,0,0);top.addView(text,new LayoutParams(0,-2,1));
  title=Prefs.text(c,"Media",17,Prefs.fg(c));title.setTypeface(null,1);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);text.addView(title);
  artist=Prefs.text(c,"",13,Prefs.secondary(c));artist.setSingleLine(true);artist.setEllipsize(android.text.TextUtils.TruncateAt.END);text.addView(artist);
  seek=new SeekBar(c);seek.setMax(1000);seek.setContentDescription("Playback position");addView(seek,new LayoutParams(-1,dp(28)));
  seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int n,boolean user){}public void onStartTrackingTouch(SeekBar b){dragging=true;}public void onStopTrackingTouch(SeekBar b){dragging=false;try{if(controller!=null&&!locked()){MediaMetadata m=controller.getMetadata();long duration=m==null?0:m.getLong(MediaMetadata.METADATA_KEY_DURATION);if(duration>0)controller.getTransportControls().seekTo(duration*b.getProgress()/1000);}}catch(Exception ignored){}}});
  times=Prefs.text(c,"",11,Prefs.secondary(c));times.setGravity(Gravity.CENTER);addView(times);
  LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER);addView(row);
  prev=control("⏮","Previous track",()->controller.getTransportControls().skipToPrevious());play=control("▶","Play or pause",()->{PlaybackState s=controller.getPlaybackState();if(s!=null&&s.getState()==PlaybackState.STATE_PLAYING)controller.getTransportControls().pause();else controller.getTransportControls().play();});next=control("⏭","Next track",()->controller.getTransportControls().skipToNext());
  for(TextView b:new TextView[]{prev,play,next})row.addView(b,new LayoutParams(0,dp(44),1));
  setVisibility(GONE);
 }
 boolean locked(){return c.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked();}
 TextView control(String x,String desc,Runnable r){TextView b=Prefs.text(c,x,24,Prefs.fg(c));b.setGravity(Gravity.CENTER);b.setContentDescription(desc);b.setOnClickListener(v->{if(controller!=null&&!locked()&&b.isEnabled())try{r.run();}catch(Exception ignored){}});return b;}
 void enabled(View v,boolean b){v.setEnabled(b);v.setAlpha(b?1:.33f);}
 String fmt(long ms){long s=Math.max(0,ms/1000);return (s/60)+":"+String.format(java.util.Locale.ROOT,"%02d",s%60);}
 void reset(){controller=null;shown=null;sig="";art.setImageDrawable(null);title.setText("");artist.setText("");setVisibility(GONE);}
 void update(boolean lock){
  if(lock||!Prefs.p(c).getBoolean("media",true)){reset();return;}
  try{
   List<MediaController> sessions=c.getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(c,StackListener.class));
   MediaController chosen=null;
   for(MediaController mc:sessions){PlaybackState s=mc.getPlaybackState();if(s!=null&&s.getState()==PlaybackState.STATE_PLAYING){chosen=mc;break;}}
   if(chosen==null)for(MediaController mc:sessions){PlaybackState s=mc.getPlaybackState();if(s!=null&&s.getState()==PlaybackState.STATE_PAUSED){chosen=mc;break;}}
   if(chosen==null){reset();return;}controller=chosen;PlaybackState state=chosen.getPlaybackState();MediaMetadata m=chosen.getMetadata();
   String t=m==null?null:m.getString(MediaMetadata.METADATA_KEY_TITLE),a=m==null?null:m.getString(MediaMetadata.METADATA_KEY_ARTIST);
   if(t==null||t.isEmpty())t="Media playback";if(a==null||a.isEmpty())a=chosen.getPackageName();
   title.setText(t);artist.setText(a);
   Bitmap image=m==null?null:m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);if(image==null&&m!=null)image=m.getBitmap(MediaMetadata.METADATA_KEY_ART);
   if(image!=shown){shown=image;art.setImageBitmap(image);}if(image==null)try{art.setImageDrawable(c.getPackageManager().getApplicationIcon(chosen.getPackageName()));}catch(Exception ignored){}
   long actions=state.getActions();boolean playing=state.getState()==PlaybackState.STATE_PLAYING;play.setText(playing?"Ⅱ":"▶");enabled(prev,(actions&PlaybackState.ACTION_SKIP_TO_PREVIOUS)!=0);enabled(next,(actions&PlaybackState.ACTION_SKIP_TO_NEXT)!=0);enabled(play,(actions&(PlaybackState.ACTION_PLAY_PAUSE|(playing?PlaybackState.ACTION_PAUSE:PlaybackState.ACTION_PLAY)))!=0);
   long d=m==null?0:m.getLong(MediaMetadata.METADATA_KEY_DURATION);long pos=state.getPosition();if(playing&&state.getLastPositionUpdateTime()>0)pos+=(long)((SystemClock.elapsedRealtime()-state.getLastPositionUpdateTime())*state.getPlaybackSpeed());
   if(d>0){pos=Math.max(0,Math.min(d,pos));seek.setVisibility(VISIBLE);times.setVisibility(VISIBLE);enabled(seek,(actions&PlaybackState.ACTION_SEEK_TO)!=0);if(!dragging)seek.setProgress((int)(1000.0*pos/d));times.setText(fmt(pos)+"   /   "+fmt(d));}else{seek.setVisibility(GONE);times.setVisibility(GONE);}
   setVisibility(VISIBLE);
  }catch(Exception e){reset();}
 }
}
