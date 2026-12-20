package com.energiegemeinschaft.viewer.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.energiegemeinschaft.viewer.data.Aggregation
import com.energiegemeinschaft.viewer.data.Analysis
import com.energiegemeinschaft.viewer.data.DataHealth
import com.energiegemeinschaft.viewer.data.DayProfile
import com.energiegemeinschaft.viewer.data.Insights
import com.energiegemeinschaft.viewer.data.MonthStat
import com.energiegemeinschaft.viewer.data.TimeWindow
import com.energiegemeinschaft.viewer.data.VIENNA
import java.time.LocalDate
import com.energiegemeinschaft.viewer.data.Csv
import com.energiegemeinschaft.viewer.data.Direction
import com.energiegemeinschaft.viewer.data.Member
import com.energiegemeinschaft.viewer.data.Period
import com.energiegemeinschaft.viewer.data.PeriodKind
import com.energiegemeinschaft.viewer.data.PortalAuth
import com.energiegemeinschaft.viewer.data.PortalException
import com.energiegemeinschaft.viewer.data.Repository
import com.energiegemeinschaft.viewer.data.Transaction
import com.energiegemeinschaft.viewer.widget.WidgetUpdater
import kotlinx.coroutines.Job
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Failed(val message: String, val authProblem: Boolean = false) : Load<Nothing>
}

enum class SetupStep { EMAIL, LINK_SENT, TOKEN }

data class SetupState(
    val step: SetupStep = SetupStep.EMAIL,
    val email: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val members: List<Member> = emptyList(),
)

data class UiState(
    val configured: Boolean,
    val memberLabel: String? = null,
    val isDemo: Boolean = false,
    val setup: SetupState = SetupState(),
    val period: Period = Period.yesterday(),
    val direction: Direction = Direction.CONSUMPTION,
    val analysis: Load<Analysis> = Load.Loading,
    val transactions: Load<List<Transaction>> = Load.Loading,
    val message: String? = null,
    val widgetSide: com.energiegemeinschaft.viewer.data.WidgetSide = com.energiegemeinschaft.viewer.data.WidgetSide.AUTO,
    /** Null until the Auswertung tab is opened. */
    val insights: Load<InsightsData>? = null,
    val supplierCt: Double? = null,
    val feedInCt: Double? = null,
    val notifications: Boolean = false,
    val region: com.energiegemeinschaft.viewer.data.Region = com.energiegemeinschaft.viewer.data.Region.CENTRE,
    val updateCheck: Boolean = true,
    /** A newer version on GitHub that the user has not dismissed. */
    val update: UpdateUi? = null,
    /** Open months not yet invoiced; null/failed hides the card. */
    val pending: Load<com.energiegemeinschaft.viewer.data.PendingInvoices>? = null,
    /** Loaded with the Auswertung tab; failed hides the card. */
    val powerPeaks: Load<List<com.energiegemeinschaft.viewer.data.PowerPeaks>>? = null,
    val partFactors: Load<List<com.energiegemeinschaft.viewer.data.PartFactorHistory>>? = null,
)

data class UpdateUi(
    val release: com.energiegemeinschaft.viewer.update.Release,
    val downloading: Boolean = false,
    /** 0..1, or negative while the size is unknown. */
    val progress: Float = 0f,
    val error: String? = null,
)

data class InsightsData(
    val profile: DayProfile,
    val window: TimeWindow?,
    val months: List<MonthStat>,
    val health: DataHealth,
    val hasGeneration: Boolean,
    /** Finest data available (quarter-hour or hourly), last 4 weeks. */
    val fine: Analysis,
    /** 15 or 60. */
    val slotMinutes: Int,
)

private const val UPDATE_INTERVAL_MS = 12 * 60 * 60 * 1000L

/**
 * Like [runCatching], but lets [CancellationException] through: a load that was cancelled
 * (refresh, logout) must end quietly instead of showing "Job was cancelled" as an error.
 */
internal inline fun <T> attempt(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repository(app)
    private val _state = MutableStateFlow(UiState(configured = repo.isConfigured))
    val state: StateFlow<UiState> = _state
    private var analysisJob: Job? = null
    private var transactionsJob: Job? = null
    private var insightsJob: Job? = null
    private var pendingToken: String? = null
    private val auth = PortalAuth()

    private val widgetStore = com.energiegemeinschaft.viewer.widget.WidgetStore(app)

    init {
        _state.update {
            it.copy(
                widgetSide = widgetStore.side,
                supplierCt = repo.settings.supplierCt,
                feedInCt = repo.settings.feedInCt,
                notifications = repo.settings.notifications,
                region = repo.settings.region,
                updateCheck = repo.settings.updateCheck,
            )
        }
        if (repo.isConfigured) onConfigured()
        showCachedUpdate()
        if (repo.settings.updateCheck && System.currentTimeMillis() - repo.settings.lastUpdateCheck > UPDATE_INTERVAL_MS) {
            checkForUpdate(manual = false)
        }
    }

    // ---- App updates -------------------------------------------------------

    private fun showCachedUpdate() {
        val r = com.energiegemeinschaft.viewer.update.Release.fromJson(repo.settings.latestRelease)
        val show = r != null && com.energiegemeinschaft.viewer.update.Updater.isNewer(r.version) &&
            repo.settings.updateDismissed != r.version
        _state.update { s -> s.copy(update = if (show) s.update?.takeIf { it.release == r } ?: UpdateUi(r!!) else null) }
    }

    fun checkForUpdate(manual: Boolean = true) {
        viewModelScope.launch {
            val r = attempt { com.energiegemeinschaft.viewer.update.Updater.latest() }
            r.onSuccess { release ->
                repo.settings.lastUpdateCheck = System.currentTimeMillis()
                repo.settings.latestRelease = release?.toJson()
                if (manual) repo.settings.updateDismissed = null
                showCachedUpdate()
                if (manual && _state.value.update == null) toast("Du hast die neueste Version (${com.energiegemeinschaft.viewer.BuildConfig.VERSION_NAME}).")
            }.onFailure { if (manual) toast("Prüfen auf Updates fehlgeschlagen: ${it.userMessage()}") }
        }
    }

    fun setUpdateCheck(on: Boolean) {
        repo.settings.updateCheck = on
        _state.update { it.copy(updateCheck = on, update = if (on) it.update else null) }
        if (on) checkForUpdate(manual = false)
    }

    fun dismissUpdate() {
        val u = _state.value.update ?: return
        repo.settings.updateDismissed = u.release.version
        _state.update { it.copy(update = null) }
    }

    fun installUpdate() {
        val u = _state.value.update ?: return
        if (u.downloading) return
        val app = getApplication<Application>()
        fun set(f: (UpdateUi) -> UpdateUi) = _state.update { s -> s.copy(update = s.update?.let(f)) }
        set { it.copy(downloading = true, progress = 0f, error = null) }
        viewModelScope.launch {
            try {
                val file = com.energiegemeinschaft.viewer.update.Updater.download(app, u.release) { p -> set { it.copy(progress = p) } }
                val problem = com.energiegemeinschaft.viewer.update.Updater.verify(app, file)
                if (problem != null) {
                    file.delete()
                    set { it.copy(downloading = false, error = problem) }
                } else {
                    set { it.copy(downloading = false) }
                    com.energiegemeinschaft.viewer.update.Updater.install(app, file)
                }
            } catch (e: Exception) {
                set { it.copy(downloading = false, error = "Download fehlgeschlagen: ${e.userMessage()}") }
            }
        }
    }

    fun setWidgetSide(side: com.energiegemeinschaft.viewer.data.WidgetSide) {
        widgetStore.side = side
        _state.update { it.copy(widgetSide = side) }
        viewModelScope.launch {
            com.energiegemeinschaft.viewer.widget.EnergyWidget.refresh(getApplication())
        }
    }

    // ---- Setup -------------------------------------------------------------

    fun submitToken(raw: String) {
        val token = raw.trim().removePrefix("Bearer ").trim()
        if (token.isEmpty()) return
        _state.update { it.copy(setup = it.setup.copy(busy = true, error = null)) }
        viewModelScope.launch {
            try {
                val members = repo.members(token)
                when (members.size) {
                    0 -> fail("Für diesen Token ist kein Mitglied hinterlegt")
                    1 -> connect(token, members.single())
                    else -> {
                        pendingToken = token
                        _state.update { it.copy(setup = it.setup.copy(busy = false, members = members)) }
                    }
                }
            } catch (e: Exception) {
                fail(e.userMessage())
            }
        }
    }

    fun setSetupStep(step: SetupStep) =
        _state.update { it.copy(setup = it.setup.copy(step = step, error = null, busy = false)) }

    /** Step 1 of the e-mail login: the portal mails a login link. */
    fun sendLoginLink(email: String) {
        val mail = email.trim()
        if (!Regex("""[^@\s]+@[^@\s]+\.[^@\s]+""").matches(mail)) {
            fail("Bitte eine gültige E-Mail-Adresse eingeben")
            return
        }
        _state.update { it.copy(setup = it.setup.copy(email = mail, busy = true, error = null)) }
        viewModelScope.launch {
            try {
                auth.sendLink(mail)
                _state.update { it.copy(setup = it.setup.copy(step = SetupStep.LINK_SENT, busy = false)) }
            } catch (e: Exception) {
                fail(e.userMessage())
            }
        }
    }

    /**
     * Step 2: a login link arrived (opened from the mail, shared, or pasted).
     * Returns false if [text] contains no login link.
     */
    fun loginWithLink(text: String?): Boolean {
        val loginToken = PortalAuth.extractLoginToken(text) ?: return false
        startLogin(loginToken)
        return true
    }

    /**
     * A link the user shared or chose explicitly: like [loginWithLink], but also follows
     * redirects (click tracking in the mail) and says why nothing happened.
     */
    fun loginWithSharedLink(text: String?) {
        if (loginWithLink(text)) return
        val url = PortalAuth.firstUrl(text)
        if (url == null || url.contains("eg-austria.at", ignoreCase = true)) {
            showNoLink(text); return
        }
        _state.update { it.copy(setup = it.setup.copy(busy = true, error = null)) }
        viewModelScope.launch {
            val token = attempt { auth.resolveLoginToken(url) }.getOrNull()
            _state.update { it.copy(setup = it.setup.copy(busy = false)) }
            if (token != null) startLogin(token) else showNoLink(text)
        }
    }

    private fun showNoLink(text: String?) {
        if (_state.value.configured) { toast("Kein Anmeldelink erkannt"); return }
        val got = PortalAuth.describe(text)
        fail("Kein Anmeldelink erkannt" + (got?.let { " (erhalten: $it)" } ?: "") +
            ". Bitte den Link direkt aus der E-Mail teilen oder kopieren, nicht die Seite, die sich danach im Browser öffnet.")
    }

    private fun startLogin(loginToken: String) {
        val s = _state.value
        if (s.setup.busy && !s.configured) return
        if (s.configured) {
            if (!s.isDemo) { toast("Du bist bereits angemeldet. Zum Wechseln zuerst abmelden."); return }
            logout()   // leave demo mode, log in for real
        }
        _state.update { it.copy(setup = it.setup.copy(busy = true, error = null, step = SetupStep.LINK_SENT)) }
        viewModelScope.launch {
            var session: String? = null
            try {
                session = auth.startSession(loginToken)
                val name = "EG Austria inoffiziell (${android.os.Build.MODEL})"
                val token = auth.createApiToken(session, name)
                submitToken(token)
            } catch (e: Exception) {
                _state.update { it.copy(setup = it.setup.copy(step = SetupStep.LINK_SENT)) }
                fail(e.message?.takeIf { e is PortalAuth.LinkInvalid } ?: e.userMessage())
            } finally {
                session?.let { auth.endSession(it) }
            }
        }
    }

    fun chooseMember(member: Member) {
        val token = pendingToken ?: return
        _state.update { it.copy(setup = it.setup.copy(busy = true, error = null)) }
        viewModelScope.launch { connect(token, member) }
    }

    fun startDemo() {
        repo.startDemo()
        onConfigured()
    }

    private suspend fun connect(token: String, member: Member) {
        try {
            repo.connect(token, member)
            pendingToken = null
            onConfigured()
        } catch (e: Exception) {
            fail(e.userMessage())
        }
    }

    private fun fail(msg: String) = _state.update { it.copy(setup = it.setup.copy(busy = false, error = msg)) }

    private fun onConfigured() {
        _state.update {
            it.copy(
                configured = true,
                memberLabel = repo.settings.memberLabel,
                isDemo = repo.isDemo,
                setup = SetupState(),
            )
        }
        loadAnalysis()
        loadTransactions()
        WidgetUpdater.schedule(getApplication())
    }

    fun logout() {
        // Loads still running for the old login must not write into the new state.
        analysisJob?.cancel(); transactionsJob?.cancel(); insightsJob?.cancel()
        repo.logout()
        WidgetUpdater.cancel(getApplication())
        _state.update {
            UiState(configured = false, widgetSide = it.widgetSide, supplierCt = it.supplierCt,
                feedInCt = it.feedInCt, notifications = it.notifications, region = it.region,
                updateCheck = it.updateCheck, update = it.update)
        }
    }

    // ---- Data --------------------------------------------------------------

    fun setPeriodKind(kind: PeriodKind) = setPeriod(Period(kind, _state.value.period.anchor))

    fun shiftPeriod(steps: Long) {
        val next = _state.value.period.shift(steps)
        if (!next.isInFuture()) setPeriod(next)
    }

    fun setDirection(d: Direction) = _state.update { it.copy(direction = d) }

    private fun setPeriod(p: Period) {
        _state.update { it.copy(period = p) }
        loadAnalysis()
    }

    fun refresh() {
        loadAnalysis()
        loadTransactions()
        if (_state.value.insights != null) loadInsights(force = true)
    }

    // ---- Auswertung ----------------------------------------------------------

    /** Loads hourly (4 weeks), monthly (2 years) and daily (60 days) data once. */
    fun loadInsights(force: Boolean = false) {
        val current = _state.value.insights
        if (!force && (current is Load.Ok || current is Load.Loading)) return
        insightsJob?.cancel()
        _state.update { it.copy(insights = Load.Loading) }
        insightsJob = viewModelScope.launch {
            val result = attempt {
                val src = repo.source()
                val today = LocalDate.now(VIENNA)
                // Quarter hours where the portal has them (exact night boundaries), else hours.
                val hourly = attempt { src.range(today.minusDays(28), today, Aggregation.FIFTEEN_MINUTES) }
                    .getOrNull()?.takeIf { q -> (q.consumption + q.generation).any { (it.total ?: 0.0) > 0.0 } }
                    ?: src.range(today.minusDays(28), today, Aggregation.HOUR)
                val monthly = src.range(today.withDayOfMonth(1).minusMonths(23), today, Aggregation.MONTH)
                val daily = src.range(today.minusDays(60), today, Aggregation.DAY)
                val profile = Insights.profile(hourly)
                InsightsData(
                    profile = profile,
                    window = Insights.bestWindow(profile.consumption),
                    months = Insights.months(monthly),
                    health = Insights.health(daily, today),
                    hasGeneration = monthly.hasGeneration,
                    fine = hourly,
                    slotMinutes = Insights.slotMinutes(hourly.generation + hourly.consumption),
                )
            }
            _state.update { it.copy(insights = result.toLoad()) }
            // Smaller extras one after another, so the portal sees at most one request at a time.
            _state.update { it.copy(powerPeaks = Load.Loading) }
            val peaks = attempt { repo.source().powerPeaks() }
            _state.update { it.copy(powerPeaks = peaks.toLoad()) }
            _state.update { it.copy(partFactors = Load.Loading) }
            val factors = attempt { repo.source().partFactors() }
            _state.update { it.copy(partFactors = factors.toLoad()) }
        }
    }

    fun setPrices(supplierCt: Double?, feedInCt: Double?) {
        repo.settings.supplierCt = supplierCt
        repo.settings.feedInCt = feedInCt
        _state.update { it.copy(supplierCt = supplierCt, feedInCt = feedInCt) }
    }

    fun setRegion(region: com.energiegemeinschaft.viewer.data.Region) {
        repo.settings.region = region
        _state.update { it.copy(region = region) }
    }

    fun setNotifications(on: Boolean) {
        repo.settings.notifications = on
        _state.update { it.copy(notifications = on) }
        if (on) WidgetUpdater.schedule(getApplication())
    }

    private fun loadAnalysis() {
        analysisJob?.cancel()
        val period = _state.value.period
        _state.update { it.copy(analysis = Load.Loading) }
        analysisJob = viewModelScope.launch {
            val result = attempt { repo.source().analysis(period) }
            _state.update { s ->
                if (s.period != period) s else s.copy(analysis = result.toLoad())
            }
        }
    }

    private fun loadTransactions() {
        transactionsJob?.cancel()
        _state.update { it.copy(transactions = Load.Loading) }
        transactionsJob = viewModelScope.launch {
            val result = attempt { repo.source().transactions() }
            _state.update { it.copy(transactions = result.toLoad()) }
            val pending = attempt { repo.source().pendingInvoices() }
            _state.update { it.copy(pending = pending.toLoad()) }
        }
    }

    // ---- CSV export --------------------------------------------------------

    fun csvFileName(kind: ExportKind): String {
        val p = _state.value.period
        return when (kind) {
            ExportKind.ANALYSIS -> "energie_${p.start}_${p.end}.csv"
            ExportKind.TRANSACTIONS -> "abrechnung.csv"
        }
    }

    fun writeCsv(kind: ExportKind, uri: Uri) {
        val s = _state.value
        val text = when (kind) {
            ExportKind.ANALYSIS -> (s.analysis as? Load.Ok)?.value?.let(Csv::analysis)
            ExportKind.TRANSACTIONS -> (s.transactions as? Load.Ok)?.value?.let(Csv::transactions)
        } ?: return toast("Noch keine Daten geladen")
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri)!!.use {
                        // BOM so Excel detects UTF-8 (umlauts in headers).
                        it.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                        it.write(text.toByteArray())
                    }
                }.isSuccess
            }
            toast(if (ok) "CSV gespeichert" else "Speichern fehlgeschlagen")
        }
    }

    fun toast(msg: String?) = _state.update { it.copy(message = msg) }

    private fun <T> Result<T>.toLoad(): Load<T> = fold(
        onSuccess = { Load.Ok(it) },
        onFailure = { Load.Failed(it.userMessage(), it is PortalException.Unauthorized) },
    )
}

enum class ExportKind { ANALYSIS, TRANSACTIONS }

fun Throwable.userMessage(): String = when (this) {
    is PortalException -> message ?: "Portal-Fehler"
    is com.energiegemeinschaft.viewer.data.ApiChangedException ->
        "Die Portal-Antwort hat sich geändert (${message}). Bitte App aktualisieren."
    is org.json.JSONException -> "Unerwartetes Datenformat vom Portal"
    else -> message ?: javaClass.simpleName
}
