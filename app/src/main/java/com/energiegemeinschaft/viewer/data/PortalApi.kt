package com.energiegemeinschaft.viewer.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate

sealed class PortalException(message: String) : Exception(message) {
    class Unauthorized(detail: String?) : PortalException("Token ungültig oder abgelaufen" + (detail?.let { " ($it)" } ?: ""))
    class Forbidden(detail: String?) : PortalException(detail ?: "Kein Zugriff")
    class RateLimited : PortalException("Zu viele Anfragen – bitte später erneut versuchen")
    class Unavailable(detail: String) : PortalException(detail)
    class Http(status: Int, detail: String?) : PortalException("HTTP $status" + (detail?.let { ": $it" } ?: ""))
}

/**
 * Read-only client for the member portal API.
 *
 * Authenticates with a personal API token (prefix `ecapi_`), sent as `Authorization: Bearer`.
 * Requests of one instance are spaced by [MIN_INTERVAL_MS] to stay gentle on the portal;
 * the app shares one instance per token (see Repository).
 */
class PortalApi(
    val token: String,
    private val baseUrl: String = BASE_URL,
) {
    private val lock = Mutex()
    private var lastRequest = 0L

    suspend fun session(): Session = Parser.session(get("/v1/portal/portal-session"))

    suspend fun locations(member: String): List<Location> =
        Parser.locations(get("/v1/portal/member/${member.checkId()}/metering-point"))

    suspend fun analysis(
        selection: Selection,
        aggregation: Aggregation,
        start: LocalDate,
        end: LocalDate,
    ): Analysis {
        require(!end.isBefore(start)) { "Ende vor Beginn" }
        val query = buildList {
            add("aggregation" to aggregation.api)
            add("startDate" to start.toString())
            add("endDate" to end.toString())
            selection.communityIds.forEach { add("energyCommunityIds" to it.toString()) }
            selection.meteringPointIds.forEach { add("mpIds" to it.toString()) }
        }
        return Parser.analysis(get("/v1/portal/member/${selection.memberId.checkId()}/analysis-data", query))
    }

    suspend fun transactions(member: String): List<Transaction> =
        Parser.transactions(get("/v1/portal/member/${member.checkId()}/billing/transactions"))

    suspend fun pendingInvoices(member: String): PendingInvoices =
        Parser.pendingInvoices(get("/v1/portal/member/${member.checkId()}/billing/pending-invoices"))

    suspend fun powerPeaks(member: String): List<PowerPeaks> =
        Parser.powerPeaks(get("/v1/portal/member/${member.checkId()}/analysis-data/power-peaks-2026"))

    suspend fun partFactorChanges(member: String, meteringPointId: Int, communityId: Int): List<PartFactorChange> =
        Parser.partFactorChanges(
            get(
                "/v1/portal/member/${member.checkId()}/metering-point/$meteringPointId/part-factor-changes",
                listOf("energyCommunityId" to communityId.toString()),
            )
        )

    private suspend fun get(path: String, query: List<Pair<String, String>> = emptyList()): String =
        lock.withLock {
            val wait = lastRequest + MIN_INTERVAL_MS - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            try {
                withContext(Dispatchers.IO) { request(path, query) }
            } finally {
                lastRequest = System.currentTimeMillis()
            }
        }

    private fun request(path: String, query: List<Pair<String, String>>): String {
        val qs = query.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
        val url = URL(baseUrl + path + if (qs.isEmpty()) "" else "?$qs")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            val status = try {
                conn.responseCode
            } catch (e: IOException) {
                throw PortalException.Unavailable("Portal nicht erreichbar (${e.javaClass.simpleName})")
            }
            val body = (if (status < 400) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }
            if (status in 200..299) {
                if (body.isNullOrBlank()) throw ApiChangedException("Leere Antwort")
                return body
            }
            val detail = Parser.errorDetail(body)
            throw when (status) {
                401 -> PortalException.Unauthorized(detail)
                403 -> PortalException.Forbidden(detail)
                429 -> PortalException.RateLimited()
                502, 503, 504 -> PortalException.Unavailable(detail ?: "Portal vorübergehend nicht verfügbar")
                else -> PortalException.Http(status, detail)
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun String.checkId(): String {
        require(matches(Regex("\\d{1,20}"))) { "Ungültige Mitglieds-ID" }
        return this
    }

    companion object {
        const val BASE_URL = "https://portal.eg-austria.at/api"
        val USER_AGENT = "eg-austria-android/${com.energiegemeinschaft.viewer.BuildConfig.VERSION_NAME} (inoffiziell, nur lesend)"
        private const val MIN_INTERVAL_MS = 1_000L
    }
}
