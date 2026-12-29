package com.caustic.launcher;
import android.graphics.*;
import android.widget.TextView;
final class GlassClock extends TextView {
 final Home h;final Paint p=new Paint(3);final Matrix transform=new Matrix();final int[] a=new int[2],b=new int[2];boolean failed;
 static final String CODE="""
 uniform shader backdrop;
 uniform shader mask;
 uniform float2 origin;
 uniform float depth;
 uniform float shine;
 half4 main(float2 xy){
 float alpha=mask.eval(xy).a;
 float2 n=float2(mask.eval(xy+float2(2,0)).a-mask.eval(xy-float2(2,0)).a,mask.eval(xy+float2(0,2)).a-mask.eval(xy-float2(0,2)).a);
 float e=clamp(length(n),0.0,1.0);
 float3 rgb=float3(backdrop.eval(xy+origin-n*depth).rgb);
 rgb=mix(rgb,float3(.85,.92,1),.17+e*.38*shine);
 return half4(half3(rgb*alpha),half(alpha));
 }
 """;
 BitmapShader mask;
 int width,height,version;
 String value="";
 GlassClock(Home h){super(h);this.h=h;setTextColor(0xffdce9ff);setIncludeFontPadding(false);}

 private void requestMask(String next,int w,int heightPx) {
  int request=++version;
  value=next;
  width=w;
  height=heightPx;
  mask=null;
  Paint text=new Paint(getPaint());
  text.setColor(Color.WHITE);
  text.setTextAlign(Paint.Align.CENTER);
  HomeStore.GRAPHICS.execute(()->{
   Bitmap image=Bitmap.createBitmap(w,heightPx,Bitmap.Config.ARGB_8888);
   Canvas canvas=new Canvas(image);
   canvas.drawText(next,w/2f,(heightPx-text.ascent()-text.descent())/2,text);
   image.prepareToDraw();
   BitmapShader result=new BitmapShader(image,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
   HomeStore.MAIN.post(()->{ if(request==version){mask=result;invalidate();} });
  });
 }

 @Override protected void onDraw(Canvas c) {
  RuntimeShader shader=h.scene.clock;
  if(h.scene.shader==null || shader==null || failed || !c.isHardwareAccelerated()
       || getWidth()<1 || getHeight()<1) { super.onDraw(c); return; }
  String next=getText().toString();
  if(width!=getWidth() || height!=getHeight() || !value.equals(next)) requestMask(next,getWidth(),getHeight());
  if(mask==null){super.onDraw(c);return;}
  try {
   shader.setInputShader("mask",mask);
   shader.setInputShader("backdrop",h.scene.shader);
   getLocationOnScreen(a);
   h.wall.getLocationOnScreen(b);
   shader.setFloatUniform("origin",a[0]-b[0],a[1]-b[1]);
   shader.setFloatUniform("depth",h.dp(7)*h.optic("refraction")/85f);
   shader.setFloatUniform("shine",h.optic("shine")/100f);
   p.setShader(shader);
   c.drawRect(0,0,getWidth(),getHeight(),p);
   p.setShader(null);
  } catch(RuntimeException e){failed=true;super.onDraw(c);}
 }
}
