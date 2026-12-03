package com.milocall.app

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.*
import android.widget.*

object UI {
    const val BG=0xff10141e.toInt()
    const val CARD=0xff202a3b.toInt()
    const val FG=0xffedf3ff.toInt()
    const val SUB=0xffa8b6cb.toInt()
    const val BLUE=0xffa9c7ff.toInt()
    fun dp(c:Context,v:Int)=(v*c.resources.displayMetrics.density).toInt()
    fun bg(color:Int,r:Int,c:Context)=GradientDrawable().apply{setColor(color);cornerRadius=dp(c,r).toFloat()}
    fun text(c:Context,s:String,z:Int=16,color:Int=FG,bold:Boolean=false)=TextView(c).apply{text=s;textSize=z.toFloat();setTextColor(color);if(bold)setTypeface(null,Typeface.BOLD)}
    fun root(a:Activity,scroll:Boolean=true):LinearLayout {
        val l=LinearLayout(a).apply{orientation=1;setBackgroundColor(BG);setPadding(dp(a,20),dp(a,20),dp(a,20),dp(a,24))}
        val frame=if(scroll)ScrollView(a).apply{setBackgroundColor(BG);isFillViewport=true;addView(l)} else l
        a.setContentView(frame)
        frame.setOnApplyWindowInsetsListener{v,i->
            if(Build.VERSION.SDK_INT>=30){val ins=i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout());v.setPadding(ins.left,ins.top,ins.right,ins.bottom)}
            i
        };frame.requestApplyInsets()
        return l
    }
    fun add(l:LinearLayout,v:View,margin:Int=8){l.addView(v,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(l.context,margin)})}
    fun button(l:LinearLayout,label:String,primary:Boolean=false,run:()->Unit):TextView{
        val c=l.context;val b=text(c,label,16,if(primary)BG else FG,true).apply{gravity=Gravity.CENTER;setPadding(dp(c,12),dp(c,14),dp(c,12),dp(c,14));background=bg(if(primary)BLUE else CARD,16,c);isClickable=true;isFocusable=true;setOnClickListener{run()}}
        add(l,b);return b
    }
    fun note(l:LinearLayout,s:String){add(l,text(l.context,s,13,SUB),5)}
    fun section(l:LinearLayout,s:String){add(l,text(l.context,s,12,BLUE,true),20)}
    fun toast(c:Context,s:String)=Toast.makeText(c,s,Toast.LENGTH_SHORT).show()
}
