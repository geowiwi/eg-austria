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
