package com.energiegemeinschaft.viewer.data

import java.time.Instant
import java.time.LocalDate

/** `aggregation` values accepted by `analysis-data`. */
enum class Aggregation(val api: String) {
    MONTH("Month"), WEEK("Week"), DAY("Day"), HOUR("Hour"), FIFTEEN_MINUTES("FifteenMinutes")
}

data class Member(val id: String, val displayName: String?)

data class Session(val email: String?, val members: List<Member>)

enum class Direction { CONSUMPTION, GENERATION }

data class Activation(
    val communityId: Int,
    val communityName: String,
    val communityType: String,
    val status: String,
    val begin: LocalDate?,
    val end: LocalDate?,
    val partFactor: Double?,
)

data class MeteringPoint(
    val id: Int,
    val number: String,
    val name: String?,
    val direction: Direction,
    val activations: List<Activation>,
)

data class Location(val id: String, val label: String, val meteringPoints: List<MeteringPoint>)

/** One bucket of `analysis-data`; values in kWh, money in EUR. Null = no data from the grid operator yet. */
data class DataPoint(
    val start: Instant,
    val total: Double?,
    val community: Double?,
    val excess: Double?,
    val money: Double?,
    val faulty: Boolean,
)

data class Analysis(
    val totalConsumption: Double,
    val totalConsumptionFromCommunity: Double,
    val totalConsumptionInExcess: Double,
    val totalGeneration: Double,
    val totalGenerationToCommunity: Double,
    val totalGenerationInExcess: Double,
    val totalEarnings: Double,
    val totalSpendings: Double,
    val consumption: List<DataPoint>,
    val generation: List<DataPoint>,
) {
    val hasGeneration: Boolean get() = generation.isNotEmpty() || totalGeneration > 0.0

    /** Share of consumption covered by the community, 0..100. */
    val communityShare: Double
        get() = if (totalConsumption > 0) totalConsumptionFromCommunity / totalConsumption * 100 else 0.0
}

data class Transaction(
    val date: LocalDate,
    val amount: Double,
    val description: String,
    val communityName: String?,
)

/** IDs needed for analysis requests, derived from the metering points. */
data class Selection(val memberId: String, val communityIds: List<Int>, val meteringPointIds: List<Int>)

/** One open, not yet invoiced month (`billing/pending-invoices`). Positive = credit to the member. */
data class PendingInvoice(
    val month: java.time.YearMonth,
    val type: String,
    val amount: Double,
    /** False while the grid operator's data for the month are incomplete: the amount still changes. */
    val complete: Boolean,
    /** False when the clearing account does not cover a charge. */
    val sufficient: Boolean,
) {
    val isMembershipFee: Boolean get() = type.contains("Membership", ignoreCase = true)
}

data class PendingInvoices(val total: Double, val items: List<PendingInvoice>)

/** One quarter-hour peak of drawn power (`analysis-data/power-peaks-2026`). */
data class PowerPeak(val at: Instant, val kilowatts: Double)

data class PowerPeaks(val meteringPointId: Int, val since: Instant?, val peaks: List<PowerPeak>)

/** A participation factor (0..100 %) valid from [begin] to [end] (inclusive, null = open). */
data class PartFactorChange(val begin: LocalDate, val end: LocalDate?, val factor: Double)

/** How one metering point's share in one community changed over time. */
data class PartFactorHistory(
    val meteringPointId: Int,
    val meteringPointName: String?,
    val direction: Direction,
    val communityId: Int,
    val communityName: String,
    val changes: List<PartFactorChange>,
) {
    /** "Regional-Paket (EEG …)" → "Regional-Paket". */
    val shortName: String get() = communityName.substringBefore(" (").ifBlank { communityName }
}
