package com.caustic.launcher;
import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/** Original clear glass material. All samples are from our own wallpaper, never other apps. */
final class Optics {
 static final String SOURCE = """
 uniform shader backdrop;
 uniform float2 extent;
 uniform float2 origin;
 uniform float2 axisX;
 uniform float2 axisY;
 uniform float corner;
 uniform float depth;
 uniform float shine;
 uniform float3 tone;
 uniform float tint;
 uniform float shade;
 uniform float press;
 uniform float quality;
 half4 main(float2 xy) {
   float2 h = extent * 0.5;
   float rad = min(corner, min(h.x,h.y)-0.5);
   float2 pos = xy-h;
   float2 q = abs(pos)-(h-float2(rad));
   float d = length(max(q,float2(0.0)))+min(max(q.x,q.y),0.0)-rad;
   float coverage = 1.0-smoothstep(-0.7,0.7,d);
   float2 n = max(q,float2(0.0));
   if(length(n)<0.001) { n = q.x>q.y ? float2(1,0):float2(0,1); }
   n = normalize(n)*sign(pos+float2(0.0001));
   float edge = 1.0-smoothstep(0.0,max(1.0,depth*1.6),-d);
   float bend = edge*edge*depth*(0.55+press*0.25);
   float2 local = xy+n*bend;
   float2 uv = origin+axisX*local.x+axisY*local.y;
   half4 a = backdrop.eval(uv);
   float3 col=float3(a.rgb);
   if(quality>0.5 && edge>0.015){half4 r=backdrop.eval(uv+n*edge*depth*0.075);half4 b=backdrop.eval(uv-n*edge*depth*0.075);col=float3(r.r,a.g,b.b);}
   col=mix(col,tone,tint);
   col=col*(1.0-shade);
   float lit=max(0.0,dot(n,normalize(float2(-0.55,-0.85))));
   float rim=exp(-abs(d+0.8)*0.85);
   float bevel=pow(edge,3.0);
   col+=float3(0.65,0.8,1.0)*(rim*(0.055+0.24*lit)+bevel*lit*0.10)*shine;
   col-=float3(0.055,0.045,0.035)*bevel*(1.0-lit)*shine;
   return half4(half3(clamp(col,0.0,1.0)*coverage),half(coverage));
 }
 """;
 static boolean shaderFailed=false;
 static class Scene {
  Bitmap bitmap,photo;BitmapShader shader;int w,h,preset=0;int generation=0;
  void build(int width,int height){if(width<1||height<1)return;if(bitmap!=null&&width==w&&height==h)return;w=width;h=height;int bw=Math.min(w,1440),bh=Math.max(1,Math.round(h*(bw/(float)w)));if(bh>2800){bw=Math.max(1,Math.round(bw*2800f/bh));bh=2800;}
   bitmap=Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(bitmap);c.scale(bw/(float)w,bh/(float)h);Paint p=new Paint(3);
   if(photo!=null){float s=Math.max(w/(float)photo.getWidth(),h/(float)photo.getHeight());float x=photo.getWidth()*s,y=photo.getHeight()*s;c.drawBitmap(photo,null,new RectF((w-x)/2,(h-y)/2,(w+x)/2,(h+y)/2),p);}
   else{int[][] sets={{0xff11152f,0xff333b94,0xff7365df,0xff43b9f0,0xff008c94},{0xff26112f,0xff8a347b,0xffe682a7,0xfff3b45c,0xff90396b},{0xff061d24,0xff23545a,0xff3d958f,0xffb4dc87,0xff167b79},{0xff10141c,0xff414c66,0xff8495ac,0xffc5d3e7,0xff30475b}};int[] a=sets[Math.floorMod(preset,sets.length)];p.setShader(new LinearGradient(0,0,w,h,a[0],a[1],Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,p);
    p.setShader(new LinearGradient(w*.2f,0,w,h*.9f,a[2],a[0],Shader.TileMode.CLAMP));c.drawOval(w*.25f,-h*.26f,w*1.32f,h*.59f,p);
    p.setShader(new LinearGradient(w*.05f,h*.25f,w*.76f,h*.92f,a[4],a[0],Shader.TileMode.CLAMP));c.drawOval(-w*.75f,h*.34f,w*.90f,h*1.26f,p);
    p.setShader(new LinearGradient(w*.55f,h*.45f,w*.99f,h,a[1],a[3],Shader.TileMode.CLAMP));Path path=new Path();path.moveTo(w*1.1f,h*.12f);path.cubicTo(w*.92f,h*.64f,w*.66f,h*.84f,w*.22f,h*1.04f);path.lineTo(w*1.12f,h*1.04f);path.close();c.drawPath(path,p);
    p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(0x5573b9ff);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);}
   shader=new BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);Matrix m=new Matrix();m.setScale(w/(float)bw,h/(float)bh);shader.setLocalMatrix(m);generation++;
  }
  void reset(){w=0;h=0;shader=null;}
 }
 static final class Wall extends View {
  final Scene scene; final Paint p=new Paint(3);
  Wall(Context c,Scene s){super(c);scene=s;}
  @Override protected void onDraw(Canvas c){scene.build(getWidth(),getHeight());if(scene.shader!=null){p.setShader(scene.shader);c.drawRect(0,0,getWidth(),getHeight(),p);p.setShader(null);}}
 }
 static class Lens extends FrameLayout {
  final Home home; final float radius;final boolean icon;final Paint paint=new Paint(3);RuntimeShader material;int lastGeneration=-1;final Matrix lensMatrix=new Matrix(),wallMatrix=new Matrix(),inverse=new Matrix();final float[] points=new float[6],previous=new float[]{Float.NaN,0,0,0,0,0};final Rect visible=new Rect();android.view.ViewTreeObserver observer;final android.view.ViewTreeObserver.OnPreDrawListener tracker=()->{if(getGlobalVisibleRect(visible)&&updateTransform())invalidate();return true;};
  float tintOverride=-1,shadeOverride=-1;
  Lens(Home h,float radius,boolean icon){super(h);home=h;this.radius=radius;this.icon=icon;setWillNotDraw(false);}
  @Override protected void onAttachedToWindow(){super.onAttachedToWindow();observer=getViewTreeObserver();observer.addOnPreDrawListener(tracker);}
  @Override protected void onDetachedFromWindow(){if(observer!=null&&observer.isAlive())observer.removeOnPreDrawListener(tracker);observer=null;super.onDetachedFromWindow();}
  boolean updateTransform(){if(home.wall==null)return false;lensMatrix.reset();wallMatrix.reset();transformMatrixToGlobal(lensMatrix);home.wall.transformMatrixToGlobal(wallMatrix);if(!wallMatrix.invert(inverse))return false;points[0]=0;points[1]=0;points[2]=1;points[3]=0;points[4]=0;points[5]=1;lensMatrix.mapPoints(points);inverse.mapPoints(points);boolean changed=Float.isNaN(previous[0]);for(int i=0;i<6;i++)changed|=Math.abs(points[i]-previous[i])>.002f;if(changed)System.arraycopy(points,0,previous,0,6);return changed;}
  @Override protected void onDraw(Canvas c){super.onDraw(c);Scene s=home.scene;if(s.shader==null||getWidth()<2||getHeight()<2)return;
   if(!shaderFailed&&c.isHardwareAccelerated())try{
    if(material==null)material=new RuntimeShader(SOURCE);
    if(lastGeneration!=s.generation){material.setInputShader("backdrop",s.shader);lastGeneration=s.generation;}
    updateTransform();
    material.setFloatUniform("extent",getWidth(),getHeight());material.setFloatUniform("origin",points[0],points[1]);material.setFloatUniform("axisX",points[2]-points[0],points[3]-points[1]);material.setFloatUniform("axisY",points[4]-points[0],points[5]-points[1]);material.setFloatUniform("corner",Math.min(home.dp(radius),Math.min(getWidth(),getHeight())*.48f));
    float scale=home.dp(1);float depth=Math.min(Math.min(getWidth(),getHeight())*.23f,scale*(icon?10:17)*home.p.getInt("refraction",85)/85f);
    material.setFloatUniform("depth",Math.max(1,depth));material.setFloatUniform("shine",home.p.getInt("shine",85)/100f);int color=home.p.getInt("tint",0xffa5baff);
    material.setFloatUniform("tone",Color.red(color)/255f,Color.green(color)/255f,Color.blue(color)/255f);
    String mode=home.mode();float tint=tintOverride>=0?tintOverride:icon&&mode.equals("Tinted")?.28f:.045f;float shade=shadeOverride>=0?shadeOverride:icon&&mode.equals("Dark glass")?.37f:.06f;
    material.setFloatUniform("tint",tint);material.setFloatUniform("shade",shade);material.setFloatUniform("press",isPressed()?1f:0f);material.setFloatUniform("quality",home.p.getBoolean("hq",false)?1f:0f);
    paint.setShader(material);c.drawRect(0,0,getWidth(),getHeight(),paint);paint.setShader(null);return;
   }catch(RuntimeException ex){shaderFailed=true;android.util.Log.e("CausticOptics","AGSL unavailable",ex);}
   paint.setShader(null);paint.setColor(0x373c567c);c.drawRoundRect(0,0,getWidth(),getHeight(),home.dp(radius),home.dp(radius),paint);
   paint.setStyle(Paint.Style.STROKE);paint.setColor(0x66ffffff);paint.setStrokeWidth(home.dp(1));c.drawRoundRect(1,1,getWidth()-1,getHeight()-1,home.dp(radius),home.dp(radius),paint);paint.setStyle(Paint.Style.FILL);
  }
 }
 static void invalidateLenses(View v){if(v instanceof Lens)v.invalidate();if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)invalidateLenses(g.getChildAt(i));}}
}
