package com.bookreader.app.ui.shelf

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Display text for the shelf list; pure functions so they are easy to unit test */
object ShelfFormat {

    fun percent(progress: Double) = "${(progress * 100).roundToInt()}%"

    /** "0.97小时" (0.97 h): reading time in hours, up to two decimals */
    fun readingHours(seconds: Long, format: String = "%s小时"): String =
        format.format(Locale.US, String.format(Locale.US, "%.2f", seconds / 3600.0).trimEnd('0').trimEnd('.'))

    /**
     * "0.97小时, 1420字/分钟" (0.97 h, 1420 chars/min): reading time + reading speed
     * Speed = characters read (progress × total characters) / minutes read, 0 when there is no data
     */
    fun readingLine(seconds: Long, progress: Double, totalChars: Long?, hoursFormat: String = "%s小时", lineFormat: String = "%s, %s字/分钟"): String {
        val minutes = seconds / 60.0
        val speed = if (minutes >= 1 && totalChars != null && totalChars > 0) {
            (progress * totalChars / minutes).roundToLong()
        } else {
            0L
        }
        return lineFormat.format(Locale.US, readingHours(seconds, hoursFormat), speed)
    }

    /** Estimated remaining minutes at the reader's observed pace for this book, or null when not enough data */
    fun remainingMinutes(seconds: Long, progress: Double): Long? {
        if (seconds < 60 || progress <= 0.01 || progress >= 0.995) return null
        val remaining = (seconds * (1.0 - progress) / progress / 60.0).roundToLong()
        return remaining.takeIf { it in 1..9999 }
    }

    /**
     * "2026年10月14日 - 2026年10月21日" (2026-10-14 - 2026-10-21); null if never read
     * Early versions didn't record the first read time; fall back to the last read time when it's missing
     */
    fun dateRange(firstReadAt: Long, lastReadAt: Long, zone: ZoneId = ZoneId.systemDefault(), dateFormat: String = "%s年%s月%s日"): String? {
        if (lastReadAt <= 0) return null
        fun date(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().label(dateFormat)
        return "${date(firstReadAt.takeIf { it > 0 } ?: lastReadAt)} - ${date(lastReadAt)}"
    }

    private fun LocalDate.label(format: String) = format.format(Locale.US, year, monthValue, dayOfMonth)
}
