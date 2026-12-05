package com.caustic.launcher;
import android.graphics.*;
import android.graphics.drawable.*;
import java.util.*;

final class Artwork {
 static Bitmap render(Drawable source,boolean clear){if(source==null)return null;Drawable d=source.getConstantState()==null?source:source.getConstantState().newDrawable().mutate();boolean adaptive=d instanceof AdaptiveIconDrawable;boolean mono=false;
  if(clear&&adaptive){AdaptiveIconDrawable a=(AdaptiveIconDrawable)d;Drawable m=a.getMonochrome();d=m!=null?m:a.getForeground();mono=m!=null;if(d==null)return null;}
  int n=160;Bitmap b=Bitmap.createBitmap(n,n,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);int extra=clear&&adaptive?24:0;d.setBounds(-extra,-extra,n+extra,n+extra);d.draw(c);
  if(clear&&!mono){removeMatte(b);return crop(b);}return clear?crop(b):b;
 }
 // Remove only a near-uniform, opaque edge-connected matte. Interior white glyphs are not erased.
 static void removeMatte(Bitmap b){int w=b.getWidth(),h=b.getHeight(),n=w*h;int[] a=new int[n];b.getPixels(a,0,w,0,0,w,h);int ref=a[0];if(Color.alpha(ref)<245)return;int[] corners={a[w-1],a[n-1],a[n-w]};int match=0;for(int v:corners)if(near(v,ref))match++;if(match<2)return;boolean[] seen=new boolean[n];int[] queue=new int[n];int head=0,tail=0;for(int i=0;i<n;i++){if((i<w||i>=n-w||i%w==0||i%w==w-1)&&near(a[i],ref)&&!seen[i]){seen[i]=true;queue[tail++]=i;}}
  while(head<tail){int i=queue[head++];a[i]=0;int[] nb={i-w,i+w,i%w==0?-1:i-1,i%w==w-1?-1:i+1};for(int j:nb)if(j>=0&&j<n&&!seen[j]&&near(a[j],ref)){seen[j]=true;queue[tail++]=j;}}
  if(tail>0&&tail<n*.92)b.setPixels(a,0,w,0,0,w,h);
 }
 static boolean near(int a,int b){return Color.alpha(a)>235&&Math.abs(Color.red(a)-Color.red(b))<30&&Math.abs(Color.green(a)-Color.green(b))<30&&Math.abs(Color.blue(a)-Color.blue(b))<30;}
 static Bitmap crop(Bitmap b){int l=b.getWidth(),t=b.getHeight(),r=-1,bt=-1;for(int y=0;y<b.getHeight();y++)for(int x=0;x<b.getWidth();x++)if(Color.alpha(b.getPixel(x,y))>28){l=Math.min(l,x);r=Math.max(r,x);t=Math.min(t,y);bt=Math.max(bt,y);}if(r<l||bt<t)return b;return Bitmap.createBitmap(b,l,t,r-l+1,bt-t+1);}
}
