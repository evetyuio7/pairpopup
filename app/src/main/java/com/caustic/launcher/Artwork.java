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
  while(head<tail){int i=queue[head++];a[i]=0;int x=i%w;int[] nb={i-w,i+w,x==0?-1:i-1,x==w-1?-1:i+1};for(int j:nb)if(j>=0&&j<n&&!seen[j]&&near(a[j],ref)){seen[j]=true;queue[tail++]=j;}}
  if(tail>0&&tail<n*.92)b.setPixels(a,0,w,0,0,w,h);
 }
 static boolean near(int a,int b){return Color.alpha(a)>235&&Math.abs(Color.red(a)-Color.red(b))<25&&Math.abs(Color.green(a)-Color.green(b))<25&&Math.abs(Color.blue(a)-Color.blue(b))<25;}
 static Bitmap crop(Bitmap b){int w=b.getWidth(),h=b.getHeight(),l=w,t=h,r=-1,bt=-1;int[] pixels=new int[w*h];b.getPixels(pixels,0,w,0,0,w,h);for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(Color.alpha(pixels[y*w+x])>28){l=Math.min(l,x);r=Math.max(r,x);t=Math.min(t,y);bt=Math.max(bt,y);}if(r<l||bt<t)return b;return Bitmap.createBitmap(b,l,t,r-l+1,bt-t+1);}
}
