package com.utako.app.data.supabase

import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val username: String? = null,
    val bannerUrl: String? = null,
)

data class GoogleProfile(val email: String, val name: String?, val avatarUrl: String?, val username: String? = null, val bannerUrl: String? = null)

class AuthError(message: String) : Exception(message)

/**
 * Supabase's REST API over OkHttp, so neither app needs its SDK. Google sign-in, token refresh, table reads and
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
    private var saved = runCatching { JSONObject(store.read().orEmpty()) }.getOrDefault(JSONObject())
    @Volatile private var session: Session? = runCatching { decodeSession(saved.toString()) }.getOrNull()
    private val _userId = MutableStateFlow(session?.userId)
    val userIdFlow: StateFlow<String?> = _userId
    private var authGeneration = 0L
    private val _authMessage = MutableStateFlow<String?>(null)
    val authMessage: StateFlow<String?> = _authMessage

    val configured: Boolean get() = url.isNotBlank() && key.isNotBlank()
    val signedIn: Boolean get() = session != null
    val email: String? get() = session?.email
    val userId: String? get() = session?.userId
    val providerToken: String? get() = session?.providerToken
    val profile: GoogleProfile? get() = session?.let { GoogleProfile(it.email, it.displayName, it.avatarUrl, it.username, it.bannerUrl) }

    @Synchronized private fun persist(value: JSONObject) {
        val text = value.takeIf { it.length() > 0 }?.toString()
        store.write(text)
        check(store.read() == text) { "Couldn't save account sign-in on this device" }
        saved = value
    }

    @Synchronized private fun keep(s: Session?) {
        val value = s?.let { JSONObject(encodeSession(it)) } ?: JSONObject()
        saved.optJSONObject("pending_oauth")?.let { value.put("pending_oauth", it) }
        persist(value)
        session = s
        _userId.value = s?.userId
    }

    @Synchronized fun signOut() {
        persist(JSONObject())
        session = null
        _userId.value = null
        authGeneration++
        _authMessage.value = null
    }

    /** Supabase owns Google's OAuth state. Our state travels in redirect_to, bound to this device's PKCE verifier. */
    @Synchronized fun oauthUrl(
        provider: String, redirect: String, scopes: String? = "openid email profile ${com.utako.app.data.youtube.YouTubeAccount.SCOPE}",
        loginHint: String? = null,
    ): String {
        check(configured) { "Account sign-in isn't configured for this build" }
        require(provider == "google") { "Only Google sign-in is supported" }
        val email = loginHint?.trim()
        require(email == null || (email.length in 3..254 && email.none { it.isWhitespace() || it.isISOControl() }))
        val target = URI(redirect)
        require(!target.isOpaque && target.scheme != null && target.rawQuery == null && target.rawFragment == null && target.rawUserInfo == null)
        val encoder = Base64.getUrlEncoder().withoutPadding()
        fun randomCode() = encoder.encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
        val state = randomCode()
        val verifier = randomCode()
        val challenge = encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        val pending = JSONObject().put("state", state).put("verifier", verifier).put("redirect", redirect)
            .put("created_at", System.currentTimeMillis()).put("email", email)
        persist(JSONObject(saved.toString()).put("pending_oauth", pending))
        authGeneration++
        _authMessage.value = null
        return buildString {
            append("$url/auth/v1/authorize?provider=google&redirect_to=").append(enc("$redirect?state=$state"))
            append("&code_challenge=").append(enc(challenge)).append("&code_challenge_method=s256")
            if (email != null) append("&login_hint=").append(enc(email))
            if (!scopes.isNullOrBlank()) append("&scopes=").append(enc(scopes))
            if (scopes?.split(' ')?.contains(com.utako.app.data.youtube.YouTubeAccount.SCOPE) == true) append("&prompt=consent")
        }
    }

    /** One matching callback consumes the persisted attempt, including provider errors; tokens in fragments never count. */
    suspend fun finishOAuth(answer: String): Boolean = mutex.withLock {
        val (authCode, pendingLogin, generation) = synchronized(this) {
            val pending = saved.optJSONObject("pending_oauth") ?: return@withLock false
            val uri = runCatching { URI(answer) }.getOrNull() ?: return@withLock false
            if (answer.length > 8192 || answer.substringBefore('?').substringBefore('#') != pending.optString("redirect")) return@withLock false
            val params = runCatching {
                fun parse(raw: String?): Map<String, String> = if (raw.isNullOrEmpty()) emptyMap() else {
                    raw.split('&').associate { part ->
                        require('=' in part)
                        URLDecoder.decode(part.substringBefore('='), "UTF-8") to URLDecoder.decode(part.substringAfter('='), "UTF-8")
                    }.also { require(it.size == raw.split('&').size) }
                }
                val query = parse(uri.rawQuery)
                val fragment = parse(uri.rawFragment)
                require(fragment.isEmpty() || fragment.containsKey("error") || fragment.containsKey("error_description"))
                require(query.keys.intersect(fragment.keys).isEmpty())
                (query + fragment).also {
                    require(!it.containsKey("access_token") && !it.containsKey("refresh_token"))
                    require(uri.rawFragment == null || !it.containsKey("code"))
                }
            }.getOrNull() ?: return@withLock false
            if (params["state"] != pending.optString("state").takeIf { it.isNotBlank() }) return@withLock false
            persist(JSONObject(saved.toString()).apply { remove("pending_oauth") })
            val age = System.currentTimeMillis() - pending.optLong("created_at")
            if (age !in 0..600_000) {
                _authMessage.value = "Google sign-in expired. Please try again."
                return@withLock false
            }
            if (params.containsKey("error") || params.containsKey("error_description")) {
                _authMessage.value = "Google sign-in was cancelled or refused. Please try again."
                return@withLock false
            }
            val code = params["code"]?.takeIf { it.isNotBlank() } ?: run {
                _authMessage.value = "Google sign-in returned no code. Please try again."
                return@withLock false
            }
            Triple(code, pending, authGeneration)
        }
        val success = runCatching {
            val (code, text) = postJson("$url/auth/v1/token?grant_type=pkce", JSONObject()
                .put("auth_code", authCode).put("code_verifier", pendingLogin.getString("verifier")))
            if (code !in 200..299) throw AuthError("Google sign-in failed. Please try again.")
            parseSessionOrNull(text)?.takeIf { it.access.isNotBlank() && it.userId.isNotBlank() }
                ?: throw AuthError("Google sign-in returned an invalid session. Please try again.")
        }.getOrElse { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            synchronized(this) {
                if (authGeneration == generation) _authMessage.value = "Google sign-in failed. Please try again."
            }
            return@withLock false
        }
        synchronized(this) {
            if (authGeneration != generation) return@withLock false
            // Google can still let the user pick a different account despite login_hint.
            if (pendingLogin.has("email") && !success.email.equals(pendingLogin.getString("email"), ignoreCase = true)) {
                _authMessage.value = "Google returned a different account. Enter the primary email of the account you choose."
                return@withLock false
            }
            keep(success)
            _authMessage.value = null
        }
        true
    }

    /** A live access token, refreshed when it is about to run out. Null when the user has to sign in again. */
    suspend fun accessToken(): String? = mutex.withLock {
        val s = session ?: return@withLock null
        if (System.currentTimeMillis() < s.expiresAt - 60_000) return@withLock s.access
        val generation = synchronized(this) { authGeneration }
        val refresh = s.refresh ?: run {
            synchronized(this) { if (session === s && authGeneration == generation) keep(null) }
            return@withLock null
        }
        val response = try {
            postJson("$url/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { return@withLock s.access }
        synchronized(this) {
            if (session !== s || authGeneration != generation) return@withLock null
            val (code, text) = response
            if (code !in 200..299) { log("session ended: $code"); keep(null); return@withLock null }
            val renewed = parseSessionOrNull(text)?.takeIf { it.userId == s.userId } ?: return@withLock null
            renewed.copy(providerToken = s.providerToken, displayName = renewed.displayName ?: s.displayName,
                avatarUrl = renewed.avatarUrl ?: s.avatarUrl, bannerUrl = renewed.bannerUrl ?: s.bannerUrl).also(::keep).access
        }
    }

    suspend fun get(path: String): String = get(path, userId ?: throw AuthError("Sign in first"))
    suspend fun insert(path: String, body: Any): String = insert(path, body, userId ?: throw AuthError("Sign in first"))
    suspend fun patch(path: String, body: Any): String = patch(path, body, userId ?: throw AuthError("Sign in first"))
    suspend fun delete(path: String): String = delete(path, userId ?: throw AuthError("Sign in first"))

    /** Calls a Postgres function guarded by RLS/auth (used by the Utako social backend). */
    suspend fun socialRpc(name: String, args: JSONObject = JSONObject()): String = insert("rpc/$name", args)

    /** Change the signed-in user's display name, username and banner in Supabase auth. Null keeps the current value. */
    suspend fun updateProfile(name: String?, username: String?, bannerUrl: String? = null): String = mutex.withLock {
        session ?: throw AuthError("Sign in first")
        val token = accessToken() ?: throw AuthError("Sign in first")
        val body = JSONObject().put("data", JSONObject().apply {
            name?.let { put("full_name", it) }
            username?.let { put("user_name", it) }
            bannerUrl?.let { put("banner_url", it) }
        })
        val (code, text) = withContext(Dispatchers.IO) {
            client.newCall(
                Request.Builder().url("$url/auth/v1/user").header("apikey", key).header("Authorization", "Bearer $token")
                    .put(body.toString().toRequestBody(json)).build(),
            ).execute().use { it.code to it.body?.string().orEmpty() }
        }
        if (code !in 200..299) throw AuthError(messageOf(text, code))
        val user = JSONObject(text).optJSONObject("user")
        if (user != null) synchronized(this) {
            session = session!!.copy(
                displayName = profileName(user) ?: session!!.displayName,
                avatarUrl = profileAvatar(user) ?: session!!.avatarUrl,
                username = profileUsername(user) ?: session!!.username,
                bannerUrl = profileBanner(user) ?: session!!.bannerUrl,
            ).also(::keep)
        }
        text
    }

    /** Uploads a profile image (avatars/banners bucket) and returns its public URL. */
    suspend fun uploadImage(bucket: String, bytes: ByteArray, contentType: String = "image/jpeg"): String = mutex.withLock {
        session ?: throw AuthError("Sign in first")
        val token = accessToken() ?: throw AuthError("Sign in first")
        val uid = session!!.userId
        val ext = if (contentType.contains("png")) "png" else "jpg"
        val path = "$uid/${System.currentTimeMillis()}.$ext"
        val (code, text) = withContext(Dispatchers.IO) {
            client.newCall(
                Request.Builder().url("$url/storage/v1/object/$bucket/$path")
                    .header("apikey", key).header("Authorization", "Bearer $token").header("Content-Type", contentType)
                    .header("x-upsert", "true").header("Cache-Control", "3600")
                    .put(bytes.toRequestBody(contentType.toMediaType())).build(),
            ).execute().use { it.code to it.body?.string().orEmpty() }
        }
        if (code !in 200..299) throw AuthError(messageOf(text, code))
        val publicUrl = "$url/storage/v1/object/public/$bucket/$path"
        val field = when (bucket) { "avatars" -> "avatar_url"; "banners" -> "banner_url"; else -> "avatar_url" }
        val body = JSONObject().put("data", JSONObject().put(field, publicUrl))
        val (c2, t2) = withContext(Dispatchers.IO) {
            client.newCall(
                Request.Builder().url("$url/auth/v1/user").header("apikey", key).header("Authorization", "Bearer $token")
                    .put(body.toString().toRequestBody(json)).build(),
            ).execute().use { it.code to it.body?.string().orEmpty() }
        }
        if (c2 !in 200..299) throw AuthError(messageOf(t2, c2))
        @Suppress("UNCHECKED_CAST")
        synchronized(this) {
            session = session!!.let { s ->
                when (bucket) {
                    "avatars" -> s.copy(avatarUrl = publicUrl)
                    "banners" -> s.copy(bannerUrl = publicUrl)
                    else -> s
                }
            }.also(::keep)
        }
        publicUrl
    }

    /** Delete the signed-in user's account through Supabase auth. The caller signs out afterwards. */
    suspend fun deleteAccount(): String = mutex.withLock {
        session ?: throw AuthError("Sign in first")
        val token = accessToken() ?: throw AuthError("Sign in first")
        val (code, text) = withContext(Dispatchers.IO) {
            client.newCall(
                Request.Builder().url("$url/auth/v1/user").header("apikey", key).header("Authorization", "Bearer $token").delete().build(),
            ).execute().use { it.code to it.body?.string().orEmpty() }
        }
        if (code !in 200..299) throw AuthError(messageOf(text, code))
        keep(null)
        text
    }
    suspend fun get(path: String, expectedUserId: String): String = call("GET", path, null, null, expectedUserId)
    suspend fun insert(path: String, body: Any, expectedUserId: String): String = call("POST", path, body, "return=representation,resolution=merge-duplicates", expectedUserId)
    suspend fun patch(path: String, body: Any, expectedUserId: String): String = call("PATCH", path, body, "return=minimal", expectedUserId)
    suspend fun delete(path: String, expectedUserId: String): String = call("DELETE", path, null, "return=minimal", expectedUserId)

    private suspend fun call(method: String, path: String, body: Any?, prefer: String?, expectedUserId: String): String = withContext(Dispatchers.IO) {
        require(!path.startsWith("http") && !path.startsWith("/")) { "Expected relative account API path" }
        if (userId != expectedUserId) throw AuthError("Account changed")
        val token = accessToken() ?: throw AuthError("Sign in first")
        synchronized(this@Supabase) {
            if (session?.userId != expectedUserId || session?.access != token) throw AuthError("Account changed")
        }
        val builder = Request.Builder().url("$url/rest/v1/$path")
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
            if (userId != expectedUserId) throw AuthError("Account changed")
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
            profileName(o.optJSONObject("user")), profileAvatar(o.optJSONObject("user")),
            profileUsername(o.optJSONObject("user")), profileBanner(o.optJSONObject("user")),
        )
    }.getOrNull()

    private fun encodeSession(s: Session) = JSONObject().put("access_token", s.access).put("refresh_token", s.refresh)
        .put("expires_at", s.expiresAt).put("provider_token", s.providerToken)
        .put("user", JSONObject().put("id", s.userId).put("email", s.email)
            .put("user_metadata", JSONObject().put("full_name", s.displayName).put("avatar_url", s.avatarUrl).put("user_name", s.username).put("banner_url", s.bannerUrl))).toString()

    private fun decodeSession(text: String) = JSONObject(text).let {
        Session(it.getString("access_token"), it.optString("refresh_token").takeIf { v -> v.isNotBlank() },
            it.optJSONObject("user")?.optString("id").orEmpty(), it.optJSONObject("user")?.optString("email").orEmpty(),
            it.optLong("expires_at"), it.optString("provider_token").takeIf { v -> v.isNotBlank() },
            profileName(it.optJSONObject("user")), profileAvatar(it.optJSONObject("user")),
            profileUsername(it.optJSONObject("user")), profileBanner(it.optJSONObject("user")))
    }

    private fun metadata(user: JSONObject?, vararg keys: String): String? = user?.optJSONObject("user_metadata")?.let { meta ->
        keys.firstNotNullOfOrNull { key -> meta.optString(key).takeIf { it.isNotBlank() && it != "null" } }
    }
    private fun profileBanner(user: JSONObject?) = metadata(user, "banner_url")?.takeIf {
        runCatching { URI(it).let { uri -> uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null } }.getOrDefault(false)
    }
    private fun profileName(user: JSONObject?) = metadata(user, "full_name", "name")
    private fun profileUsername(user: JSONObject?) = metadata(user, "user_name")
    private fun profileAvatar(user: JSONObject?) = metadata(user, "avatar_url", "picture")?.takeIf {
        runCatching { URI(it).let { uri -> uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null } }.getOrDefault(false)
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
