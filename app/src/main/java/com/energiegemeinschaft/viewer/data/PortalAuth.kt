package com.energiegemeinschaft.viewer.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * The portal's e-mail login, done natively:
 *
 * 1. [sendLink] – the portal mails a login link (`/login#t=…`, older mails `/login?token=…`; valid ~1 h).
 * 2. [startSession] – the link token is exchanged for the session cookie `portal.jwtToken`.
 * 3. [createApiToken] – with that session, a personal read token (`ecapi_…`, 1 year) is created.
 * 4. [endSession] – the short-lived browser session is closed again.
 *
 * Only the personal token is kept; the session cookie never leaves memory.
 */
class PortalAuth(private val baseUrl: String = PortalApi.BASE_URL) {

    class LinkInvalid : Exception("Der Anmeldelink ist abgelaufen oder ungültig. Bitte einen neuen Link anfordern.")

    suspend fun sendLink(email: String) {
        post("/v1/portal/portal-session/send-link", JSONObject().put("email", email.trim()))
    }

    suspend fun startSession(loginToken: String): String {
        val r = try {
            post("/v1/portal/portal-session/start", JSONObject().put("token", loginToken))
        } catch (e: PortalException) {
            if (e is PortalException.Unauthorized || e is PortalException.Forbidden || e is PortalException.Http) throw LinkInvalid()
            throw e
        }
        return r.cookies[COOKIE] ?: throw ApiChangedException("Kein Sitzungs-Cookie nach dem Login")
    }

    suspend fun createApiToken(sessionCookie: String, name: String): String {
        val r = post("/v1/portal/portal-session/token", JSONObject().put("name", name), sessionCookie)
        val token = runCatching { JSONObject(r.body).getString("token") }.getOrNull()
        if (token == null || !token.startsWith("ecapi_")) throw ApiChangedException("Kein Token in der Antwort")
        return token
    }

    suspend fun endSession(sessionCookie: String) {
        runCatching { post("/v1/portal/portal-session/end", null, sessionCookie) }
    }

    /**
     * For a shared link without token: follows redirects (e.g. click tracking of the mail service)
     * until a portal login link appears. Only http(s), no cookies, at most [MAX_HOPS] steps.
     */
    suspend fun resolveLoginToken(text: String?): String? = withContext(Dispatchers.IO) {
        var url = firstUrl(text) ?: return@withContext null
        repeat(MAX_HOPS) {
            extractLoginToken(url)?.let { return@withContext it }
            val u = runCatching { URL(url) }.getOrNull() ?: return@withContext null
            if (u.protocol != "https" && u.protocol != "http") return@withContext null
            val conn = (u.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", PortalApi.USER_AGENT)
            }
            try {
                val status = runCatching { conn.responseCode }.getOrNull() ?: return@withContext null
                val next = conn.getHeaderField("Location")
                if (status in 300..399 && !next.isNullOrBlank()) {
                    url = URL(u, next).toString()
                } else if (status in 200..299) {
                    // Some trackers answer with a page that forwards by meta refresh or script.
                    val body = conn.inputStream.use { String(it.readNBytesCompat(256 * 1024)) }
                    return@withContext extractLoginToken(body.replace("&amp;", "&"))
                } else {
                    return@withContext null
                }
            } finally {
                conn.disconnect()
            }
        }
        extractLoginToken(url)
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < max) {
            val n = read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private class Response(val body: String, val cookies: Map<String, String>)

    private suspend fun post(path: String, body: JSONObject?, sessionCookie: String? = null): Response =
        withContext(Dispatchers.IO) {
            val conn = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                doOutput = body != null
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", PortalApi.USER_AGENT)
                if (body != null) setRequestProperty("Content-Type", "application/json")
                if (sessionCookie != null) setRequestProperty("Cookie", "$COOKIE=$sessionCookie")
            }
            try {
                if (body != null) conn.outputStream.use { it.write(body.toString().toByteArray()) }
                val status = try {
                    conn.responseCode
                } catch (e: IOException) {
                    throw PortalException.Unavailable("Portal nicht erreichbar (${e.javaClass.simpleName})")
                }
                val text = (if (status < 400) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) {
                    val detail = Parser.errorDetail(text)
                    throw when (status) {
                        401 -> PortalException.Unauthorized(detail)
                        403 -> PortalException.Forbidden(detail)
                        429 -> PortalException.RateLimited()
                        502, 503, 504 -> PortalException.Unavailable(detail ?: "Portal vorübergehend nicht verfügbar")
                        else -> PortalException.Http(status, detail)
                    }
                }
                val cookies = conn.headerFields.entries
                    .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                    .flatMap { it.value }
                    .mapNotNull { parseCookie(it) }
                    .toMap()
                Response(text, cookies)
            } finally {
                conn.disconnect()
            }
        }

    companion object {
        const val COOKIE = "portal.jwtToken"
        private val PORTAL_LINK = Regex("""https?://portal\.eg-austria\.at/[^\s"'<>]*""", RegexOption.IGNORE_CASE)
        /** Current links: `/login#t=…` (token in the fragment, never sent to a server). */
        private val FRAGMENT_TOKEN = Regex("""#(?:[^#\s"'<>]*?&)?(?:t|token)=([^&#\s"'<>]+)""")
        /** Links mailed before that: `/login?token=…`. */
        private val TOKEN_PARAM = Regex("""[?&]token=([^&#\s"'<>]+)""")

        /**
         * Finds the login token in a pasted/shared link, also inside wrapped (URL-encoded) links.
         * Like the portal, it takes the fragment's `t` first, then the query's `token`, as they are:
         * no particular token format is assumed.
         */
        fun extractLoginToken(text: String?): String? {
            if (text.isNullOrBlank()) return null
            var t: String = text
            repeat(3) {
                for (m in PORTAL_LINK.findAll(t)) {
                    val raw = (FRAGMENT_TOKEN.find(m.value) ?: TOKEN_PARAM.find(m.value))
                        ?.groupValues?.get(1) ?: continue
                    val token = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw).trim()
                    if (token.length >= 16) return token
                }
                t = runCatching { URLDecoder.decode(t, "UTF-8") }.getOrDefault(t)
            }
            return null
        }

        private const val MAX_HOPS = 6
        private val URL_RE = Regex("""https?://[^\s<>"']+""")

        /** First web address in [text], or null. */
        fun firstUrl(text: String?): String? = text?.let { URL_RE.find(it)?.value?.trimEnd('.', ',', ')', ']') }

        /** Address without query and fragment, safe to show (no token). */
        fun describe(text: String?): String? = firstUrl(text)?.substringBefore('?')?.substringBefore('#')?.take(80)

        internal fun parseCookie(header: String): Pair<String, String>? {
            val first = header.substringBefore(';')
            val name = first.substringBefore('=').trim()
            val value = first.substringAfter('=', "").trim()
            return if (name.isNotEmpty() && value.isNotEmpty()) name to value else null
        }
    }
}
