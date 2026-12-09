package com.handlehunt.app

import android.content.Context
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray

data class Site(val name: String, val url: String, val check: String, val errorMsg: String?)
enum class Status(val label: String) {
    FOUND("Found"), NOT_FOUND("Not found"), UNKNOWN("Couldn't verify")
}
data class CheckResult(val site: Site, val url: String, val status: Status, val reason: String)
data class Page(val code: Int, val url: HttpUrl, val body: String,
    val truncated: Boolean = false, val challenged: Boolean = false, val html: Boolean = true)

object SiteCatalog {
    fun load(context: Context): List<Site> {
        val raw = context.assets.open("sites.json").bufferedReader().use { it.readText() }
        val array = JSONArray(raw)
        val names = HashSet<String>()
        return List(array.length()) { i ->
            val item = array.getJSONObject(i)
            val site = Site(item.getString("name"), item.getString("url"), item.getString("check"),
                if (item.isNull("errorMsg")) null else item.getString("errorMsg"))
            require(names.add(site.name) && site.name.isNotBlank()) { "Duplicate or empty site name" }
            require(site.check in setOf("status_code", "message"))
            require(site.check != "message" || !site.errorMsg.isNullOrBlank())
            require(site.url.split("{username}").size == 2)
            val u = site.url.replace("{username}", "example-handle").toHttpUrl()
            require(u.isHttps && u.username.isEmpty() && u.password.isEmpty())
            require(u.host == site.url.replace("{username}", "different-handle").toHttpUrl().host)
            site
        }
    }
}

object ProfileRules {
    private val uncertainShells = setOf("Instagram", "Threads", "X (Twitter)", "TikTok", "Twitch",
        "YouTube", "Bluesky", "Spotify", "Pinterest", "Snapchat", "Reddit", "Patreon",
        "Hugging Face", "Crates.io", "Kaggle", "CodeSandbox", "Replit", "AniList",
        "ArtStation", "Flickr", "Docker Hub", "Telegram")
    private val challenges = listOf("verify you are human", "verify that you are human",
        "checking your browser before accessing", "just a moment...</title>",
        "attention required! | cloudflare", "access denied</title>", "unusual traffic from your computer network",
        "enable javascript and cookies to continue", "please complete the security check",
        "automated access is prohibited", "you have been blocked", "too many requests",
        "log in to continue", "login to continue", "sign in to continue",
        "log in to see photos and videos", "sign in to see this profile",
        "this content is not available in your country")
    fun normalize(raw: String): String = raw.trim().removePrefix("@")
    fun validate(handle: String): String? = when {
        handle.isEmpty() -> "Enter a username."
        handle.length > 80 -> "Use a username of 80 characters or fewer."
        handle == "." || handle == ".." || handle.any { it.isISOControl() || it.isWhitespace() } ->
            "Use a single handle without spaces or control characters."
        else -> null
    }
    fun profileUrl(site: Site, handle: String): HttpUrl {
        require(validate(handle) == null)
        val encoded = URLEncoder.encode(handle, "UTF-8").replace("+", "%20")
        return site.url.replace("{username}", encoded).toHttpUrl()
    }
    private fun sameHost(a: HttpUrl, b: HttpUrl) =
        a.host.removePrefix("www.") == b.host.removePrefix("www.")
    private fun safePath(target: HttpUrl, final: HttpUrl, handle: String): Boolean {
        if (!final.isHttps || !sameHost(target, final)) return false
        if (target.queryParameterNames.any { target.queryParameter(it) == handle })
            return target.queryParameterNames.any { target.queryParameter(it) == handle && final.queryParameter(it) == handle }
        val lower = handle.lowercase(Locale.ROOT)
        return final.pathSegments.any {
            val s = it.lowercase(Locale.ROOT)
            s == lower || s == "@$lower" || s == "~$lower" || s == "$lower.bsky.social" ||
                s == "user:$lower"
        }
    }
    fun classify(site: Site, target: HttpUrl, handle: String, page: Page): CheckResult {
        fun result(s: Status, reason: String) = CheckResult(site, target.toString(), s, reason)
        val body = page.body.lowercase(Locale.ROOT)
        val loginPath = page.url.pathSegments.any { it.lowercase(Locale.ROOT) in
            setOf("login", "signin", "sign-in", "challenge", "captcha", "checkpoint", "consent") } &&
            page.url.encodedPath != target.encodedPath
        if (page.challenged || page.code in setOf(401,403,407,429,451,503) ||
            challenges.any(body::contains) || loginPath)
            return result(Status.UNKNOWN, "Blocked, rate limited or sign-in required")
        if (page.code == 404 || page.code == 410) return result(Status.NOT_FOUND, "HTTP ${page.code}")
        if (page.code !in 200..299) return result(Status.UNKNOWN, "HTTP ${page.code}")
        if (!safePath(target, page.url, handle)) return result(Status.UNKNOWN, "Redirected away from the profile")
        if (!page.html) return result(Status.UNKNOWN, "Unexpected response type")
        val marker = site.errorMsg?.lowercase(Locale.ROOT)
        // Telegram's generic contact invitation is not proof of absence.
        if (site.name == "Telegram" && marker != null && body.contains(marker))
            return result(Status.UNKNOWN, "Generic Telegram contact page")
        if (site.check == "message" && marker != null && body.contains(marker))
            return result(Status.NOT_FOUND, "Platform's missing-profile message")
        if (site.check == "message" && page.truncated)
            return result(Status.UNKNOWN, "Response too large to verify absence message")
        if (site.name in setOf("Wikipedia", "Wikimedia Commons") &&
            listOf("this page does not exist", "there is currently no text in this page",
                "wikipedia does not have a user page with this exact name").any(body::contains))
            return result(Status.NOT_FOUND, "No user page")
        if (site.name in uncertainShells) {
            val title = Regex("(?is)<title[^>]*>(.*?)</title>").find(page.body)?.groupValues?.get(1).orEmpty()
            val metas = Regex("(?is)<meta\\s+[^>]*(?:og:title|twitter:title)[^>]*>").findAll(page.body)
                .map { it.value }.take(12).joinToString(" ")
            val evidence = (title + " " + metas).lowercase(Locale.ROOT)
            val needle = Regex("(?<![a-z0-9_.-])" + Regex.escape(handle.lowercase(Locale.ROOT)) + "(?![a-z0-9_.-])")
            if (!needle.containsMatchIn(evidence))
                return result(Status.UNKNOWN, "Generic page or client-rendered profile")
        }
        return result(Status.FOUND, "Profile-like HTTPS response; verify manually")
    }
}

class ProfileChecker(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply { maxRequests = 10; maxRequestsPerHost = 2 })
        .callTimeout(10, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true).followSslRedirects(false)
        .retryOnConnectionFailure(false).cookieJar(CookieJar.NO_COOKIES)
        .cache(null).build()
) {
    companion object { private const val MAX_BODY = 1024L * 1024L }
    fun search(sites: List<Site>, handle: String): Flow<CheckResult> = channelFlow {
        val limit = Semaphore(10)
        coroutineScope {
            sites.forEach { site ->
                launch { limit.withPermit { send(check(site, handle)) } }
            }
        }
    }
    suspend fun check(site: Site, handle: String): CheckResult {
        val target = ProfileRules.profileUrl(site, handle)
        fun unknown(reason: String) = CheckResult(site, target.toString(), Status.UNKNOWN, reason)
        return try {
            val request = Request.Builder().url(target)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 (KHTML, like Gecko) HandleHunt/1.0")
                .header("Accept", "text/html,application/xhtml+xml;q=0.9")
                .get().build()
            suspendCancellableCoroutine { continuation ->
                val call = client.newCall(request)
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) continuation.resume(unknown(
                            if (e is java.io.InterruptedIOException) "Timed out" else "Network or TLS error"))
                    }
                    override fun onResponse(call: Call, response: Response) {
                        val result = try {
                            response.use { r ->
                                val challenged = r.header("cf-mitigated")?.equals("challenge", true) == true
                                val kind = r.body?.contentType()?.toString().orEmpty()
                                val peek = r.peekBody(MAX_BODY + 1)
                                val bytes = peek.bytes()
                                val truncated = bytes.size > MAX_BODY
                                val text = String(bytes, 0, minOf(bytes.size, MAX_BODY.toInt()), Charsets.UTF_8)
                                ProfileRules.classify(site, target, handle, Page(r.code, r.request.url, text,
                                    truncated, challenged, kind.isEmpty() || kind.contains("html", true) ||
                                        kind.startsWith("text/", true)))
                            }
                        } catch (_: IOException) { unknown("Response interrupted or timed out") }
                          catch (_: Exception) { unknown("Unexpected response") }
                        if (continuation.isActive) continuation.resume(result)
                    }
                })
            }
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) { unknown("Request could not be completed") }
    }
}
