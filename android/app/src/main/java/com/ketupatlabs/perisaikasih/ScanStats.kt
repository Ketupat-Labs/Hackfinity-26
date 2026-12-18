package com.ketupatlabs.perisaikasih

import java.util.Calendar

/** Aggregations over saved [ScanRecord]s for the dashboard and Scan History screen. */
object ScanStats {

    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun startOfToday(now: Long = System.currentTimeMillis()): Long =
        Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    fun threatsToday(history: List<ScanRecord>): Int =
        history.count { it.isThreat && it.timestampMs >= startOfToday() }

    fun threatsLast7Days(history: List<ScanRecord>): Int =
        history.count { it.isThreat && it.timestampMs >= startOfToday() - 6 * DAY_MS }

    /** Threat counts grouped by the app they came from, highest first. */
    fun threatsBySource(history: List<ScanRecord>): List<Pair<String, Int>> =
        history.filter { it.isThreat }
            .groupingBy { it.sourceApp.ifBlank { "Other" } }
            .eachCount()
            .toList()
            .sortedByDescending { it.second }

    /** Threat counts grouped by scam category, highest first. */
    fun threatsByCategory(history: List<ScanRecord>): List<Pair<String, Int>> =
        history.filter { it.isThreat }
            .groupingBy { it.category.ifBlank { "Unknown" } }
            .eachCount()
            .toList()
            .sortedByDescending { it.second }

    /** Threats per day for the last [days] days, oldest first (for the mini bar chart). */
    fun dailyThreats(history: List<ScanRecord>, days: Int = 7): List<Pair<Long, Int>> {
        val today = startOfToday()
        return (days - 1 downTo 0).map { offset ->
            val start = today - offset * DAY_MS
            val end = start + DAY_MS
            start to history.count { it.isThreat && it.timestampMs in start until end }
        }
    }

    fun formatRelativeTime(tsMs: Long, isEn: Boolean): String {
        if (tsMs <= 0L) return if (isEn) "Just now" else "Baru sahaja"
        val diffSec = (System.currentTimeMillis() - tsMs) / 1000L
        return when {
            diffSec < 60 -> if (isEn) "Just now" else "Baru sahaja"
            diffSec < 3600 -> if (isEn) "${diffSec / 60}m ago" else "${diffSec / 60}m lalu"
            diffSec < 86400 -> if (isEn) "${diffSec / 3600}h ago" else "${diffSec / 3600}j lalu"
            else -> if (isEn) "${diffSec / 86400}d ago" else "${diffSec / 86400}h lalu"
        }
    }
}
