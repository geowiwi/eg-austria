package com.energiegemeinschaft.viewer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.energiegemeinschaft.viewer.data.DataHealth
import com.energiegemeinschaft.viewer.data.DayProfile
import com.energiegemeinschaft.viewer.data.Direction
import com.energiegemeinschaft.viewer.data.Insights
import com.energiegemeinschaft.viewer.data.MonthStat
import com.energiegemeinschaft.viewer.data.PartFactorHistory
import com.energiegemeinschaft.viewer.data.PartFactors
import com.energiegemeinschaft.viewer.data.PowerPeaks
import com.energiegemeinschaft.viewer.data.PowerRule
import com.energiegemeinschaft.viewer.data.Region
import com.energiegemeinschaft.viewer.data.Sun
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import com.energiegemeinschaft.viewer.data.Period
import com.energiegemeinschaft.viewer.data.TimeWindow
import com.energiegemeinschaft.viewer.data.VIENNA
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
fun InsightsScreen(state: UiState, vm: AppViewModel) {
    LaunchedEffect(Unit) { vm.loadInsights() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (val i = state.insights) {
            null, Load.Loading -> Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            is Load.Failed -> ErrorCard(i.message, i.authProblem, onRetry = { vm.loadInsights(force = true) }, onLogout = vm::logout)
            is Load.Ok -> {
                val today = LocalDate.now(VIENNA)
                val peaks = (state.powerPeaks as? Load.Ok)?.value?.filter { it.peaks.isNotEmpty() }.orEmpty()
                val factors = (state.partFactors as? Load.Ok)?.value.orEmpty()
                val urgent = !today.isAfter(PowerRule.DEADLINE)
                if (urgent && peaks.isNotEmpty()) PowerPeaksCard(peaks, factors, today)
                ProfileCard(i.value.profile, i.value.window, i.value.hasGeneration)
                SavingsCard(i.value.months, state.supplierCt, state.feedInCt, i.value.hasGeneration, vm::setPrices)
                if (i.value.hasGeneration) NightCard(i.value, state.region, state.feedInCt, vm::setRegion)
                if (factors.isNotEmpty()) PartFactorCard(factors, today)
                TrendCard(i.value.months, i.value.hasGeneration)
                if (!urgent && peaks.isNotEmpty()) PowerPeaksCard(peaks, factors, today)
                HealthCard(i.value.health)
            }
        }
    }
}

@Composable
private fun DirectionToggle(dir: Direction, onChange: (Direction) -> Unit) =
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(Direction.CONSUMPTION to "Verbrauch", Direction.GENERATION to "Erzeugung").forEachIndexed { i, (d, l) ->
            SegmentedButton(selected = dir == d, onClick = { onChange(d) }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
        }
    }

// ---- 1 + 2: typical day and best time window -------------------------------

@Composable
private fun ProfileCard(p: DayProfile, window: TimeWindow?, hasGeneration: Boolean) {
    var dir by rememberSaveable { mutableStateOf(Direction.CONSUMPTION) }
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Overline("Typischer Tag · letzte 4 Wochen")
            Text("Wann kommt Strom aus der Gemeinschaft?", style = MaterialTheme.typography.titleMedium)
            if (hasGeneration) DirectionToggle(dir) { dir = it }
            val gen = dir == Direction.GENERATION
            val hours = if (gen) p.generation else p.consumption
            if (p.days == 0 || hours.all { it.total == 0.0 }) {
                Text("Noch keine Stundenwerte vorhanden.", style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            val bottomLabel = if (gen) "an Gemeinschaft" else "aus Gemeinschaft"
            val topLabel = if (gen) "ins Netz" else "vom Lieferanten"
            StackedBarChart(
                hours.map { h ->
                    Bar(
                        "%02d".format(h.hour), h.community, h.total - h.community,
                        "${h.hour}–${h.hour + 1} Uhr: Ø ${kwh(h.total)} pro Tag, davon ${pct(h.share)} $bottomLabel",
                    )
                },
                if (gen) Series.generationCommunity else Series.consumptionCommunity,
                if (gen) Series.generationGrid else Series.consumptionGrid,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Legend((if (gen) Series.generationCommunity else Series.consumptionCommunity).first, bottomLabel)
                Legend((if (gen) Series.generationGrid else Series.consumptionGrid).first, topLabel)
            }
            if (!gen) {
                if (window != null) {
                    Text("Beste Zeit: ${window.label}", style = MaterialTheme.typography.titleMedium, color = Series.consumptionText)
                    Text(
                        "Da kamen zuletzt ${pct(window.share)} deines Verbrauchs aus der Gemeinschaft. " +
                            "Waschmaschine, Geschirrspüler oder E-Auto möglichst in dieses Zeitfenster legen.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text(
                        "Zurzeit gibt es zu keiner Tageszeit nennenswert Strom aus der Gemeinschaft " +
                            "(überall unter ${Insights.MIN_WINDOW_SHARE.toInt()} %). Im Winter ist das normal.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

// ---- 3: savings ------------------------------------------------------------

@Composable
private fun SavingsCard(
    months: List<MonthStat>, supplierCt: Double?, feedInCt: Double?, hasGeneration: Boolean,
    onPrices: (Double?, Double?) -> Unit,
) {
    var supplier by rememberSaveable { mutableStateOf(supplierCt?.let(::num) ?: "") }
    var feedIn by rememberSaveable { mutableStateOf(feedInCt?.let(::num) ?: "") }
    fun save() = onPrices(parseNum(supplier), parseNum(feedIn))

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Overline("Was bringt mir die Gemeinschaft?")
            Text("Vergleich mit deinen Tarifen ohne Gemeinschaft", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    supplier, { supplier = it; save() }, Modifier.weight(1f),
                    label = { Text("Strompreis") }, suffix = { Text("ct/kWh") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (hasGeneration) OutlinedTextField(
                    feedIn, { feedIn = it; save() }, Modifier.weight(1f),
                    label = { Text("Einspeisung") }, suffix = { Text("ct/kWh") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            val now = YearMonth.now(VIENNA)
            val year = months.filter { !it.month.isBefore(now.minusMonths(11)) }
            val month = months.filter { it.month == now }
            SavingsRow("Letzte 12 Monate", year, supplierCt, feedInCt)
            SavingsRow("${now.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, Period.DE)} bisher", month, supplierCt, feedInCt)
            Text(
                "Rechnung: Gemeinschafts-kWh × Strompreis − EG-Kosten" +
                    (if (hasGeneration) "; EG-Erlös − geteilte kWh × Einspeisetarif" else "") +
                    ". Der Netzentgelt-Rabatt für Gemeinschaftsstrom kommt noch dazu, ist hier aber nicht eingerechnet.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SavingsRow(title: String, months: List<MonthStat>, supplierCt: Double?, feedInCt: Double?) {
    val s = Insights.savings(
        months.sumOf { it.fromCommunity }, months.sumOf { it.spendings },
        months.sumOf { it.toCommunity }, months.sumOf { it.earnings }, supplierCt, feedInCt,
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            val parts = listOfNotNull(
                s.consumption?.let { "Bezug ${signed(it)}" },
                s.generation?.let { "Einspeisung ${signed(it)}" },
            )
            Text(parts.joinToString(" · ").ifEmpty { "Tarife eingeben" }, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            s.total?.let(::signed) ?: "–",
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
            color = if ((s.total ?: 0.0) >= 0) Series.generationText else MaterialTheme.colorScheme.error,
        )
    }
}

private fun signed(v: Double) = (if (v >= 0) "+" else "−") + eur(kotlin.math.abs(v))
private fun num(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString().replace('.', ',')
private fun parseNum(s: String) = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }

// ---- night feed-in (battery) ----------------------------------------------

@Composable
private fun NightCard(data: InsightsData, region: Region, feedInCt: Double?, onRegion: (Region) -> Unit) {
    val months = data.months
    val n = remember(data, region) {
        Insights.night(data.fine) { Sun.isNight(it, data.slotMinutes, region) }
    }
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Overline("Nachteinspeisung · letzte 4 Wochen")
            Text("Einspeisung ohne Sonne, z. B. aus dem Speicher", style = MaterialTheme.typography.titleMedium)
            RegionPicker(region, onRegion)
            if (n.night < 0.1) {
                Text(
                    "Keine Einspeisung zwischen Sonnenuntergang und Sonnenaufgang. Mit einem Batteriespeicher " +
                        "siehst du hier, wie viel davon nachts in der Gemeinschaft ankommt.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                return@Column
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(kwh(n.night), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("nachts eingespeist, Ø ${kwh(n.perNight)} pro Nacht = ${pct(n.ofTotal)} deiner Einspeisung", style = MaterialTheme.typography.bodySmall)
                }
                Column(Modifier.weight(1f)) {
                    Text(pct(n.nightShare), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Series.generationText)
                    Text("an Gemeinschaft (tagsüber ${pct(n.dayShare)})", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (n.hours.isNotEmpty()) {
                StackedBarChart(
                    n.hours.map { h ->
                        Bar(
                            "%02d".format(h.hour), h.community, h.total - h.community,
                            "${h.hour}–${h.hour + 1} Uhr (nachts): Ø ${kwh(h.total)} pro Tag, davon ${pct(h.share)} an Gemeinschaft",
                        )
                    },
                    Series.generationCommunity, Series.generationGrid,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Legend(Series.generationCommunity.first, "an Gemeinschaft")
                    Legend(Series.generationGrid.first, "ins Netz")
                }
            }
            n.bestHour?.let { b ->
                Text(
                    "Höchster Gemeinschaftsanteil nachts: ${b.hour}–${b.hour + 1} Uhr (${pct(b.share)}).",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            val now = YearMonth.now(VIENNA)
            val ct = Insights.communityCt(months.filter { !it.month.isBefore(now.minusMonths(11)) })
            if (ct != null && n.nightCommunity > 0) {
                val eg = n.nightCommunity * ct / 100
                Text(
                    "Erlös aus der Gemeinschaft nachts: ca. ${eur(eg)} " +
                        "(${kwh(n.nightCommunity)} × Ø ${"%.1f".format(Period.DE, ct)} ct/kWh)" +
                        (feedInCt?.let { " – mit Einspeisetarif wären es ${eur(n.nightCommunity * it / 100)}" } ?: "") + ".",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                "Nacht = Sonnenuntergang bis Sonnenaufgang für ${region.label}, " +
                    (if (data.slotMinutes < 60) "auf die Viertelstunde genau (Viertelstundenwerte des Netzbetreibers). "
                    else "auf ganze Stunden (keine Viertelstundenwerte verfügbar); Stunden mit Dämmerung zählen zum Tag. ") +
                    "Nachts ist in der Gemeinschaft kaum PV-Strom verfügbar, " +
                    "daher ist der Anteil dort meist höher als tagsüber.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RegionPicker(region: Region, onRegion: (Region) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text("Sonnenzeiten für: ${region.label} ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Region.entries.forEach { r ->
                DropdownMenuItem(text = { Text(r.label) }, onClick = { open = false; onRegion(r) })
            }
        }
    }
}

// ---- 4: 12-month trend ------------------------------------------------------

@Composable
private fun TrendCard(months: List<MonthStat>, hasGeneration: Boolean) {
    var dir by rememberSaveable { mutableStateOf(Direction.CONSUMPTION) }
    val now = YearMonth.now(VIENNA)
    val last12 = (11 downTo 0).map { now.minusMonths(it.toLong()) }
    val byMonth = months.associateBy { it.month }
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Overline("Entwicklung · 12 Monate")
            if (hasGeneration) DirectionToggle(dir) { dir = it }
            val gen = dir == Direction.GENERATION
            fun share(m: MonthStat?) = m?.takeIf { it.hasData }?.let { if (gen) it.generationShare else it.consumptionShare }
            val label = if (gen) "an Gemeinschaft" else "aus Gemeinschaft"
            StackedBarChart(
                last12.map { ym ->
                    val m = byMonth[ym]?.takeIf { it.hasData }
                    val total = m?.let { if (gen) it.generation else it.consumption }
                    val ec = m?.let { if (gen) it.toCommunity else it.fromCommunity }
                    val prev = share(byMonth[ym.minusYears(1)])
                    val name = ym.format(DateTimeFormatter.ofPattern("MMMM yyyy", Period.DE))
                    Bar(
                        ym.format(DateTimeFormatter.ofPattern("MMM", Period.DE)).take(3),
                        ec, total?.minus(ec ?: 0.0),
                        if (m == null) "$name: keine Daten"
                        else "$name: ${kwh(total!!)}, ${pct(share(m)!!)} $label" + (prev?.let { " (Vorjahr ${pct(it)})" } ?: ""),
                    )
                },
                if (gen) Series.generationCommunity else Series.consumptionCommunity,
                if (gen) Series.generationGrid else Series.consumptionGrid,
            )
            fun yearShare(range: List<YearMonth>): Double? {
                val ms = range.mapNotNull { byMonth[it]?.takeIf { m -> m.hasData } }
                if (ms.isEmpty()) return null
                val total = ms.sumOf { if (gen) it.generation else it.consumption }
                val ec = ms.sumOf { if (gen) it.toCommunity else it.fromCommunity }
                return if (total > 0) ec / total * 100 else null
            }
            val thisYear = yearShare(last12)
            val prevYear = yearShare(last12.map { it.minusYears(1) })
            if (thisYear != null) {
                Text(
                    "Anteil $label: ${pct(thisYear)}" + (prevYear?.let { " (12 Monate davor: ${pct(it)})" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

// ---- 5: data quality --------------------------------------------------------

@Composable
private fun HealthCard(h: DataHealth) {
    val f = DateTimeFormatter.ofPattern("d.M.")
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Overline("Datenqualität · letzte 60 Tage")
            if (h.lastDay == null) {
                Text("Keine Daten vom Netzbetreiber in den letzten 60 Tagen.", color = MaterialTheme.colorScheme.error)
                return@Column
            }
            val late = (h.delayDays ?: 0) >= Insights.DATA_LATE_DAYS
            Text(
                "Letzte Daten: ${h.lastDay.format(f)} (vor ${h.delayDays} ${if (h.delayDays == 1L) "Tag" else "Tagen"})" +
                    if (late) " – ungewöhnlich lange" else "",
                color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                if (h.missing.isEmpty()) "Keine Lücken" else "Lücken: ${h.missing.size} Tag(e) – ${dayList(h.missing, f)}",
                color = if (h.missing.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                if (h.faulty.isEmpty()) "Alle Werte endgültig"
                else "Vorläufige/ersatzweise Werte: ${h.faulty.size} Tag(e), " +
                    "${h.faulty.first().format(f)}–${h.faulty.last().format(f)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Netzbetreiber liefern meist mit 1–2 Tagen Verzögerung. Fehlende Tage werden oft nachgeliefert; " +
                    "bleiben sie länger aus, hilft eine Nachfrage beim Netzbetreiber.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun dayList(days: List<LocalDate>, f: DateTimeFormatter) =
    days.take(6).joinToString(", ") { it.format(f) } + if (days.size > 6) " …" else ""

// ---- 6: connection power from 2027 --------------------------------------------

/** "14,9 kW", "15 kW" (no ",0", also when 14.96 rounds up). */
internal fun kw(v: Double) = "%.1f".format(java.util.Locale.GERMANY, v).removeSuffix(",0") + " kW"

@Composable
private fun PowerPeaksCard(list: List<PowerPeaks>, factors: List<PartFactorHistory>, today: LocalDate) {
    val f = DateTimeFormatter.ofPattern("EE d.M.yyyy 'um' HH:mm 'Uhr'", Period.DE)
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Overline("Anschlussleistung ab 2027")
            list.forEachIndexed { index, mp ->
                if (list.size > 1) {
                    val name = factors.firstOrNull { it.meteringPointId == mp.meteringPointId }?.meteringPointName
                    Text(name ?: "Zählpunkt ${index + 1}", style = MaterialTheme.typography.titleSmall)
                }
                val secured = PowerRule.secured(mp.peaks) ?: return@forEachIndexed
                Text("Gesichert: ${kw(secured)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "Ab 2027 hat jeder Anschluss mindestens ${kw(PowerRule.MIN_KW)}. Darüber zählt der Durchschnitt " +
                        "deiner zwei höchsten Viertelstunden-Spitzen beim Bezug 2026:",
                    style = MaterialTheme.typography.bodySmall,
                )
                mp.peaks.take(2).forEach {
                    Text("• ${kw(it.kilowatts)} am ${it.at.atZone(VIENNA).format(f)}", style = MaterialTheme.typography.bodyMedium)
                }
                if (!today.isAfter(PowerRule.DEADLINE)) {
                    val tip = PowerRule.tip(mp.peaks)
                    if (tip != null && tip.euros > 0) {
                        Text(
                            "Tipp bis 31.12.: Eine Viertelstunde mit ${kw(tip.examplePeak)} im Dezember " +
                                "(E-Auto, Herd und Wärmepumpe gleichzeitig) würde ${kw(tip.securedThen)} sichern. " +
                                "Mehr Leistung kostet ab 2027 voraussichtlich ${PowerRule.EUR_PER_KW.toInt()} € je kW, " +
                                "das wären bis zu ${tip.euros} €.",
                            style = MaterialTheme.typography.bodyMedium, color = Series.consumptionText,
                        )
                    }
                }
            }
            Text(
                "Regel, Preis und Berechnung wie im Mitgliederportal (Stand 16.12.2026).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---- 7: participation factor ------------------------------------------------------

@Composable
private fun PartFactorCard(all: List<PartFactorHistory>, today: LocalDate) {
    val directions = all.map { it.direction }.distinct().sortedBy { it.ordinal }
    var dir by rememberSaveable { mutableStateOf(directions.first()) }
    val f = DateTimeFormatter.ofPattern("d.M.")
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Overline("Teilnahmefaktor")
            Text("Wie dein Zählpunkt aufgeteilt ist", style = MaterialTheme.typography.titleMedium)
            if (directions.size > 1) DirectionToggle(dir) { dir = it }
            val mpId = all.firstOrNull { it.direction == dir }?.meteringPointId ?: return@Column
            val hs = all.filter { it.meteringPointId == mpId }
            Text(
                "Der Teilnahmefaktor legt fest, welcher Anteil deines " +
                    (if (dir == Direction.GENERATION) "erzeugten" else "bezogenen") + " Stroms welcher Gemeinschaft zugeordnet wird.",
                style = MaterialTheme.typography.bodySmall,
            )
            val colors = listOf(Series.generationCommunity, Series.consumptionGrid)
            hs.forEachIndexed { i, h ->
                val now = PartFactors.onDay(h.changes, today)
                val since = PartFactors.currentSince(h.changes, today)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Legend(colors.getOrElse(i) { Series.consumptionCommunity }.first, h.shortName) }
                    Text(
                        (now?.let(::pct) ?: "–") + (since?.let { " seit ${it.format(f)}" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            val next = hs.mapNotNull { h -> PartFactors.upcoming(h.changes, today)?.let { h to it } }
            if (next.isNotEmpty()) {
                Text(
                    "Ab ${next.first().second.begin.format(f)}: " + next.joinToString(", ") { (h, c) -> "${h.shortName} ${pct(c.factor)}" },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            val changes = hs.maxOf { PartFactors.changesIn(it.changes, today, 30) }
            if (changes > 0) {
                val days = (29 downTo 0).map { today.minusDays(it.toLong()) }
                val dayF = DateTimeFormatter.ofPattern("EE d.M.", Period.DE)
                StackedBarChart(
                    days.map { d ->
                        val values = hs.map { PartFactors.onDay(it.changes, d) }
                        Bar(
                            d.dayOfMonth.toString(), values.getOrNull(0), values.getOrNull(1),
                            "${d.format(dayF)}: " + hs.zip(values).joinToString(", ") { (h, v) -> "${h.shortName} ${v?.let(::pct) ?: "–"}" },
                        )
                    },
                    colors[0], colors[1],
                )
            }
            Text(
                when (changes) {
                    0 -> "In den letzten 30 Tagen unverändert."
                    1 -> "1 Änderung in den letzten 30 Tagen."
                    else -> "$changes Änderungen in den letzten 30 Tagen."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
