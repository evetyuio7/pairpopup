package com.glasshome.launcher;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
final class IconView extends View{
 final Drawable icon;final Paint p=new Paint(3); final boolean tinted;final int tint;final float shape;
 IconView(Context c,Drawable d,boolean t,int col,float shape){super(c);icon=d;tinted=t;tint=col;this.shape=shape;setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
 @Override protected void onDraw(Canvas c){float w=getWidth(),h=getHeight(),size=Math.min(w,h)-4;if(size<2)return;float x=(w-size)/2,y=(h-size)/2;RectF r=new RectF(x,y,x+size,y+size);Path path=new Path();
  float q=size*shape,k=q*.43f;path.moveTo(r.left+q,r.top);path.lineTo(r.right-q,r.top);path.cubicTo(r.right-k,r.top,r.right,r.top+k,r.right,r.top+q);path.lineTo(r.right,r.bottom-q);path.cubicTo(r.right,r.bottom-k,r.right-k,r.bottom,r.right-q,r.bottom);path.lineTo(r.left+q,r.bottom);path.cubicTo(r.left+k,r.bottom,r.left,r.bottom-k,r.left,r.bottom-q);path.lineTo(r.left,r.top+q);path.cubicTo(r.left,r.top+k,r.left+k,r.top,r.left+q,r.top);path.close();
  p.setColor(0xffd6dfec);p.setShadowLayer(3,0,2,0x55000000);c.drawPath(path,p);p.clearShadowLayer();int save=c.save();c.clipPath(path);
  p.setColor(tinted?0xff202838:0xffeef2f8);c.drawRect(r,p);
  if(icon!=null){Drawable d=icon.getConstantState()!=null?icon.getConstantState().newDrawable().mutate():icon;boolean adaptive=d instanceof AdaptiveIconDrawable;
   if(tinted&&adaptive){Drawable mono=android.os.Build.VERSION.SDK_INT>=33?((AdaptiveIconDrawable)d).getMonochrome():null;if(mono!=null){d=mono;adaptive=false;}else{Drawable fg=((AdaptiveIconDrawable)d).getForeground();if(fg!=null){d=fg;adaptive=false;}}}
   float inset=adaptive?0:size*.10f;d.setBounds((int)(r.left+inset),(int)(r.top+inset),(int)(r.right-inset),(int)(r.bottom-inset));if(tinted)d.setColorFilter(tint,PorterDuff.Mode.SRC_IN);d.draw(c);d.clearColorFilter();}
  p.setShader(new LinearGradient(0,r.top,0,r.bottom,0x28ffffff,0x00000000,Shader.TileMode.CLAMP));c.drawRect(r,p);p.setShader(null);c.restoreToCount(save);p.setStyle(Paint.Style.STROKE);p.setColor(0x55ffffff);p.setStrokeWidth(1);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);
 }
}
