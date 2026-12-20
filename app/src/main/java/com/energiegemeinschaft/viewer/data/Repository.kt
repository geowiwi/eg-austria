package com.energiegemeinschaft.viewer.data

import android.content.Context
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/** What the screens need; backed by the portal or by generated demo data. */
interface EnergySource {
    suspend fun analysis(period: Period): Analysis
    suspend fun range(start: LocalDate, end: LocalDate, aggregation: Aggregation): Analysis
    suspend fun daily(start: LocalDate, end: LocalDate): Analysis = range(start, end, Aggregation.DAY)
    suspend fun transactions(): List<Transaction>
    suspend fun pendingInvoices(): PendingInvoices
    suspend fun powerPeaks(): List<PowerPeaks>
    /** Part factor history for every metering point and community of the last 90 days. */
    suspend fun partFactors(): List<PartFactorHistory>
}

class Repository(context: Context) {
    val settings = Settings(context)

    val isConfigured: Boolean get() = settings.token != null && settings.selection != null
    val isDemo: Boolean get() = settings.token == DEMO_TOKEN

    fun source(): EnergySource {
        val token = settings.token ?: error("Kein Token")
        if (token == DEMO_TOKEN) return DemoSource
        val selection = settings.selection ?: error("Kein Mitglied gewählt")
        return PortalSource(api(token), selection)
    }

    private var cachedApi: PortalApi? = null

    /** One client per token, so all loads share its spacing of the requests. */
    @Synchronized
    private fun api(token: String): PortalApi =
        cachedApi?.takeIf { it.token == token } ?: PortalApi(token).also { cachedApi = it }

    /** Checks the token and returns the members it can see. */
    suspend fun members(token: String): List<Member> = api(token).session().members

    /** Stores token + member and derives the community / metering point IDs. */
    suspend fun connect(token: String, member: Member): List<Location> {
        val locations = api(token).locations(member.id)
        val mps = locations.flatMap { it.meteringPoints }
        val communities = mps.flatMap { mp -> mp.activations.map { it.communityId } }.distinct().sorted()
        if (mps.isEmpty() || communities.isEmpty()) {
            throw IllegalStateException("Keine Zählpunkte mit aktiver Energiegemeinschaft gefunden")
        }
        settings.token = token
        settings.selection = Selection(member.id, communities, mps.map { it.id }.distinct().sorted())
        settings.memberLabel = member.displayName ?: "Mitglied ${member.id}"
        return locations
    }

    fun startDemo() {
        settings.token = DEMO_TOKEN
        settings.selection = Selection("0", listOf(1), listOf(1))
        settings.memberLabel = "Demo-Modus"
    }

    fun logout() {
        settings.clear()
        synchronized(this) { cachedApi = null }
    }

    private class PortalSource(private val api: PortalApi, private val selection: Selection) : EnergySource {
        override suspend fun analysis(period: Period) =
            api.analysis(selection, period.aggregation, period.start, period.end)

        override suspend fun range(start: LocalDate, end: LocalDate, aggregation: Aggregation) =
            api.analysis(selection, aggregation, start, end)

        override suspend fun transactions() = api.transactions(selection.memberId)

        override suspend fun pendingInvoices() = api.pendingInvoices(selection.memberId)

        override suspend fun powerPeaks() = api.powerPeaks(selection.memberId)

        override suspend fun partFactors(): List<PartFactorHistory> {
            val since = LocalDate.now(VIENNA).minusDays(90)
            val mps = api.locations(selection.memberId).flatMap { it.meteringPoints }
                .filter { it.id in selection.meteringPointIds }
            return mps.flatMap { mp ->
                mp.activations.filter { it.end == null || !it.end.isBefore(since) }
                    .distinctBy { it.communityId }
                    .map { a ->
                        PartFactorHistory(
                            meteringPointId = mp.id,
                            meteringPointName = mp.name,
                            direction = mp.direction,
                            communityId = a.communityId,
                            communityName = a.communityName,
                            changes = api.partFactorChanges(selection.memberId, mp.id, a.communityId),
                        )
                    }
            }
        }
    }

    companion object {
        const val DEMO_TOKEN = "demo"
    }
}

/** Plausible synthetic data (PV household in a community) for trying the app without a token. */
object DemoSource : EnergySource {
    override suspend fun analysis(period: Period) = range(period.start, period.end, period.aggregation)

    override suspend fun range(start: LocalDate, end: LocalDate, aggregation: Aggregation): Analysis {
        val today = LocalDate.now(VIENNA)
        val last = minOf(end, today.minusDays(1))
        // Quarter hours, like the portal; values are kWh per quarter hour.
        val slots = buildList {
            var d = start
            while (!d.isAfter(last)) {
                for (q in 0 until 96) add(d.atTime(q / 4, q % 4 * 15).atZone(VIENNA))
                d = d.plusDays(1)
            }
        }
        // Deterministic "random" 0..1 per day, so every screen shows the same numbers.
        fun noise(day: LocalDate, salt: Double): Double {
            val x = sin(day.toEpochDay() * 12.9898 + salt) * 43758.5453
            return x - kotlin.math.floor(x)
        }
        data class H(val cons: Double, val ecIn: Double, val gen: Double, val ecOut: Double)
        val raw = slots.map { t ->
            val day = t.toLocalDate()
            val season = 0.55 + 0.45 * sin((t.dayOfYear - 80) / 365.0 * 2 * PI)
            val (rise, set) = Sun.times(day)
            val mid = t.toInstant().plusSeconds(450)
            val dayPos = (mid.epochSecond - rise.epochSecond).toDouble() / (set.epochSecond - rise.epochSecond)
            val sunny = 0.25 + 0.75 * noise(day, 1.0)                     // cloudy … clear day
            val sun = if (dayPos in 0.0..1.0) sin(dayPos * PI) * season * sunny else 0.0
            val weekend = if (day.dayOfWeek.value >= 6) 1.15 else 1.0
            val usage = (0.85 + 0.3 * noise(day, 2.0)) * weekend
            val h = t.hour + t.minute / 60.0
            val cons = (0.25 + (if (h in 6.0..9.0 || h in 17.0..22.0) 0.55 else 0.1) * (1.3 - season * 0.4)) * usage
            // Battery: feeds some energy in the evening after sunny days.
            val battery = if (t.hour in 19..21) 0.4 * season * sunny else 0.0
            val gen = 5.5 * sun + battery
            val community = 0.2 + 0.25 * noise(day, 3.0)                  // how much the others need
            val ecIn = if (gen < cons) (cons - gen) * (0.15 + 0.6 * community) * (1 - season * 0.5) else 0.0
            val ecOut = if (battery > 0) battery * (0.6 + 0.1 * (t.hour % 3) + 0.2 * community)
                else if (gen > cons) (gen - cons) * community * 1.4 else 0.0
            t to H(cons / 4, ecIn / 4, gen / 4, ecOut / 4)
        }
        val buckets = raw.groupBy { (t, _) ->
            when (aggregation) {
                Aggregation.FIFTEEN_MINUTES -> t
                Aggregation.HOUR -> t.truncatedTo(ChronoUnit.HOURS)
                Aggregation.DAY, Aggregation.WEEK -> t.truncatedTo(ChronoUnit.DAYS)
                Aggregation.MONTH -> t.toLocalDate().withDayOfMonth(1).atStartOfDay(VIENNA)
            }
        }
        val cons = buckets.map { (t, hs) ->
            val c = hs.sumOf { it.second.cons }; val e = hs.sumOf { it.second.ecIn }
            DataPoint(t.toInstant(), c, e, c - e, e * 0.12, false)
        }
        val gen = buckets.map { (t, hs) ->
            val g = hs.sumOf { it.second.gen }; val e = hs.sumOf { it.second.ecOut }
            DataPoint(t.toInstant(), g, e, g - e, e * 0.10, false)
        }
        return Analysis(
            totalConsumption = cons.sumOf { it.total!! },
            totalConsumptionFromCommunity = cons.sumOf { it.community!! },
            totalConsumptionInExcess = cons.sumOf { it.excess!! },
            totalGeneration = gen.sumOf { it.total!! },
            totalGenerationToCommunity = gen.sumOf { it.community!! },
            totalGenerationInExcess = gen.sumOf { it.excess!! },
            totalEarnings = gen.sumOf { it.money!! },
            totalSpendings = cons.sumOf { it.money!! },
            consumption = cons,
            generation = gen,
        )
    }

    override suspend fun pendingInvoices(): PendingInvoices {
        val now = java.time.YearMonth.now(VIENNA)
        val items = listOf(
            PendingInvoice(now, "EnergyInvoice", -1.85, complete = false, sufficient = true),
            PendingInvoice(now.minusMonths(1), "EnergyInvoice", -3.40, complete = true, sufficient = true),
            PendingInvoice(now.minusMonths(2), "EnergyInvoice", 6.20, complete = true, sufficient = true),
        )
        return PendingInvoices(items.sumOf { it.amount }, items)
    }

    override suspend fun powerPeaks(): List<PowerPeaks> {
        val year = 2026   // the portal's peaks are those of 2026
        fun at(m: Int, d: Int, h: Int, min: Int) = LocalDate.of(year, m, d).atTime(h, min).atZone(VIENNA).toInstant()
        return listOf(
            PowerPeaks(1, LocalDate.of(year, 1, 1).atStartOfDay(VIENNA).toInstant(),
                listOf(PowerPeak(at(2, 12, 18, 15), 12.4), PowerPeak(at(11, 20, 7, 30), 9.8))),
        )
    }

    override suspend fun partFactors(): List<PartFactorHistory> {
        val today = LocalDate.now(VIENNA)
        fun noise(day: LocalDate, salt: Double): Double {
            val x = sin(day.toEpochDay() * 78.233 + salt) * 43758.5453
            return x - kotlin.math.floor(x)
        }
        // 50/50 until 45 days ago, then a new split almost every day.
        fun history(salt: Double): List<Pair<LocalDate, Double>> = buildList {
            add(today.minusDays(120) to 50.0)
            var d = today.minusDays(45)
            while (!d.isAfter(today)) {
                if (noise(d, salt + 7) > 0.25) add(d to (35 + (noise(d, salt) * 35).toInt()).toDouble())
                d = d.plusDays(1)
            }
        }
        fun changes(h: List<Pair<LocalDate, Double>>, other: Boolean) = h.mapIndexed { i, (begin, f) ->
            PartFactorChange(begin, h.getOrNull(i + 1)?.first?.minusDays(1), if (other) 100 - f else f)
        }
        return listOf(Direction.CONSUMPTION to 1, Direction.GENERATION to 2).flatMap { (dir, id) ->
            val h = history(id.toDouble())
            listOf(
                PartFactorHistory(id, null, dir, 1, "Regional-Paket (Demo-EEG)", changes(h, other = false)),
                PartFactorHistory(id, null, dir, 2, "Österreich-Paket (Demo-BEG)", changes(h, other = true)),
            )
        }
    }

    override suspend fun transactions(): List<Transaction> {
        val first = LocalDate.now(VIENNA).withDayOfMonth(1)
        return (1..6).flatMap { i ->
            val month = first.minusMonths(i.toLong())
            listOf(
                Transaction(month.plusDays(14), 4.10 + i * 0.7, "Gutschrift Einspeisung ${month.monthValue}/${month.year}", "Demo-EEG"),
                Transaction(month.plusDays(14), -(2.30 + i * 0.4), "Bezug Energiegemeinschaft ${month.monthValue}/${month.year}", "Demo-EEG"),
            )
        }
    }
}
