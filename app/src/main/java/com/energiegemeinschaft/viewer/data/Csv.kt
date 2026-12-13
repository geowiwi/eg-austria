package com.energiegemeinschaft.viewer.data

import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/** CSV for spreadsheets with Austrian locale: `;` separator, decimal comma, local time. */
object Csv {
    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun analysis(a: Analysis): String {
        val cons = a.consumption.associateBy { it.start }
        val gen = a.generation.associateBy { it.start }
        val keys = (cons.keys + gen.keys).sorted()
        val sb = StringBuilder()
        sb.appendLine(
            listOf(
                "Beginn (lokal)", "Beginn (UTC)",
                "Verbrauch kWh", "davon Gemeinschaft kWh", "davon Lieferant kWh", "Kosten Gemeinschaft EUR",
                "Erzeugung kWh", "davon an Gemeinschaft kWh", "davon ins Netz kWh", "Erlös Gemeinschaft EUR",
            ).joinToString(";"),
        )
        for (k in keys) {
            val c = cons[k]; val g = gen[k]
            sb.appendLine(
                listOf(
                    k.atZone(VIENNA).format(TIME), utc(k),
                    num(c?.total), num(c?.community), num(c?.excess), num(c?.money),
                    num(g?.total), num(g?.community), num(g?.excess), num(g?.money),
                ).joinToString(";"),
            )
        }
        return sb.toString()
    }

    fun transactions(list: List<Transaction>): String = buildString {
        appendLine("Datum;Betrag EUR;Beschreibung;Gemeinschaft")
        list.forEach { appendLine(listOf(it.date.toString(), num(it.amount), quote(it.description), quote(it.communityName ?: "")).joinToString(";")) }
    }

    private fun utc(i: Instant) = i.toString()

    private fun num(v: Double?): String = v?.let { String.format(Locale.GERMANY, "%.3f", it) } ?: ""

    private fun quote(s: String) = if (s.any { it == ';' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
}
