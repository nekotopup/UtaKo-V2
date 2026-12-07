package com.utako.app.data.supabase

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Where the signed-in session is kept. The phone uses a file outside its backups; tests keep it in memory. */
interface SessionStore {
    fun read(): String?
    fun write(text: String?)
}

class FileSessionStore(private val file: File) : SessionStore {
    override fun read(): String? = runCatching { file.takeIf { it.isFile }?.readText() }.getOrNull()
    override fun write(text: String?) {
        runCatching { if (text == null) file.delete() else file.apply { parentFile?.mkdirs() }.writeText(text) }
    }
}

class MemorySessionStore(private var text: String? = null) : SessionStore {
    override fun read() = text
    override fun write(text: String?) { this.text = text }
}

data class Session(
    val access: String, val refresh: String?, val userId: String, val email: String, val expiresAt: Long,
    /** Google's own token from the Google sign-in: it is what the YouTube API takes, not Supabase's. */
    val providerToken: String? = null,
)

class AuthError(message: String) : Exception(message)

/**
 * Supabase's REST API over OkHttp, so neither app needs its SDK. Sign-up, sign-in, token refresh, table reads and
 * writes. Only the publishable key lives here; every table is protected by row-level security (supabase/migrations).
 */
class Supabase(
    private val client: OkHttpClient,
    private val url: String,
    private val key: String,
    private val store: SessionStore,
    private val log: (String) -> Unit = {},
) {
    private val json = "application/json".toMediaType()
    private val mutex = Mutex()
    @Volatile private var session: Session? = runCatching { store.read()?.let(::decodeSession) }.getOrNull()

    val signedIn: Boolean get() = session != null
    val email: String? get() = session?.email
    val userId: String? get() = session?.userId
    val providerToken: String? get() = session?.providerToken

    private fun keep(s: Session?) {
        session = s
        store.write(s?.let(::encodeSession))
    }

    /** Null when the project asks for the email to be confirmed first. */
    suspend fun signUp(email: String, password: String): Session? {
        val (code, text) = postJson("$url/auth/v1/signup", JSONObject().put("email", email).put("password", password))
        if (code !in 200..299) throw AuthError(messageOf(text, code))
        if (parseSessionOrNull(text) == null) { log("sign-up: confirm the email, then sign in"); return null }
        return signIn(email, password)
    }

    suspend fun signIn(email: String, password: String): Session {
        val (code, text) = postJson("$url/auth/v1/token?grant_type=password", JSONObject().put("email", email).put("password", password))
        if (code !in 200..299) throw AuthError(messageOf(text, code))
        return (parseSessionOrNull(text) ?: throw AuthError("Unexpected answer from the server")).also(::keep)
    }

    fun signOut() = keep(null)

    /** The page to open for Google or another provider; the answer comes back to [redirect], with the tokens after its #. */
    fun oauthUrl(provider: String, redirect: String, scopes: String? = null): String = buildString {
        append("$url/auth/v1/authorize?provider=").append(enc(provider)).append("&redirect_to=").append(enc(redirect))
        if (!scopes.isNullOrBlank()) append("&scopes=").append(enc(scopes))
    }

    /**
     * Reads the answer the provider sent back: the tokens arrive after the `#` of the redirect address, as `k=v&k=v`.
     * The user's name and id are not in it, so they are asked for. True when it held a session.
     */
    suspend fun finishOAuth(answer: String): Boolean {
        val params = UriQuery.of(answer)
        val access = params["access_token"] ?: run {
            log("sign-in: ${params["error_description"] ?: params["error"] ?: "no token"}")
            return false
        }
        val user = fetchUser(access) ?: run { log("sign-in: no user"); return false }
        keep(Session(access, params["refresh_token"], user.first, user.second,
            System.currentTimeMillis() + (params["expires_in"]?.toLongOrNull() ?: 3600) * 1000, null))
        return true
    }

    private suspend fun fetchUser(access: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url("$url/auth/v1/user").header("apikey", key).header("Authorization", "Bearer $access").build()
            client.newCall(request).execute().use { r ->
                if (!r.isSuccessful) return@runCatching null
                val o = JSONObject(r.body?.string().orEmpty())
                o.getString("id") to o.optString("email")
            }
        }.getOrNull()
    }

    /** A live access token, refreshed when it is about to run out. Null when the user has to sign in again. */
    suspend fun accessToken(): String? = mutex.withLock {
        val s = session ?: return@withLock null
        if (System.currentTimeMillis() < s.expiresAt - 60_000) return@withLock s.access
        val refresh = s.refresh ?: run { keep(null); return@withLock null }
        val (code, text) = runCatching { postJson("$url/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh)) }
            .getOrElse { return@withLock s.access }
        if (code !in 200..299) { log("session ended: $code"); keep(null); return@withLock null }
        (parseSessionOrNull(text) ?: return@withLock null).copy(providerToken = s.providerToken).also(::keep).access
    }

    suspend fun get(path: String): String = call("GET", path, null, null)
    suspend fun insert(path: String, body: Any): String = call("POST", path, body, "return=representation,resolution=merge-duplicates")
    suspend fun patch(path: String, body: Any): String = call("PATCH", path, body, "return=minimal")
    suspend fun delete(path: String): String = call("DELETE", path, null, "return=minimal")

    private suspend fun call(method: String, path: String, body: Any?, prefer: String?): String = withContext(Dispatchers.IO) {
        val token = accessToken() ?: throw AuthError("Sign in first")
        val builder = Request.Builder().url(if (path.startsWith("http")) path else "$url/rest/v1/$path")
            .header("apikey", key).header("Authorization", "Bearer $token").header("Accept", "application/json")
        prefer?.let { builder.header("Prefer", it) }
        val b = body?.let { (if (it is String) it else it.toString()).toRequestBody(json) }
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post(b ?: "{}".toRequestBody(json))
            "PATCH" -> builder.patch(b ?: "{}".toRequestBody(json))
            "DELETE" -> builder.delete()
            else -> error("method $method")
        }
        client.newCall(builder.build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw AuthError(messageOf(text, r.code))
            text
        }
    }

    private suspend fun postJson(target: String, body: JSONObject): Pair<Int, String> = withContext(Dispatchers.IO) {
        client.newCall(
            Request.Builder().url(target).header("apikey", key).header("Authorization", "Bearer $key")
                .post(body.toString().toRequestBody(json)).build(),
        ).execute().use { it.code to it.body?.string().orEmpty() }
    }

    private fun messageOf(text: String, code: Int): String =
        runCatching { JSONObject(text) }.getOrNull()?.let { o ->
            listOf("msg", "error_description", "message", "error").map(o::optString).firstOrNull { it.isNotBlank() }
        }?.takeIf { it.isNotBlank() } ?: text.take(200).ifBlank { "HTTP $code" }

    private fun parseSessionOrNull(text: String): Session? = runCatching {
        val o = JSONObject(text)
        Session(
            o.getString("access_token"), o.optString("refresh_token").takeIf { it.isNotBlank() },
            o.optJSONObject("user")?.optString("id").orEmpty(), o.optJSONObject("user")?.optString("email").orEmpty(),
            System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000,
            o.optString("provider_token").takeIf { it.isNotBlank() },
        )
    }.getOrNull()

    private fun encodeSession(s: Session) = JSONObject().put("access_token", s.access).put("refresh_token", s.refresh)
        .put("expires_at", s.expiresAt).put("provider_token", s.providerToken)
        .put("user", JSONObject().put("id", s.userId).put("email", s.email)).toString()

    private fun decodeSession(text: String) = JSONObject(text).let {
        Session(it.getString("access_token"), it.optString("refresh_token").takeIf { v -> v.isNotBlank() },
            it.optJSONObject("user")?.optString("id").orEmpty(), it.optJSONObject("user")?.optString("email").orEmpty(),
            it.optLong("expires_at"), it.optString("provider_token").takeIf { v -> v.isNotBlank() })
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}

/** The `k=v&k=v` after the `#` (or `?`) of an OAuth redirect, read without android.net.Uri so the desktop can use it too. */
internal object UriQuery {
    fun of(answer: String): Map<String, String> {
        val body = when {
            '#' in answer -> answer.substringAfter('#')
            '?' in answer -> answer.substringAfter('?')
            else -> answer
        }
        return body.split('&').mapNotNull { p ->
            val i = p.indexOf('=')
            if (i <= 0) null else URLDecoder.decode(p.substring(0, i), "UTF-8") to URLDecoder.decode(p.substring(i + 1), "UTF-8")
        }.toMap()
    }
}
