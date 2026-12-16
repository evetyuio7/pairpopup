package dev.luma.router.providers

import android.content.Context
import com.google.ai.edge.litertlm.*
import dev.luma.router.data.*
import dev.luma.router.domain.UsageTracker
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*
import retrofit2.Retrofit
import retrofit2.http.*
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class Input(val model:Model,val prompt:String,val image:String="",val fault:String="")
data class Part(val text:String="",val input:Int?=null,val output:Int?=null,val limits:String="")
class Rejected(val reason:String,val until:Long=0,val transient:Boolean=false): IOException(reason)
interface ProviderAdapter {
    suspend fun test(model:Model)
    suspend fun listModels():List<String>
    fun stream(input:Input):Flow<Part>
    suspend fun send(input:Input):String = stream(input).map { it.text }.toList().joinToString("")
    fun countTokens(text:String)=UsageTracker.estimate(text)
    fun usage(json:JSONObject):Part = json.optJSONObject("usage")?.let {
        Part(input=it.optInt("prompt_tokens",-1).takeIf { n -> n>=0 },
            output=it.optInt("completion_tokens",-1).takeIf { n -> n>=0 })
    } ?: Part()
    fun limits(h:okhttp3.Headers) = listOf("x-ratelimit-remaining-requests","x-ratelimit-remaining-tokens",
        "x-ratelimit-reset-requests","x-ratelimit-reset-tokens","x-ratelimit-limit-requests")
        .mapNotNull { k -> h[k]?.takeIf { Regex("[0-9.:a-zA-Z -]{1,48}").matches(it) }?.let { "$k = $it" } }.joinToString("\n")
}

class Simulator(private val slot:Int):ProviderAdapter {
    override suspend fun test(model:Model) { check(model.provider=="lab") }
    override suspend fun listModels()=listOf("Prism","Swift")
    override fun stream(input:Input)=flow {
        if(input.fault=="429") throw Rejected("Rate limited",System.currentTimeMillis()+60000)
        if(input.fault=="offline") throw Rejected("Simulated outage",transient=true)
        val continued=input.prompt.contains("[Handoff]")
        val answer=if(continued) "I received the handoff. The last request was"
            else "This is a simulated reply from ${input.model.name} on Account $slot. Your request was"
        val tail=input.prompt.substringAfterLast("[Request]").takeLast(240).trim()
        val reply="**Routing test**\n\n$answer\n\n> $tail\n\nNo remote credits used."
        reply.chunked(6).forEachIndexed { index,s ->
            delay(55)
            if(index==6 && input.fault=="partial") throw Rejected("Rate limited",System.currentTimeMillis()+60000)
            emit(Part(s))
        }
    }
}

class Device(private val ctx:Context,private val models:List<Model>):ProviderAdapter {
    companion object { private val guard=Mutex() }
    private fun open(m:Model):Engine {
        val path=File(ctx.filesDir,m.file)
        if(!path.isFile) throw Rejected("Import this model again.")
        return Engine(EngineConfig(modelPath=path.path, backend=Backend.CPU(),
            visionBackend=if(m.vision) Backend.CPU() else null, maxNumTokens=m.context,cacheDir=ctx.cacheDir.path))
    }
    override suspend fun test(model:Model) = guard.withLock { open(model).use { it.initialize(); Unit } }
    override suspend fun listModels()=models.filter { it.provider=="device" }.map { it.name }
    override fun stream(input:Input)=flow {
        guard.withLock {
            open(input.model).use { engine ->
                engine.initialize()
                engine.createConversation().use { session ->
                    val message=if(input.image.isBlank()) Contents.of(input.prompt)
                        else Contents.of(Content.ImageFile(input.image),Content.Text(input.prompt))
                    try {
                        session.sendMessageAsync(message,maxOutputToken=768).collect { emit(Part(it.toString())) }
                    } catch(e:CancellationException) {
                        runCatching { session.cancelProcess() }
                        throw e
                    }
                }
            }
        }
    }.flowOn(Dispatchers.IO)
}

interface LocalApi {
    @GET("models") fun models(@Header("Authorization") auth:String?):retrofit2.Call<ResponseBody>
    @Streaming @POST("chat/completions")
    fun chat(@Header("Authorization") auth:String?,@Body body:RequestBody):retrofit2.Call<ResponseBody>
}
class PrivateServer(link:Link,key:String):ProviderAdapter {
    companion object {
        // Numeric, private IPv4 only. No name lookup, proxy, redirect or cleartext fallback.
        fun endpoint(raw:String):HttpUrl {
            val url=(raw.trim().trimEnd('/')+"/").toHttpUrl()
            require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
                url.query==null && url.fragment==null && url.encodedPath=="/v1/")
            val a=url.host.split('.').map { it.toInt() }
            require(a.size==4 && (a[0]==10 || a[0]==127 || (a[0]==192 && a[1]==168) || (a[0]==172 && a[1] in 16..31)))
            return url
        }
        private val http=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .proxy(java.net.Proxy.NO_PROXY).retryOnConnectionFailure(false)
            .readTimeout(100,TimeUnit.SECONDS).connectTimeout(10,TimeUnit.SECONDS).build()
    }
    private val api=Retrofit.Builder().client(http).baseUrl(endpoint(link.endpoint)).build().create(LocalApi::class.java)
    private val auth=key.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
    private suspend fun execute(call:retrofit2.Call<ResponseBody>):retrofit2.Response<ResponseBody> {
        val r=suspendCancellableCoroutine<retrofit2.Response<ResponseBody>> { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object:retrofit2.Callback<ResponseBody> {
                override fun onResponse(c:retrofit2.Call<ResponseBody>,r:retrofit2.Response<ResponseBody>) {
                    if(continuation.isActive) continuation.resume(r) else r.body()?.close()
                }
                override fun onFailure(c:retrofit2.Call<ResponseBody>,t:Throwable) {
                    if(continuation.isActive) continuation.resumeWithException(IOException())
                }
            })
        }
        if(!r.isSuccessful) {
            val quota=r.errorBody()?.use { it.string().contains("insufficient_quota") }==true
            val now=System.currentTimeMillis()
            val retry=r.headers()["Retry-After"]?.let { s ->
                s.toLongOrNull()?.coerceIn(1,31536000)?.let { now+it*1000 } ?:
                    runCatching { java.time.ZonedDateTime.parse(s,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
            }
            throw when {
                quota || r.code()==402 -> Rejected("Quota exhausted",retry ?: Long.MAX_VALUE)
                r.code()==429 -> Rejected("Rate limited",retry ?: now+60000)
                r.code() in listOf(401,403) -> Rejected("Check server access",Long.MAX_VALUE)
                r.code()>=500 -> Rejected("Server temporarily unavailable",transient=true)
                else -> Rejected("Server declined this input or model.")
            }
        }
        return r
    }
    override suspend fun listModels():List<String> {
        val data=execute(api.models(auth)).body()!!.use { JSONObject(it.string()).getJSONArray("data") }
        return (0 until data.length()).map { data.getJSONObject(it).getString("id") }
    }
    override suspend fun test(model:Model) {
        if(model.name !in listModels()) throw Rejected("Model not listed by this server.")
    }
    override fun stream(input:Input)=flow {
        val content:Any=if(input.image.isEmpty()) input.prompt else {
            val image=android.util.Base64.encodeToString(File(input.image).readBytes(),android.util.Base64.NO_WRAP)
            JSONArray().put(JSONObject().put("type","text").put("text",input.prompt))
                .put(JSONObject().put("type","image_url").put("image_url",JSONObject().put("url","data:image/jpeg;base64,$image")))
        }
        val payload=JSONObject().put("model",input.model.name).put("stream",true)
            .put("messages",JSONArray().put(JSONObject().put("role","user").put("content",content)))
        val call=api.chat(auth,payload.toString().toRequestBody("application/json".toMediaType()))
        val response=execute(call)
        val body=response.body() ?: throw IOException()
        coroutineScope {
            val watcher=launch(Dispatchers.IO,start=CoroutineStart.UNDISPATCHED) {
                try { awaitCancellation() } finally { call.cancel() }
            }
            try {
                body.use {
                    emit(Part(limits=limits(response.headers())))
                    val source=it.source()
                    var complete=false
                    while(currentCoroutineContext().isActive) {
                        val line=source.readUtf8Line() ?: break
                        if(!line.startsWith("data:")) continue
                        val data=line.removePrefix("data:").trim()
                        if(data=="[DONE]") { complete=true; break }
                        val obj=JSONObject(data)
                        if(obj.has("error")) throw Rejected("Server stopped the response.")
                        val choice=obj.optJSONArray("choices")?.optJSONObject(0)
                        if(choice!=null && !choice.isNull("finish_reason")) complete=true
                        val delta=choice?.optJSONObject("delta")
                        emit(usage(obj).copy(text=if(delta==null || delta.isNull("content")) "" else delta.getString("content")))
                    }
                    if(!complete) throw IOException()
                }
            } finally { watcher.cancel() }
        }
    }.flowOn(Dispatchers.IO)
}
