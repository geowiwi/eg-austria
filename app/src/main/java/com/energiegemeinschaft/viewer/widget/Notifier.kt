package com.energiegemeinschaft.viewer.widget

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.energiegemeinschaft.viewer.R
import com.energiegemeinschaft.viewer.data.EnergySource
import com.energiegemeinschaft.viewer.data.Insights
import com.energiegemeinschaft.viewer.data.Settings
import com.energiegemeinschaft.viewer.data.Transaction
import com.energiegemeinschaft.viewer.ui.MainActivity
import com.energiegemeinschaft.viewer.update.Release
import com.energiegemeinschaft.viewer.update.Updater
import com.energiegemeinschaft.viewer.ui.eur
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Notices for missing grid-operator data and new billing entries. Runs in the background worker. */
object Notifier {
    private const val CHANNEL = "eg-hinweise"
    private const val ID_GAP = 1
    private const val ID_BILL = 2
    private const val ID_UPDATE = 3
    private const val UPDATE_INTERVAL_MS = 12 * 60 * 60 * 1000L

    /** Looks for a new app version (at most twice a day) and announces each version once. */
    suspend fun checkUpdate(context: Context, settings: Settings) {
        if (!settings.updateCheck) return
        if (System.currentTimeMillis() - settings.lastUpdateCheck > UPDATE_INTERVAL_MS) {
            val release = runCatching { Updater.latest() }.getOrElse { return }
            settings.lastUpdateCheck = System.currentTimeMillis()
            settings.latestRelease = release?.toJson()
        }
        val r = Release.fromJson(settings.latestRelease) ?: return
        if (!Updater.isNewer(r.version) || settings.updateNotified == r.version || settings.updateDismissed == r.version) return
        if (!settings.notifications || !allowed(context)) return
        show(context, ID_UPDATE, "Update verfügbar: Version ${r.version}", "Zum Installieren die App öffnen.")
        settings.updateNotified = r.version
    }

    fun allowed(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** [lastDay]: last day with data, null if unknown. */
    suspend fun check(context: Context, settings: Settings, source: EnergySource, lastDay: LocalDate?, today: LocalDate) {
        if (!settings.notifications || !allowed(context)) return
        if (lastDay != null) {
            val delay = ChronoUnit.DAYS.between(lastDay, today)
            if (delay >= Insights.DATA_LATE_DAYS && settings.gapNotifiedFor != lastDay.toString()) {
                show(context, ID_GAP, "Keine neuen Verbrauchsdaten",
                    "Seit ${lastDay.format(DateTimeFormatter.ofPattern("d.M."))} ($delay Tage) kamen keine Daten vom Netzbetreiber.")
                settings.gapNotifiedFor = lastDay.toString()
            }
        }
        val list = runCatching { source.transactions() }.getOrNull() ?: return
        val newest = list.firstOrNull() ?: return
        val seen = settings.lastTransactionKey
        if (seen != null && seen != key(newest)) {
            val fresh = list.takeWhile { key(it) != seen }.take(5)
            val text = fresh.joinToString("\n") { "${it.description.ifBlank { "Buchung" }}: ${eur(it.amount)}" }
            show(context, ID_BILL, if (fresh.size == 1) "Neue Abrechnung" else "${fresh.size} neue Abrechnungen", text)
        }
        settings.lastTransactionKey = key(newest)
    }

    private fun key(t: Transaction) = "${t.date}|${t.amount}|${t.description}"

    private fun show(context: Context, id: Int, title: String, text: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Hinweise", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Fehlende Daten vom Netzbetreiber, neue Abrechnungen, App-Updates"
        })
        val open = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(0xFF539B31.toInt())
            .setContentTitle(title)
            .setContentText(text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(id, n)
    }
}
