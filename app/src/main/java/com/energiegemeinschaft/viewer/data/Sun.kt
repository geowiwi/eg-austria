package com.energiegemeinschaft.viewer.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Location for sunrise/sunset: the state capitals, close enough (a few minutes) for the whole state. */
enum class Region(val label: String, val lat: Double, val lon: Double) {
    CENTRE("Österreich (Mitte)", 47.5, 14.5),
    BURGENLAND("Burgenland", 47.85, 16.52),
    KAERNTEN("Kärnten", 46.62, 14.31),
    NOE("Niederösterreich", 48.20, 15.62),
    OOE("Oberösterreich", 48.31, 14.29),
    SALZBURG("Salzburg", 47.80, 13.04),
    STEIERMARK("Steiermark", 47.07, 15.44),
    TIROL("Tirol", 47.27, 11.39),
    VORARLBERG("Vorarlberg", 47.50, 9.75),
    WIEN("Wien", 48.21, 16.37),
}

/** Sunrise and sunset (NOAA approximation, ±a few minutes). */
object Sun {
    fun times(date: LocalDate, region: Region = Region.CENTRE): Pair<Instant, Instant> = times(date, region.lat, region.lon)

    fun times(date: LocalDate, lat: Double, lon: Double): Pair<Instant, Instant> {
        val g = 2 * Math.PI / 365 * (date.dayOfYear - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) +
            0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val latR = Math.toRadians(lat)
        val ha = Math.toDegrees(acos((cos(Math.toRadians(90.833)) / (cos(latR) * cos(decl)) - tan(latR) * tan(decl)).coerceIn(-1.0, 1.0)))
        val midnight = date.atStartOfDay().toInstant(ZoneOffset.UTC)
        fun at(minutes: Double) = midnight.plusSeconds((minutes * 60).toLong())
        return at(720 - 4 * (lon + ha) - eqTime) to at(720 - 4 * (lon - ha) - eqTime)
    }

    /** True if the slot of [minutes] starting at [start] lies completely between sunset and sunrise. */
    fun isNight(start: Instant, minutes: Int = 60, region: Region = Region.CENTRE): Boolean {
        val (rise, set) = times(start.atZone(VIENNA).toLocalDate(), region)
        return !start.isBefore(set) || !start.plusSeconds(minutes * 60L).isAfter(rise)
    }
}
