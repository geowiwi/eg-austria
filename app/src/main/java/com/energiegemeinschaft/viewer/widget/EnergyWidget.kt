package com.energiegemeinschaft.viewer.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.compose.runtime.remember
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.energiegemeinschaft.viewer.data.MonthSummary
import com.energiegemeinschaft.viewer.data.Period
import com.energiegemeinschaft.viewer.data.WidgetSide
import com.energiegemeinschaft.viewer.ui.MainActivity
import com.energiegemeinschaft.viewer.ui.eur
import com.energiegemeinschaft.viewer.ui.kwh
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import kotlin.math.abs
import kotlin.math.roundToInt

/** "This month so far" – portal data are delayed, so the widget never pretends to be live. */
class EnergyWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = WidgetStore(context)
        provideContent {
            // A running session only recomposes on Glance state changes, so [refresh]
            // bumps REV and the stored data are re-read here.
            val rev = currentState(REV) ?: 0
            val snap = remember(rev) { store.read() }
            val side = remember(rev) { store.side }
            Content(snap, side)
        }
    }

    companion object {
        private val REV = intPreferencesKey("rev")

        /** Redraws all widgets with the current stored data. */
        suspend fun refresh(context: Context) {
            GlanceAppWidgetManager(context).getGlanceIds(EnergyWidget::class.java).forEach { id ->
                updateAppWidgetState(context, id) { it[REV] = (it[REV] ?: 0) + 1 }
            }
            EnergyWidget().updateAll(context)
        }
    }

    // Portal colours, light / dark.
    private val bg = ColorProvider(day = Color.White, night = Color(0xFF1C1F1B))
    private val text = ColorProvider(day = Color.Black, night = Color(0xFFEDEDED))
    private val muted = ColorProvider(day = Color(0xFF5A5A5A), night = Color(0xFFACACAC))
    private val green = ColorProvider(day = Color(0xFF2E6F00), night = Color(0xFF74C14F))
    private val orange = ColorProvider(day = Color(0xFFB7480A), night = Color(0xFFFFB279))
    private val red = ColorProvider(day = Color(0xFFD53D47), night = Color(0xFFFF8A90))

    @Composable
    private fun Content(s: WidgetSnapshot?, chosen: WidgetSide) {
        Column(
            GlanceModifier.fillMaxSize().background(bg).cornerRadius(24.dp).padding(16.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            val m = s?.summary
            if (m == null) {
                Overline("EG Austria · inoffiziell", green)
                Spacer(GlanceModifier.height(6.dp))
                Text(s?.error ?: "App öffnen und anmelden", style = TextStyle(color = text, fontSize = 13.sp))
                return@Column
            }
            val side = m.resolve(chosen)
            val gen = side == WidgetSide.GENERATION
            val accent = if (gen) green else orange
            Header(m, if (gen) "Einspeisung" else "Bezug", accent)
            Spacer(GlanceModifier.height(8.dp))

            // Headline – tap switches between Bezug and Einspeisung.
            val share = if (gen) m.generationShare else m.consumptionShare
            Row(
                GlanceModifier.fillMaxWidth().clickable(actionRunCallback<ToggleSideAction>()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${share.roundToInt()} %", style = TextStyle(color = text, fontSize = 30.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(if (gen) "an die Gemeinschaft" else "aus der Gemeinschaft", style = TextStyle(color = muted, fontSize = 12.sp))
                    Text("⇄ tippen zum Wechseln", style = TextStyle(color = muted, fontSize = 10.sp))
                }
            }
            (if (gen) m.previousGenerationShare else m.previousConsumptionShare)?.let { prev ->
                val diff = (share - prev).roundToInt()
                val arrow = when { diff > 0 -> "▲ +$diff"; diff < 0 -> "▼ −${abs(diff)}"; else -> "= ±0" }
                Text("$arrow Pkt. ggü. Vormonat (${prev.roundToInt()} %)",
                    style = TextStyle(color = if (diff >= 0) green else orange, fontSize = 12.sp))
            }
            Spacer(GlanceModifier.height(6.dp))
            Text(
                if (gen) "${kwh(m.toCommunity)} von ${kwh(m.generation)} geteilt"
                else "${kwh(m.fromCommunity)} von ${kwh(m.consumption)} bezogen",
                style = TextStyle(color = muted, fontSize = 12.sp),
                maxLines = 1,
            )
            Text(
                if (gen) "Erlös ${eur(m.earnings)}" else "Kosten ${eur(m.spendings)}",
                style = TextStyle(color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            )
            if (!gen) s.window?.let {
                Text("Beste Zeit: ${it.label} (${it.share.roundToInt()} %)",
                    style = TextStyle(color = text, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            }
            s.error?.let { Text(it, style = TextStyle(color = red, fontSize = 11.sp)) }
        }
    }

    @Composable
    private fun Header(m: MonthSummary, sideLabel: String, accent: ColorProvider) {
        val name = m.month.month.getDisplayName(JTextStyle.FULL_STANDALONE, Period.DE)
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Overline(
                (if (m.complete) "$name ${m.month.year}" else "$name bisher") + " · $sideLabel",
                accent, GlanceModifier.defaultWeight(),
            )
            Text(
                if (m.complete) "abgeschlossen" else "Stand ${m.through.format(DateTimeFormatter.ofPattern("d.M."))}",
                style = TextStyle(color = muted, fontSize = 11.sp),
            )
        }
    }

    @Composable
    private fun Overline(t: String, color: ColorProvider, modifier: GlanceModifier = GlanceModifier) =
        Text(t.uppercase(), modifier = modifier, maxLines = 1,
            style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold))
}

/** Switches the headline between Bezug and Einspeisung and remembers the choice. */
class ToggleSideAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val store = WidgetStore(context)
        val summary = store.read()?.summary ?: return
        store.side = store.side.next(summary.resolve(store.side))
        EnergyWidget.refresh(context)
    }
}

class EnergyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = EnergyWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetUpdater.schedule(context, refreshNow = true)
    }
}
