package com.energiegemeinschaft.viewer.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

/** Thrown when a response no longer looks like what the app expects. */
class ApiChangedException(message: String) : Exception(message)

/** Pure JSON → model mapping; kept free of Android types so it runs in unit tests. */
object Parser {

    fun session(raw: String): Session {
        val obj = JSONObject(raw)
        val members = obj.optJSONArray("members") ?: throw ApiChangedException("session: members fehlt")
        return Session(
            email = obj.optStringOrNull("email"),
            members = members.objects().map {
                Member(id = it.get("memberId").toString(), displayName = it.optStringOrNull("displayName"))
            },
        )
    }

    fun locations(raw: String): List<Location> = JSONArray(raw).objects().map { loc ->
        val address = loc.optJSONObject("address")
        val label = listOfNotNull(
            address?.optStringOrNull("street"),
            address?.optStringOrNull("houseNumber"),
        ).joinToString(" ").ifBlank { address?.optStringOrNull("city") ?: "Standort ${loc.get("locationId")}" }
        Location(
            id = loc.get("locationId").toString(),
            label = label,
            meteringPoints = (loc.optJSONArray("memberMeteringpoints") ?: JSONArray()).objects().map { mp ->
                MeteringPoint(
                    id = mp.getInt("id"),
                    number = mp.getString("number"),
                    name = mp.optStringOrNull("name"),
                    direction = when (mp.getString("consumptionOrGeneration")) {
                        "Generation" -> Direction.GENERATION
                        "Consumption" -> Direction.CONSUMPTION
                        else -> throw ApiChangedException("Unbekannte Richtung ${mp.getString("consumptionOrGeneration")}")
                    },
                    activations = (mp.optJSONArray("activations") ?: JSONArray()).objects().map { a ->
                        Activation(
                            communityId = a.getInt("energyCommunityId"),
                            communityName = a.optString("energyCommunityName", ""),
                            communityType = a.optString("energyCommunityType", ""),
                            status = a.optString("status", ""),
                            begin = a.optStringOrNull("begin")?.let { LocalDate.parse(it.take(10)) },
                            end = a.optStringOrNull("end")?.let { LocalDate.parse(it.take(10)) },
                            partFactor = a.optDoubleOrNull("activePartFactor"),
                        )
                    },
                )
            },
        )
    }

    fun analysis(raw: String): Analysis {
        val o = JSONObject(raw)
        fun total(key: String) = o.optDoubleOrNull(key) ?: 0.0
        return Analysis(
            totalConsumption = total("totalConsumption"),
            totalConsumptionFromCommunity = total("totalConsumptionFromCommunity"),
            totalConsumptionInExcess = total("totalConsumptionInExcess"),
            totalGeneration = total("totalGeneration"),
            totalGenerationToCommunity = total("totalGenerationToCommunity"),
            totalGenerationInExcess = total("totalGenerationInExcess"),
            totalEarnings = total("totalEarnings"),
            totalSpendings = total("totalSpendings"),
            consumption = points(o.optJSONArray("consumptionDataPoints"), "consumption", "consumptionFromCommunity", "consumptionInExcess", "spendings"),
            generation = points(o.optJSONArray("generationDataPoints"), "generation", "generationToCommunity", "generationInExcess", "earnings"),
        )
    }

    private fun points(arr: JSONArray?, total: String, community: String, excess: String, money: String): List<DataPoint> =
        (arr ?: JSONArray()).objects().map {
            DataPoint(
                start = parseInstant(it.getString("dateTimeFrom")),
                total = it.optDoubleOrNull(total),
                community = it.optDoubleOrNull(community),
                excess = it.optDoubleOrNull(excess),
                money = it.optDoubleOrNull(money),
                faulty = it.optBoolean("${total}Faulty") || it.optBoolean("${community}Faulty"),
            )
        }.sortedBy { it.start }

    fun transactions(raw: String): List<Transaction> = JSONArray(raw).objects().map {
        Transaction(
            date = LocalDate.parse(it.getString("date").take(10)),
            amount = it.getDouble("amount"),
            description = it.optString("description", ""),
            communityName = it.optStringOrNull("energyCommunityShortName"),
        )
    }.sortedByDescending { it.date }

    /** `detail` / `message` of an RFC 7807 error body, if any. */
    fun errorDetail(raw: String?): String? = runCatching {
        val o = JSONObject(raw ?: return null)
        listOfNotNull(o.optStringOrNull("detail"), o.optStringOrNull("message")).distinct().joinToString(" / ")
            .ifBlank { null }?.take(300)
    }.getOrNull()

    private fun parseInstant(s: String): Instant = OffsetDateTime.parse(s).toInstant()

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (!has(key) || isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }
}
