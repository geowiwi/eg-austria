package com.energiegemeinschaft.viewer.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.energiegemeinschaft.viewer.data.Aggregation
import com.energiegemeinschaft.viewer.data.Insights
import com.energiegemeinschaft.viewer.data.MonthSummary
import com.energiegemeinschaft.viewer.data.TimeWindow
import com.energiegemeinschaft.viewer.data.PortalException
import com.energiegemeinschaft.viewer.data.Repository
import com.energiegemeinschaft.viewer.data.VIENNA
import com.energiegemeinschaft.viewer.data.WidgetSide
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.TimeUnit

/** What the widget shows; persisted so the widget can render without network. */
data class WidgetSnapshot(val summary: MonthSummary?, val error: String?, val window: TimeWindow? = null)

class WidgetStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("widget", Context.MODE_PRIVATE)

    fun read(): WidgetSnapshot? {
        val raw = prefs.getString(KEY, null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val s = o.optJSONObject("summary")?.let {
                MonthSummary(
                    month = YearMonth.parse(it.getString("month")),
                    through = LocalDate.parse(it.getString("through")),
                    complete = it.getBoolean("complete"),
                    consumption = it.getDouble("consumption"),
                    fromCommunity = it.getDouble("fromCommunity"),
                    generation = it.getDouble("generation"),
                    toCommunity = it.getDouble("toCommunity"),
                    spendings = it.getDouble("spendings"),
                    earnings = it.getDouble("earnings"),
                    previousConsumptionShare = if (it.has("prevCons")) it.getDouble("prevCons") else null,
                    previousGenerationShare = if (it.has("prevGen")) it.getDouble("prevGen") else null,
                )
            }
            val w = o.optJSONObject("window")?.let { TimeWindow(it.getInt("from"), it.getInt("to"), it.getDouble("share")) }
            WidgetSnapshot(s, o.optString("error").ifEmpty { null }, w)
        }.getOrNull()
    }

    fun write(s: WidgetSnapshot) {
        val o = JSONObject()
        s.summary?.let { m ->
            o.put("summary", JSONObject().apply {
                put("month", m.month.toString())
                put("through", m.through.toString())
                put("complete", m.complete)
                put("consumption", m.consumption)
                put("fromCommunity", m.fromCommunity)
                put("generation", m.generation)
                put("toCommunity", m.toCommunity)
                put("spendings", m.spendings)
                put("earnings", m.earnings)
                m.previousConsumptionShare?.let { put("prevCons", it) }
                m.previousGenerationShare?.let { put("prevGen", it) }
            })
        }
        s.error?.let { o.put("error", it) }
        s.window?.let { o.put("window", JSONObject().put("from", it.from).put("to", it.to).put("share", it.share)) }
        prefs.edit().putString(KEY, o.toString()).apply()
    }

    /** Keeps the last good numbers and only adds a hint. */
    fun setError(msg: String?) = read().let { write(WidgetSnapshot(it?.summary, msg, it?.window)) }

    var side: WidgetSide
        get() = runCatching { WidgetSide.valueOf(prefs.getString(KEY_SIDE, null)!!) }.getOrDefault(WidgetSide.AUTO)
        set(value) = prefs.edit().putString(KEY_SIDE, value.name).apply()

    /** Clears the data but keeps the chosen side. */
    fun clear() = prefs.edit().remove(KEY).apply()

    private companion object {
        const val KEY = "snapshot"
        const val KEY_SIDE = "side"
    }
}

/** Loads "this month so far" for the widget. */
class WidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val repo = Repository(ctx)
        val store = WidgetStore(ctx)
        runCatching { Notifier.checkUpdate(ctx, repo.settings) }
        if (!repo.isConfigured) {
            store.clear()
            EnergyWidget.refresh(ctx)
            return Result.success()
        }
        return try {
            val source = repo.source()
            val today = LocalDate.now(VIENNA)
            val summary = MonthSummary.build(today) { a, b -> source.daily(a, b) }
            // Best time window from the last 4 weeks; optional, the widget works without it.
            val window = runCatching {
                Insights.bestWindow(Insights.profile(source.range(today.minusDays(28), today, Aggregation.HOUR)).consumption)
            }.getOrElse { store.read()?.window }
            store.write(WidgetSnapshot(summary, if (summary == null) "Noch keine Daten vom Netzbetreiber" else null, window))
            EnergyWidget.refresh(ctx)
            // Demo data are invented: no "new bill" or "no data" notices for them.
            if (!repo.isDemo) runCatching { Notifier.check(ctx, repo.settings, source, summary?.through, today) }
            Result.success()
        } catch (e: PortalException.Unauthorized) {
            store.setError("Anmeldung abgelaufen – App öffnen")
            EnergyWidget.refresh(ctx)
            Result.failure()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}

object WidgetUpdater {
    private const val PERIODIC = "widget-periodic"
    private const val ONCE = "widget-once"

    fun schedule(context: Context, refreshNow: Boolean = true) {
        val wm = WorkManager.getInstance(context)
        val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        // Data change at most a few times a day, so a slow interval is enough.
        wm.enqueueUniquePeriodicWork(
            PERIODIC,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<WidgetWorker>(6, TimeUnit.HOURS).setConstraints(net).build(),
        )
        if (refreshNow) {
            wm.enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WidgetWorker>().setConstraints(net).build())
        }
    }

    fun cancel(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(PERIODIC)
        // Run once more so the widget shows "not connected".
        wm.enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WidgetWorker>().build())
    }
}
