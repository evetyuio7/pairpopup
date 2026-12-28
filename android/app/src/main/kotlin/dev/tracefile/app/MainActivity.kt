package dev.tracefile.app

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.view.WindowManager
import androidx.core.content.FileProvider
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class MainActivity : FlutterActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private var pending: MethodChannel.Result? = null
    private var export: String? = null

    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        File(cacheDir,"outbox").listFiles()?.forEach { if(System.currentTimeMillis()-it.lastModified()>3600000) it.delete() }
        MethodChannel(engine.dartExecutor.binaryMessenger,"tracefile/device").setMethodCallHandler { c,r ->
            try { handle(c,r) } catch (_:Exception) {
                if (pending === r) { pending=null; export=null }
                r.error("device","Could not open that action. Check your installed apps.",null)
            }
        }
    }
    private fun key(): SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias="tracefile-v1"
        (store.getKey(alias,null) as? SecretKey)?.let { return it }
        val gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return gen.generateKey()
    }
    private fun vault(id:String,value:String?,write:Boolean):String? {
        val aad=id.toByteArray()
        val name=MessageDigest.getInstance("SHA-256").digest(aad).joinToString("") { "%02x".format(it) }
        val file=AtomicFile(File(noBackupFilesDir,name+".enc"))
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        if(write) {
            if(value==null){file.delete();return null}
            cipher.init(Cipher.ENCRYPT_MODE,key())
            cipher.updateAAD(aad)
            val encrypted=cipher.doFinal(value.toByteArray())
            val out=file.startWrite()
            try {out.write(cipher.iv);out.write(encrypted);file.finishWrite(out)}
            catch(e:Exception){file.failWrite(out);throw e}
            return null
        }
        val bytes=try {file.readFully()}catch(e:java.io.FileNotFoundException){return null}
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes,0,12))
        cipher.updateAAD(aad)
        return String(cipher.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8)
    }
    private fun background(r:MethodChannel.Result,block:()->Any?){
        io.execute {
            try{val answer=block(); runOnUiThread {r.success(answer)}}
            catch(_:Exception){runOnUiThread {r.error("storage","Could not read or save the protected file.",null)}}
        }
    }
    private fun handle(c:MethodCall,r:MethodChannel.Result){
        fun arg(k:String)=requireNotNull(c.argument<String>(k))
        when(c.method){
            "load","save" -> background(r){vault(arg("id"),c.argument<String>("data"),c.method=="save")}
            "mail" -> {
                val to=arg("to")
                require(Regex("[A-Za-z0-9._+-]+@[A-Za-z0-9.-]+").matches(to))
                val uri="mailto:"+to+"?subject="+Uri.encode(arg("subject"))+"&body="+Uri.encode(arg("text"))
                startActivity(Intent(Intent.ACTION_SENDTO,Uri.parse(uri)))
                r.success(null)
            }
            "open" -> {
                val uri=Uri.parse(arg("url"))
                require(uri.scheme in listOf("http","https")&&!uri.host.isNullOrBlank())
                startActivity(Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE))
                r.success(null)
            }
            "import","export","share" -> {
                if(pending!=null){r.error("busy","Finish the active file action first.",null);return}
                if(c.method=="import"){
                    pending=r
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE); type="*/*"
                        putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("application/json","text/*","application/octet-stream"))
                    },42)
                    return
                }
                val name=arg("name")
                require(Regex("[A-Za-z0-9_-]+\\.(json|md)").matches(name))
                val mime=if(name.endsWith(".json"))"application/json" else "text/markdown"
                if(c.method=="share"){
                    val dir=File(cacheDir,"outbox").apply{mkdirs()}
                    val file=File(dir,name)
                    file.writeText(arg("text"))
                    val data=FileProvider.getUriForFile(this,packageName+".files",file)
                    val send=Intent(Intent.ACTION_SEND).apply{
                        type=mime;putExtra(Intent.EXTRA_STREAM,data)
                        clipData=ClipData.newRawUri(name,data)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(send,"Share report"))
                    window.decorView.postDelayed({if(System.currentTimeMillis()-file.lastModified()>590000)file.delete()},600000)
                    r.success(null)
                }else{
                    pending=r; export=arg("text")
                    startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply{
                        type=mime; addCategory(Intent.CATEGORY_OPENABLE);putExtra(Intent.EXTRA_TITLE,name)
                    },43)
                }
            }
            else -> r.notImplemented()
        }
    }
    @Deprecated("Flutter Activity file result")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode!=42 && requestCode!=43)return
        val result=pending?:return
        val content=export
        pending=null; export=null
        val uri=data?.data
        if(resultCode!=Activity.RESULT_OK||uri==null){result.success(null);return}
        background(result){
            if(requestCode==42){
                requireNotNull(contentResolver.openInputStream(uri)).use { stream ->
                    val bytes=ByteArray(512001)
                    var count=0
                    while(count<bytes.size){
                        val n=stream.read(bytes,count,bytes.size-count)
                        if(n<0)break
                        count+=n
                    }
                    require(count<bytes.size)
                    bytes.decodeToString(0,count,throwOnInvalidSequence=true)
                }
            }else{
                requireNotNull(contentResolver.openOutputStream(uri,"wt")).use{ it.write(requireNotNull(content).toByteArray()) }
                "ok"
            }
        }
    }
    override fun onDestroy(){io.shutdown(); super.onDestroy()}
}
