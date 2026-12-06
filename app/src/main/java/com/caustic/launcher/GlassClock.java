package com.caustic.launcher;
import android.graphics.*;
import android.widget.TextView;
final class GlassClock extends TextView {
 final Home h;final Paint p=new Paint(3);final Matrix transform=new Matrix();final int[] a=new int[2],b=new int[2];RuntimeShader shader;boolean failed;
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
 Bitmap mask;BitmapShader maskShader;String previous="";int gen=-1;
 GlassClock(Home h){super(h);this.h=h;setTextColor(0xffdce9ff);setIncludeFontPadding(false);}
 @Override protected void onDraw(Canvas c){String value=getText().toString();if(h.scene.shader==null||failed||!c.isHardwareAccelerated()||getWidth()<1||getHeight()<1){super.onDraw(c);return;}try{if(mask==null||mask.getWidth()!=getWidth()||mask.getHeight()!=getHeight()||!value.equals(previous)){mask=Bitmap.createBitmap(getWidth(),getHeight(),Bitmap.Config.ARGB_8888);Canvas mc=new Canvas(mask);Paint t=new Paint(getPaint());t.setColor(Color.WHITE);t.setTextAlign(Paint.Align.CENTER);float baseline=(getHeight()-t.ascent()-t.descent())/2;mc.drawText(value,getWidth()/2f,baseline,t);maskShader=new BitmapShader(mask,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);previous=value;if(shader!=null)shader.setInputShader("mask",maskShader);}if(shader==null){shader=new RuntimeShader(CODE);shader.setInputShader("mask",maskShader);}if(gen!=h.scene.generation){shader.setInputShader("backdrop",h.scene.shader);gen=h.scene.generation;}getLocationOnScreen(a);h.wall.getLocationOnScreen(b);shader.setFloatUniform("origin",a[0]-b[0],a[1]-b[1]);shader.setFloatUniform("depth",h.dp(7)*h.p.getInt("refraction",85)/85f);shader.setFloatUniform("shine",h.p.getInt("shine",85)/100f);p.setShader(shader);c.drawRect(0,0,getWidth(),getHeight(),p);p.setShader(null);}catch(RuntimeException e){failed=true;super.onDraw(c);}}
}
