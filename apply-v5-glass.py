#!/usr/bin/env python3
from pathlib import Path
import hashlib
j=Path("app/src/main/java/com/pairpulse/app")
protected={n:hashlib.sha256((j/n).read_bytes()).hexdigest() for n in ["MonitorService.java","MainActivity.java"]}
p=j/"Island.java"
s=p.read_text()
old='GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}'
new='''int mixGlass(int a,int b,float f){return android.graphics.Color.argb(android.graphics.Color.alpha(a),Math.round(android.graphics.Color.red(a)*(1-f)+android.graphics.Color.red(b)*f),Math.round(android.graphics.Color.green(a)*(1-f)+android.graphics.Color.green(b)*f),Math.round(android.graphics.Color.blue(a)*(1-f)+android.graphics.Color.blue(b)*f));}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{mixGlass(color,0xff91b9e7,.27f),mixGlass(color,0xff283a5b,.17f),color,mixGlass(color,0xff9bbce9,.13f)});d.setCornerRadius(dp(radius));d.setStroke(dp(1),0x66b9d4ff);return d;}'''
assert s.count(old)==1
s=s.replace(old,new)
s=s.replace('bg(0xff08090c,40)','bg(0xe60b1425,40)').replace('motion.setDuration(330);motion.setInterpolator(new DecelerateInterpolator(2f));','motion.setDuration(280);motion.setInterpolator(new android.view.animation.PathInterpolator(.18f,.85f,.27f,1f));')
p.write_text(s)
g=Path("app/build.gradle")
g.write_text(g.read_text().replace("versionCode 4; versionName '4.0'","versionCode 5; versionName '4.1-glass'"))
for n,h in protected.items():assert hashlib.sha256((j/n).read_bytes()).hexdigest()==h
print("Island glass surfaces updated; original pairing renderer intact.")
