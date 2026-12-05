package com.caustic.launcher;
import android.graphics.Rect;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import java.util.*;

final class DragMotion {
 final Home h;
 final WeakHashMap<View,String> sources=new WeakHashMap<>();
 final ArrayList<Slot> slots=new ArrayList<>();
 static final class Slot{final View v;final int page,index;final String key;final boolean dock;Slot(View v,int p,int i,String k,boolean d){this.v=v;page=p;index=i;key=k;dock=d;}}
 String candidate,carried;View candidateView,ghost;float x0,y0,x,y;boolean armed=false;Slot over;boolean merge=false;int edge=0;final int[] loc=new int[2];final Rect rect=new Rect();
 final Runnable arm=()->armNow();
 final Runnable dwell=()->mergeNow();
 final Runnable edgeTurn=()->turnNow();
 DragMotion(Home h){this.h=h;}
 long duration(int n){return h.p==null||h.p.getBoolean("reduce_motion",false)?0:n;}
 void source(View v,String k){sources.put(v,k);}
 void slot(View v,int p,int i,String k,boolean dock){slots.add(new Slot(v,p,i,k,dock));}
 void clearViews(){sources.clear();slots.clear();over=null;h.handler.removeCallbacks(dwell);}
 boolean descendant(View v,View parent){if(parent==null)return false;while(v!=null){if(v==parent)return true;ViewParent p=v.getParent();v=p instanceof View?(View)p:null;}return false;}
 boolean contains(View v,float px,float py){if(!v.isShown()||!v.isAttachedToWindow()||!v.getGlobalVisibleRect(rect))return false;v.getLocationOnScreen(loc);return px>=loc[0]&&px<loc[0]+v.getWidth()&&py>=loc[1]&&py<loc[1]+v.getHeight()&&rect.contains((int)px,(int)py);}
 View hitSource(float px,float py){View best=null;int area=Integer.MAX_VALUE;for(View v:new ArrayList<>(sources.keySet())){if(v==null||h.overlay!=null&&!descendant(v,h.overlay)||!contains(v,px,py))continue;int a=v.getWidth()*v.getHeight();if(a<area){area=a;best=v;}}return best;}
 void armNow(){if(candidate!=null&&candidateView!=null&&candidateView.isAttachedToWindow()){armed=true;candidateView.cancelLongPress();candidateView.animate().scaleX(.92f).scaleY(.92f).setDuration(duration(100)).start();candidateView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);}}
 void mergeNow(){if(carried==null||over==null||over.dock||over.key.equals(carried)||!h.apps.containsKey(carried)||!(h.apps.containsKey(over.key)||h.folders.containsKey(over.key)))return;merge=true;resetPreview();over.v.animate().scaleX(.72f).scaleY(.72f).setDuration(duration(180)).setInterpolator(new OvershootInterpolator(.8f)).start();if(ghost!=null)ghost.animate().scaleX(.74f).scaleY(.74f).setDuration(duration(180)).start();over.v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}
 void turnNow(){if(carried==null||edge==0)return;int next=h.page+edge;if(next<0||next>=h.pages.size())return;resetPreview();h.handler.removeCallbacks(dwell);over=null;merge=false;h.dragPage(next);makeGhost();moveGhost();edge=0;h.handler.postDelayed(()->updateTarget(),100);}
 boolean touch(MotionEvent e){int a=e.getActionMasked();x=e.getRawX();y=e.getRawY();
  if(carried!=null){if(a==MotionEvent.ACTION_MOVE){moveGhost();updateTarget();return true;}if(a==MotionEvent.ACTION_UP){updateTarget();Slot dest=over;String k=carried;boolean folder=merge;cancel();if(dest!=null)h.commitDrag(k,dest.page,dest.index,dest.key,folder);else h.render();return true;}if(a==MotionEvent.ACTION_CANCEL||a==MotionEvent.ACTION_POINTER_DOWN){cancel();h.render();return true;}return true;}
  if(a==MotionEvent.ACTION_DOWN){clearCandidate();if(h.p==null||h.p.getBoolean("layout_lock",false)||h.sliding||h.settling)return false;candidateView=hitSource(x,y);if(candidateView!=null){candidate=sources.get(candidateView);x0=x;y0=y;h.handler.postDelayed(arm,300);}return false;}
  if(candidate==null)return false;
  if(a==MotionEvent.ACTION_MOVE){float d=(float)Math.hypot(x-x0,y-y0);if(!armed&&d>h.dp(10)){clearCandidate();return false;}if(armed&&d>h.dp(7)){String k=candidate;h.cancelTouch(e);clearCandidate();carried=k;h.drag=true;h.sliding=false;h.settling=false;h.closeOverlay();if(h.page<0||h.page>=h.pages.size())h.page=h.homePage();h.render();makeGhost();moveGhost();h.handler.postDelayed(()->updateTarget(),60);return true;}return armed;}
  if(a==MotionEvent.ACTION_UP&&armed){String k=candidate;h.cancelTouch(e);clearCandidate();h.contextMenu(k);return true;}if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL||a==MotionEvent.ACTION_POINTER_DOWN)clearCandidate();return false;
 }
 void clearCandidate(){h.handler.removeCallbacks(arm);if(candidateView!=null)candidateView.animate().scaleX(1).scaleY(1).setDuration(duration(100)).start();candidate=null;candidateView=null;armed=false;}
 void makeGhost(){if(ghost!=null&&ghost.getParent() instanceof ViewGroup)((ViewGroup)ghost.getParent()).removeView(ghost);ghost=h.tile(carried,true);sources.remove(ghost);ghost.setClickable(false);ghost.setElevation(h.dp(18));ghost.setAlpha(.96f);int width=h.dp(84),height=h.dp(88);h.root.addView(ghost,new FrameLayout.LayoutParams(width,height));ghost.setScaleX(.86f);ghost.setScaleY(.86f);ghost.animate().scaleX(1.12f).scaleY(1.12f).setDuration(duration(180)).setInterpolator(new OvershootInterpolator(1.2f)).start();for(Slot slot:slots)if(slot.key.equals(carried))slot.v.setAlpha(.2f);}
 void moveGhost(){if(ghost==null||h.root==null)return;h.root.getLocationOnScreen(loc);ghost.setTranslationX(x-loc[0]-h.dp(42));ghost.setTranslationY(y-loc[1]-h.dp(44));Optics.invalidateLenses(ghost);}
 int bx(Slot s){s.v.getLocationOnScreen(loc);return loc[0]-Math.round(s.v.getTranslationX());}
 int by(Slot s){s.v.getLocationOnScreen(loc);return loc[1]-Math.round(s.v.getTranslationY());}
 Slot find(){Slot best=null;double distance=Double.MAX_VALUE;for(Slot s:slots){if(!s.v.isAttachedToWindow()||!s.v.isShown()||(!s.dock&&s.page!=h.page))continue;if(!s.v.getGlobalVisibleRect(rect))continue;int a=bx(s),b=by(s),w=s.v.getWidth(),ht=s.v.getHeight();if(x>=a&&x<a+w&&y>=b&&y<b+ht){double d=Math.hypot(x-a-w/2f,y-b-ht/2f);if(d<distance){best=s;distance=d;}}}return best;}
 void updateTarget(){if(carried==null||h.root==null)return;h.root.getLocationOnScreen(loc);int left=loc[0],right=left+h.root.getWidth();int e=x<left+h.dp(24)?-1:x>right-h.dp(24)?1:0;if(e!=edge){edge=e;h.handler.removeCallbacks(edgeTurn);if(e!=0)h.handler.postDelayed(edgeTurn,650);}
  Slot hit=find();if(hit==over)return;h.handler.removeCallbacks(dwell);resetPreview();over=hit;merge=false;if(ghost!=null)ghost.animate().scaleX(1.12f).scaleY(1.12f).setDuration(duration(120)).start();if(hit==null)return;if(!hit.dock){preview(hit);if(!hit.key.isEmpty()&&!hit.key.equals(carried))h.handler.postDelayed(dwell,650);}
 }
 void preview(Slot dest){if(dest.page<0||dest.page>=h.pages.size())return;ArrayList<String> original=h.pages.get(dest.page),next=reorder(original,carried,dest.index,Math.max(h.slots(),original.size()));for(Slot s:slots){if(s.dock||s.page!=dest.page||s.key.isEmpty()||s.key.equals(carried))continue;int to=next.indexOf(s.key);Slot target=null;for(Slot q:slots)if(!q.dock&&q.page==s.page&&q.index==to){target=q;break;}if(target!=null&&target!=s){float dx=bx(target)-bx(s),dy=by(target)-by(s);s.v.animate().translationX(dx).translationY(dy).setInterpolator(new OvershootInterpolator(.8f)).setDuration(duration(190)).start();}}}
 void resetPreview(){for(Slot s:slots)s.v.animate().translationX(0).translationY(0).scaleX(1).scaleY(1).setInterpolator(new OvershootInterpolator(.6f)).setDuration(duration(140)).start();}
 void cancel(){clearCandidate();h.handler.removeCallbacks(dwell);h.handler.removeCallbacks(edgeTurn);resetPreview();for(Slot s:slots)s.v.setAlpha(1);if(ghost!=null&&ghost.getParent() instanceof ViewGroup)((ViewGroup)ghost.getParent()).removeView(ghost);ghost=null;carried=null;over=null;merge=false;edge=0;h.drag=false;}
 static ArrayList<String> reorder(List<String> original,String key,int index,int capacity){ArrayList<String> a=new ArrayList<>(original);int old=a.indexOf(key);while(a.size()<Math.max(capacity,index+1))a.add("");if(old==index)return a;if(old>=0)a.set(old,"");if(a.get(index).isEmpty()){a.set(index,key);return a;}int hole=-1;for(int i=index+1;i<a.size();i++)if(a.get(i).isEmpty()){hole=i;break;}if(hole>=0){for(int i=hole;i>index;i--)a.set(i,a.get(i-1));}else{for(int i=index-1;i>=0;i--)if(a.get(i).isEmpty()){hole=i;break;}if(hole>=0){for(int i=hole;i<index;i++)a.set(i,a.get(i+1));}else{a.add("");for(int i=a.size()-1;i>index;i--)a.set(i,a.get(i-1));}}a.set(index,key);while(a.size()>capacity&&a.get(a.size()-1).isEmpty())a.remove(a.size()-1);return a;}
}
