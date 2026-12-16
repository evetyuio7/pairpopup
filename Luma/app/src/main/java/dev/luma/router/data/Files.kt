package dev.luma.router.data

import android.graphics.*
import android.net.Uri
import android.provider.OpenableColumns
import dev.luma.router.domain.Redact
import dev.luma.router.providers.Rejected
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.File
import java.security.MessageDigest
import java.util.UUID

private fun Repository.name(uri:Uri)=ctx.contentResolver.query(uri,null,null,null,null)?.use { cursor ->
    if(cursor.moveToFirst()) cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
} ?: "File"

suspend fun Repository.attach(id:Long,uri:Uri) {
    val cr=ctx.contentResolver
    if(cr.getType(uri).orEmpty().startsWith("image/")) {
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it,null,bounds) }
        require(bounds.outWidth>0 && bounds.outHeight>0)
        val options=BitmapFactory.Options().apply {
            while(maxOf(bounds.outWidth,bounds.outHeight)/inSampleSize>1600) inSampleSize*=2
        }
        val bitmap=cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it,null,options) } ?: throw Rejected("Image cannot be read.")
        val f=File(File(ctx.filesDir,"images").apply { mkdirs() },UUID.randomUUID().toString()+".jpg")
        f.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,86,it)) }
        bitmap.recycle()
        edit(id) { it.copy(attachment=f.path) }
    } else {
        val label=name(uri)
        val contents=cr.openInputStream(uri)!!.bufferedReader().use { reader ->
            val buf=CharArray(32001)
            var size=0
            while(size<buf.size) { val n=reader.read(buf,size,buf.size-size); if(n<=0) break; size+=n }
            if(size>32000) throw Rejected("Text attachment exceeds 32,000 characters.")
            vault.redact(String(buf,0,size))
        }
        edit(id) { it.copy(draft=it.draft+"\n[File: $label]\n$contents\n") }
    }
}

suspend fun Repository.importModel(uri:Uri) {
    val label=name(uri)
    if(!label.endsWith(".litertlm",true)) throw Rejected("Select a .litertlm file.")
    val id=UUID.randomUUID().toString()
    val f=File(ctx.filesDir,"$id.litertlm")
    try {
        val digest=MessageDigest.getInstance("SHA-256")
        ctx.contentResolver.openInputStream(uri)!!.use { input ->
            f.outputStream().use { out ->
                val buffer=ByteArray(256*1024)
                var total=0L
                while(true) {
                    currentCoroutineContext().ensureActive()
                    val n=input.read(buffer)
                    if(n<0) break
                    out.write(buffer,0,n); digest.update(buffer,0,n); total+=n
                    progress.value="Importing · ${total/1048576} MB"
                }
            }
        }
        require(f.length()>1000000)
        if(label=="Qwen3-0.6B.litertlm" && digest.digest().joinToString("") { "%02x".format(it) } !=
            "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108") throw Rejected("Model checksum changed or download incomplete.")
        dao.save(Model(id,"device",label.substringBeforeLast('.'),dao.catalog().size,file=f.name))
        prefs.put("simOnly",false)
    } catch(e:Exception) { f.delete(); throw e } finally { progress.value="" }
}
suspend fun Repository.export(uri:Uri,id:Long?,markdown:Boolean) {
    val secrets=dao.connections().filter { it.provider=="lan" }.map { vault.get(it.id) }
    ctx.contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use { out ->
        fun line(s:String) { out.appendLine(Redact.clean(s,secrets)) }
        if(id==null) {
            prefs.state.first().values.filterKeys { it !in listOf("identity","fault","chat") }.forEach { (k,v) -> line("$k = $v") }
            dao.connections().forEach { line("${it.id} · ${it.plan} · ${it.threshold}% · ${it.cap} / ${it.window}") }
            dao.catalog().forEach { line(it.copy(file="").toString()) }
        } else {
            fun heading(s:String)=line(if(markdown) "## $s" else s)
            heading(dao.chat(id)!!.title)
            var cursor=0L
            while(true) {
                val rows=dao.batch(id,cursor)
                if(rows.isEmpty()) break
                rows.forEach { m ->
                    dao.trace(m.id)?.let { line(it.divider); line(it.first); line(it.details) }
                    dao.packet(m.id)?.let { heading("Handoff · ${it.source}"); line(it.body) }
                    heading("${if(m.user) "You" else m.label} · ${java.util.Date(m.time)}")
                    line(m.text); if(m.image.isNotEmpty()) line("[Local image excluded]")
                    line(m.note); line(""); cursor=m.id
                }
            }
        }
    }
}
