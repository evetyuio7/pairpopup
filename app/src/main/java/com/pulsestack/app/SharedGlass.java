package com.pulsestack.app;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.Build;
import android.util.Base64;
import android.view.View;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
final class SharedGlass {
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

 static byte[] bytes(InputStream input,int max)throws IOException{if(input==null)throw new IOException();try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>max)throw new IOException("too large");out.write(b,0,n);}return out.toByteArray();}}
 static void importTheme(MainActivity a,Uri uri){try{JSONObject o=new JSONObject(new String(bytes(a.getContentResolver().openInputStream(uri),24*1024*1024),StandardCharsets.UTF_8));if(!"caustic-glass-1".equals(o.getString("format")))throw new IOException();int wall=o.getInt("wall"),depth=o.getInt("refraction"),shine=o.getInt("shine"),tint=o.getInt("tint");if(wall<0||wall>3||depth<0||depth>150||shine<0||shine>150)throw new IOException();byte[] photo=o.has("wallpaper")?Base64.decode(o.getString("wallpaper"),Base64.DEFAULT):null;if(photo!=null){BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(photo,0,photo.length,opts);if(photo.length>12*1024*1024||opts.outWidth<1||opts.outHeight<1||opts.outWidth>4000||opts.outHeight>4000)throw new IOException();}
 new android.app.AlertDialog.Builder(a).setTitle("Import Caustic appearance?").setMessage("Applies wallpaper, glass intensity, tint and motion preference only. Does not change notification access, grouping or system permissions.").setPositiveButton("Import",(d,i)->{try{if(photo!=null)try(FileOutputStream out=a.openFileOutput("glass-wall.jpg",Context.MODE_PRIVATE)){out.write(photo);}Prefs.p(a).edit().putBoolean("shared_glass",true).putBoolean("shared_photo",photo!=null).putInt("shared_wall",wall).putInt("shared_depth",depth).putInt("shared_shine",shine).putInt("shared_tint",tint).putBoolean("shared_hq",o.optBoolean("hq")).putBoolean("shared_reduce",o.optBoolean("reduce_motion")).apply();a.render();Prefs.toast(a,"Appearance imported");}catch(Exception e){Prefs.toast(a,"Import failed");}}).setNegativeButton("Cancel",null).show();}catch(Exception e){Prefs.toast(a,"Invalid appearance file");}}
 static Scene scene(Context c){Scene s=new Scene();s.preset=Prefs.p(c).getInt("shared_wall",0);if(Prefs.p(c).getBoolean("shared_glass",false)&&Prefs.p(c).getBoolean("shared_photo",false))s.photo=BitmapFactory.decodeFile(new File(c.getFilesDir(),"glass-wall.jpg").getAbsolutePath());return s;}
 static final class Wallpaper extends View{final Scene s;final Paint p=new Paint(3);Wallpaper(Context c,Scene s){super(c);this.s=s;}protected void onDraw(Canvas c){s.build(getWidth(),getHeight());if(s.shader!=null){p.setShader(s.shader);c.drawRect(0,0,getWidth(),getHeight(),p);p.setShader(null);}}}
 static void attach(OpenShade a,View v,int radius){if(!Prefs.p(a).getBoolean("glass_cards",true))return;v.setBackground(new Surface(a,v,radius));}
 static class Surface extends Drawable{final OpenShade a;final View v;final int radius;final Paint p=new Paint(3);final int[] pos=new int[2],origin=new int[2];RuntimeShader shader;int gen=-1;boolean failed;Surface(OpenShade a,View v,int radius){this.a=a;this.v=v;this.radius=radius;}public void draw(Canvas c){Rect b=getBounds();if(b.width()<1||b.height()<1)return;Scene s=a.glassScene;if(Build.VERSION.SDK_INT>=33&&s!=null&&s.shader!=null&&!failed&&c.isHardwareAccelerated()&&a.glassWall!=null)try{if(shader==null)shader=new RuntimeShader(SOURCE);if(gen!=s.generation){shader.setInputShader("backdrop",s.shader);gen=s.generation;}v.getLocationOnScreen(pos);a.glassWall.getLocationOnScreen(origin);shader.setFloatUniform("extent",b.width(),b.height());shader.setFloatUniform("origin",pos[0]-origin[0],pos[1]-origin[1]);shader.setFloatUniform("axisX",1,0);shader.setFloatUniform("axisY",0,1);shader.setFloatUniform("corner",Math.min(radius,Math.min(b.width(),b.height())*.48f));shader.setFloatUniform("depth",Math.max(1,Prefs.dp(a,15)*Prefs.p(a).getInt("shared_depth",85)/85f));shader.setFloatUniform("shine",Prefs.p(a).getInt("shared_shine",85)/100f);int tint=Prefs.p(a).getInt("shared_tint",0xffa5baff);shader.setFloatUniform("tone",Color.red(tint)/255f,Color.green(tint)/255f,Color.blue(tint)/255f);shader.setFloatUniform("tint",.045f);shader.setFloatUniform("shade",.14f);shader.setFloatUniform("press",v.isPressed()?1:0);shader.setFloatUniform("quality",Prefs.p(a).getBoolean("shared_hq",false)?1:0);p.setShader(shader);c.drawRect(b,p);p.setShader(null);return;}catch(RuntimeException e){failed=true;android.util.Log.w("PulseStackGlass","shader fallback",e);}p.setColor(0x33304465);c.drawRoundRect(new RectF(b),radius,radius,p);p.setColor(0x66d4e7ff);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);c.drawRoundRect(new RectF(b),radius,radius,p);p.setStyle(Paint.Style.FILL);}public void setAlpha(int x){}public void setColorFilter(ColorFilter x){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}}
 static void refresh(View v){if(v.getBackground() instanceof Surface)v.invalidate();if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++)refresh(g.getChildAt(i));}}
 static GradientDrawable banner(int radius,int color){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0x665a7397,0x40233149,0x66455773});d.setCornerRadius(radius);d.setStroke(1,(color&0xffffff)|0x99000000);return d;}
}
