"""CI only. Add timing probes to an archived 2.2 fixture. Do not patch a working checkout."""
from pathlib import Path
import sys

root=Path(sys.argv[1]).resolve()
assert root.name=='caustic-previous' and root!=Path.cwd().resolve()
path=root/'app/src/main/java/com/caustic/launcher/Home.java'
src=path.read_text()
assert 'boolean changed=discoverChanged();' in src
src=src.replace('onResume(){super.onResume();','onResume(){resumedAt=SystemClock.elapsedRealtimeNanos();super.onResume();')
src=src.replace('handler.post(tick);}', '''handler.post(tick);
  emit("activity_resume");
  long stamp=resumedAt;
  committed=false;
  logged=false;
  View decor=getWindow().getDecorView();
  if(decor.isHardwareAccelerated()){
   decor.getViewTreeObserver().registerFrameCommitCallback(()->{
    if(!active||resumedAt!=stamp)return;
    committed=true;
    emit("first_frame");
    readyProbe();
   });
   decor.invalidate();
  }
 }
 long resumedAt;
 boolean committed,logged;
 void emit(String event){
  android.util.Log.i("CausticPerf",event+" ms="+(SystemClock.elapsedRealtimeNanos()-resumedAt)/1_000_000.0);
 }
 void readyProbe(){
  if(active&&committed&&hasWindowFocus()&&!logged&&root.isShown()&&!settling){
   logged=true;
   emit("interactive");
  }
 }
 @Override public void onWindowFocusChanged(boolean focus){
  super.onWindowFocusChanged(focus);
  if(focus)readyProbe();
 }''')
assert src.count('void readyProbe()')==1
path.write_text(src)
