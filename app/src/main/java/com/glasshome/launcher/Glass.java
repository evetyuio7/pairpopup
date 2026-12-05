package com.glasshome.launcher;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;

final class Glass extends Drawable {
 final Paint p=new Paint(3); final float radius; final int strength;
 Glass(Context c,int r,int strength){radius=r*c.getResources().getDisplayMetrics().density;this.strength=strength;}
 @Override public void draw(Canvas c){Rect b=getBounds();RectF r=new RectF(b.left+.7f,b.top+.7f,b.right-.7f,b.bottom-.7f);if(r.isEmpty())return;
  p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,r.top,0,r.bottom,new int[]{(strength<<24)|0xffffff,0x386a95bf,0x4846547b,(Math.min(255,strength+12)<<24)|0xffffff},new float[]{0,.27f,.75f,1},Shader.TileMode.CLAMP));c.drawRoundRect(r,radius,radius,p);
  p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.4f);p.setShader(new LinearGradient(r.left,r.top,r.right,r.bottom,0xaaffffff,0x26ffffff,Shader.TileMode.CLAMP));c.drawRoundRect(r,radius,radius,p);p.setShader(null);p.setStyle(Paint.Style.FILL);}
 @Override public void setAlpha(int a){} @Override public void setColorFilter(ColorFilter f){} @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 static class Wallpaper extends View{
  Paint p=new Paint(3);int preset;Bitmap custom;
  Wallpaper(Context c,int preset,Bitmap image){super(c);this.preset=preset;custom=image;}
  @Override protected void onDraw(Canvas c){float w=getWidth(),h=getHeight();if(w==0||h==0)return;
   if(custom!=null&&!custom.isRecycled()){float scale=Math.max(w/custom.getWidth(),h/custom.getHeight());float bw=custom.getWidth()*scale,bh=custom.getHeight()*scale;c.drawBitmap(custom,null,new RectF((w-bw)/2,(h-bh)/2,(w+bw)/2,(h+bh)/2),p);c.drawColor(0x25000000);return;}
   int[][] palettes={{0xff081b36,0xff5383aa,0xffb5d3dc,0xff27496f},{0xff25162f,0xffb96b91,0xfff6b18c,0xff47335e},{0xff102d2c,0xff397f78,0xffc0d9a8,0xff1e414c},{0xff151925,0xff48536b,0xffa0a9c0,0xff242b42}};
   int[] a=palettes[Math.floorMod(preset,palettes.length)];p.setShader(new LinearGradient(0,0,w,h,a[0],a[3],Shader.TileMode.CLAMP));c.drawPaint(p);
   p.setShader(new RadialGradient(w*.82f,h*.28f,w*.95f,new int[]{a[2],a[1],0x00000000},new float[]{0,.43f,1},Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,p);
   p.setShader(new RadialGradient(w*.1f,h*.81f,w*.95f,new int[]{a[1],0x00555555},null,Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,p);
   p.setShader(new LinearGradient(0,0,0,h,0x18000000,0x33000000,Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,p);p.setShader(null);}
 }
}
