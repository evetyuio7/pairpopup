package dev.luma.router.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import dev.luma.router.domain.*
import java.text.DateFormat
import java.util.Date

val palette=listOf(Color(0xFF70DFCA),Color(0xFFAF9AFF),Color(0xFFFFB87A),Color(0xFF79BCFF))
val night=darkColorScheme(primary=palette[0],onPrimary=Color(0xFF06241E),secondary=palette[1],
    background=Color(0xFF090E1A),surface=Color(0xFF101827),surfaceVariant=Color(0xFF253045),
    onSurface=Color(0xFFF2F5FF),onBackground=Color(0xFFF2F5FF),onSurfaceVariant=Color(0xFFBDC9DD),
    primaryContainer=Color(0xFF17483F),onPrimaryContainer=Color(0xFFA1F3DF),outline=Color(0xFF7988A6))
val day=lightColorScheme(primary=Color(0xFF006A5F),secondary=Color(0xFF5540A5),
    background=Color(0xFFF1F6FB),surface=Color.White,onSurface=Color(0xFF132137),onSurfaceVariant=Color(0xFF435269))
val colors @Composable get()=MaterialTheme.colorScheme
val type @Composable get()=MaterialTheme.typography
fun whenText(n:Long) = if(n==Long.MAX_VALUE) "Manual" else DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(n))

@Composable fun Glass(modifier:Modifier=Modifier, accent:Color=colors.primary, body:@Composable ColumnScope.()->Unit) {
    val shape=RoundedCornerShape(24.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(colors.surface.copy(alpha=.8f))
        .background(Brush.linearGradient(listOf(accent.copy(alpha=.085f),Color.Transparent)))
        .border(1.dp,colors.onSurface.copy(alpha=.105f),shape).padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp),content=body)
}
@Composable fun Title(s:String)=Text(s,style=type.titleMedium,fontWeight=FontWeight.SemiBold)
@Composable fun Hint(s:String,modifier:Modifier=Modifier)=Text(s,modifier,style=type.bodySmall,color=colors.onSurfaceVariant)
@Composable fun Label(s:String)=Text(s,style=type.labelMedium,color=colors.primary,letterSpacing=1.sp,fontWeight=FontWeight.Bold)
@Composable fun Action(icon:ImageVector,name:String,enabled:Boolean=true,click:()->Unit) {
    IconButton(onClick=click,enabled=enabled,modifier=Modifier.size(48.dp)) { Icon(icon,name,Modifier.size(21.dp)) }
}
@Composable fun Spread(body:@Composable RowScope.()->Unit)=Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
    horizontalArrangement=Arrangement.SpaceBetween,content=body)
@Composable fun Strip(body:@Composable RowScope.()->Unit)=Row(Modifier.horizontalScroll(rememberScrollState()),
    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp),content=body)
@Composable fun Toggle(label:String,on:Boolean,change:(Boolean)->Unit)=Spread {
    Text(label,Modifier.weight(1f),style=type.bodyMedium); Switch(on,change)
}
@Composable fun Tag(s:String,selected:Boolean=false,click:()->Unit)=FilterChip(selected,click,{ Text(s) },shape=CircleShape)
@Composable fun Field(label:String,value:String,lines:Int=1,onChange:(String)->Unit) {
    OutlinedTextField(value,onChange,Modifier.fillMaxWidth(),label={Text(label)},singleLine=lines==1,
        maxLines=lines,shape=RoundedCornerShape(16.dp))
}
@Composable fun OptionsRow(title:String,choices:List<String>,selected:String,change:(String)->Unit) {
    Hint(title)
    Strip { choices.forEach { Tag(it,it==selected) { change(it) } } }
}
@Composable fun Modal(title:String,close:()->Unit,content:@Composable ColumnScope.()->Unit) {
    Dialog(onDismissRequest=close) {
        Surface(shape=RoundedCornerShape(26.dp),tonalElevation=3.dp) {
            Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Title(title); content()
                TextButton(close,Modifier.align(Alignment.End)) { Text("Close") }
            }
        }
    }
}
@Composable fun Confirm(title:String,body:String,close:()->Unit,ok:()->Unit) {
    AlertDialog(onDismissRequest=close,title={Title(title)},text={Text(body)},
        confirmButton={TextButton({ok();close()}){Text("Confirm",color=colors.error)}},
        dismissButton={TextButton(close){Text("Cancel")}})
}
@Composable fun MeterBar(percent:Int,threshold:Int) {
    val value by androidx.compose.animation.core.animateFloatAsState(percent.coerceIn(0,100)/100f,label="Usage")
    val tint=when {percent>=threshold -> colors.error;percent>=threshold-10 -> Color(0xFFECA344);else -> colors.primary}
    val mark=colors.onSurface
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val y=size.height/2
        drawLine(mark.copy(alpha=.15f),androidx.compose.ui.geometry.Offset(0f,y),androidx.compose.ui.geometry.Offset(size.width,y),y,StrokeCap.Round)
        if(value>0) drawLine(tint,androidx.compose.ui.geometry.Offset(0f,y),androidx.compose.ui.geometry.Offset(size.width*value,y),y,StrokeCap.Round)
        val x=size.width*threshold/100
        drawLine(mark,androidx.compose.ui.geometry.Offset(x,0f),androidx.compose.ui.geometry.Offset(x,size.height),2.dp.toPx())
    }
}
@Composable fun ModelRows(routes:List<Route>,selected:String,choose:(Route)->Unit) {
    if(routes.isEmpty()) Hint("Connect an active model in Accounts or start the simulator.")
    routes.forEach { route ->
        Glass(Modifier.clickable { choose(route) }) {
            Label(if(route.id==selected) "SELECTED" else route.status(System.currentTimeMillis()))
            Title(route.name)
            Hint("${route.plan} · quality ${route.quality}/5 · speed ${route.speed}/5 · ${route.context} context")
            MeterBar(route.percent,route.threshold)
            Hint("${route.percent}% of local budget · switch at ${route.threshold}%")
        }
    }
}
