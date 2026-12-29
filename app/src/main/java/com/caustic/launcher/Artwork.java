package com.caustic.launcher;
import android.graphics.*;
import android.graphics.drawable.*;
import java.util.*;

final class Artwork {
 static Bitmap render(Drawable source,boolean clear){
  if(source==null)return null;
  Drawable d=source.getConstantState()==null?source:source.getConstantState().newDrawable().mutate();
  boolean adaptive=d instanceof AdaptiveIconDrawable,mono=false;
  if(clear&&adaptive){AdaptiveIconDrawable a=(AdaptiveIconDrawable)d;Drawable m=a.getMonochrome();d=m!=null?m:a.getForeground();mono=m!=null;if(d==null)return null;}
  int n=128;Bitmap b=Bitmap.createBitmap(n,n,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);int extra=clear&&adaptive?12:0;d.setBounds(-extra,-extra,n+extra,n+extra);d.draw(c);
  if(!clear)return b;
  if(!mono)removeMatte(b);
  Bitmap cropped=crop(b);
  // An opaque tile cannot be converted to a glyph by SRC_IN. Use the actual artwork instead.
  return usableGlyph(cropped)?cropped:null;
 }
 static boolean usableGlyph(Bitmap b){if(b==null)return false;int w=b.getWidth(),h=b.getHeight();int[] a=new int[w*h];b.getPixels(a,0,w,0,0,w,h);int opaque=0,edges=0,edgeTotal=0;for(int y=0;y<h;y++)for(int x=0;x<w;x++){int alpha=Color.alpha(a[y*w+x]);if(alpha>160)opaque++;if(x==0||x==w-1||y==0||y==h-1){edgeTotal++;if(alpha>160)edges++;}}
  float fill=opaque/(float)a.length,edge=edges/(float)Math.max(1,edgeTotal);
  // Reject solid squares, rounded-square masks and nearly-solid circular backgrounds.
  return fill>.025f&&fill<.73f&&!(fill>.57f&&edge>.45f);
 }
 static void removeMatte(Bitmap b){int w=b.getWidth(),h=b.getHeight(),n=w*h;int[] a=new int[n];b.getPixels(a,0,w,0,0,w,h);
  int[] seeds={a[0],a[w-1],a[n-1],a[n-w],a[w/2],a[(h-1)*w+w/2],a[(h/2)*w],a[(h/2)*w+w-1]};int ref=0,best=0;
  for(int v:seeds){if(Color.alpha(v)<245)continue;int count=0;for(int t:seeds)if(near(t,v))count++;if(count>best){best=count;ref=v;}}
  if(best<3)return;boolean[] seen=new boolean[n];int[] queue=new int[n];int head=0,tail=0;
  for(int i=0;i<n;i++)if((i<w||i>=n-w||i%w==0||i%w==w-1)&&near(a[i],ref)&&!seen[i]){seen[i]=true;queue[tail++]=i;}
  int[] nb=new int[4];
  while(head<tail){int i=queue[head++];a[i]=0;int x=i%w;
   nb[0]=i-w;nb[1]=i+w;nb[2]=x==0?-1:i-1;nb[3]=x==w-1?-1:i+1;for(int j:nb)if(j>=0&&j<n&&!seen[j]&&near(a[j],ref)){seen[j]=true;queue[tail++]=j;}}
  if(tail>0&&tail<n*.92)b.setPixels(a,0,w,0,0,w,h);
 }
 static boolean near(int a,int b){return Color.alpha(a)>235&&Math.abs(Color.red(a)-Color.red(b))<25&&Math.abs(Color.green(a)-Color.green(b))<25&&Math.abs(Color.blue(a)-Color.blue(b))<25;}
 static Bitmap crop(Bitmap b){int w=b.getWidth(),h=b.getHeight(),l=w,t=h,r=-1,bt=-1;int[] pixels=new int[w*h];b.getPixels(pixels,0,w,0,0,w,h);for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(Color.alpha(pixels[y*w+x])>28){l=Math.min(l,x);r=Math.max(r,x);t=Math.min(t,y);bt=Math.max(bt,y);}if(r<l||bt<t)return b;return Bitmap.createBitmap(b,l,t,r-l+1,bt-t+1);}
 static Bitmap experimental(Drawable source){Bitmap b=render(source,false);if(b==null)return null;int w=b.getWidth(),h=b.getHeight();int[] px=new int[w*h];b.getPixels(px,0,w,0,0,w,h);int[] samples={px[w/2],px[(h-1)*w+w/2],px[(h/2)*w],px[(h/2)*w+w-1],px[(h/5)*w+w/5],px[(h/5)*w+4*w/5],px[(4*h/5)*w+w/5],px[(4*h/5)*w+4*w/5]};int ref=0,best=0;for(int q:samples){if(Color.alpha(q)<180)continue;int count=0;for(int v:samples)if(Color.alpha(v)>180&&dist(q,v)<75)count++;if(count>best){best=count;ref=q;}}if(best<2)return null;Bitmap winner=null;float score=0;int[] mask=new int[px.length];for(int threshold:new int[]{35,55,80,105,135}){int n=0;for(int k=0;k<px.length;k++){int a=Color.alpha(px[k]);float strength=Math.max(0,Math.min(1,(dist(px[k],ref)-threshold)/32f));int alpha=Math.round(a*strength);mask[k]=(alpha<<24)|0xffffff;if(alpha>160)n++;}float fill=n/(float)px.length;if(fill<.04f||fill>.68f)continue;Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);out.setPixels(mask,0,w,0,0,w,h);out=crop(out);if(!usableGlyph(out))continue;float quality=1-Math.abs(fill-.30f);if(quality>score){winner=out;score=quality;}}return winner;}
 static float dist(int a,int b){int r=Color.red(a)-Color.red(b),g=Color.green(a)-Color.green(b),bl=Color.blue(a)-Color.blue(b);return (float)Math.sqrt(r*r+g*g+bl*bl);}
}
