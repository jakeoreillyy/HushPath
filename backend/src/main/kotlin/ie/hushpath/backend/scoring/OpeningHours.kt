package ie.hushpath.backend.scoring

import java.time.ZonedDateTime

/**
 * Reads the common forms of OpenStreetMap's opening_hours tag, such as "Mo-Th 12:00-23:30; Fr,Sa 12:00-01:00; Su off"
 * or "24/7". Rules for public holidays ("PH") are skipped. Anything else it doesn't understand (months, sunset,
 * comments) makes the answer unknown rather than a guess.
 */
object OpeningHours {

    private val days = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
    private val span = Regex("""(\d{1,2}):(\d{2})-(\d{1,2}):(\d{2})\+?""")

    /** Whether the place is open at [time]: true, false, or null when the tag can't be read. */
    fun isOpen(tag: String, time: ZonedDateTime): Boolean? {
        val week = parse(tag) ?: return null
        val minute = time.hour * 60 + time.minute
        val today = time.dayOfWeek.value - 1
        val yesterday = (today + 6) % 7
        return week[today].any { minute >= it.first && minute < it.last } ||
            week[yesterday].any { it.last > MINUTES_IN_DAY && minute < it.last - MINUTES_IN_DAY }
    }

    /** Each day's open spans in minutes from that day's midnight; a span may run past midnight into the next day. */
    internal fun parse(tag: String): List<List<IntRange>>? {
        val text = tag.trim()
        if (text == "24/7") return List(7) { listOf(0..MINUTES_IN_DAY) }
        val week = MutableList(7) { emptyList<IntRange>() }
        for (rule in text.split(';').map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("PH") }) {
            val (dayPart, timePart) = splitRule(rule) ?: return null
            val ruleDays = parseDays(dayPart) ?: return null
            val spans = parseSpans(timePart) ?: return null
            // A later rule replaces what earlier ones said about its days.
            ruleDays.forEach { week[it] = spans }
        }
        return week
    }

    private fun splitRule(rule: String): Pair<String, String>? {
        val firstDigit = rule.indexOfFirst { it.isDigit() }
        return when {
            rule.endsWith(" off") || rule.endsWith(" closed") -> rule.substringBeforeLast(' ') to "off"
            rule == "off" || rule == "closed" -> "" to "off"
            firstDigit < 0 -> null
            else -> rule.substring(0, firstDigit).trim() to rule.substring(firstDigit).trim()
        }
    }

    // "" means every day. Lists and ranges like "Mo-Fr,Su" are understood; anything else is not.
    private fun parseDays(text: String): List<Int>? {
        if (text.isEmpty()) return (0..6).toList()
        return text.split(',').flatMap { part ->
            val ends = part.trim().split('-')
            val from = days.indexOf(ends.first())
            val to = days.indexOf(ends.last())
            if (from < 0 || to < 0 || ends.size > 2) return null
            if (from <= to) (from..to).toList() else (from..6).toList() + (0..to).toList()
        }
    }

    private fun parseSpans(text: String): List<IntRange>? {
        if (text == "off") return emptyList()
        return text.split(',').map { part ->
            val match = span.matchEntire(part.trim()) ?: return null
            val (h1, m1, h2, m2) = match.destructured
            val start = h1.toInt() * 60 + m1.toInt()
            var end = h2.toInt() * 60 + m2.toInt()
            // An end before the start, as in 18:00-02:00, is the next day's early hours; a "+" means open-ended,
            // which is taken as the end of the day.
            if (part.trim().endsWith("+")) end = MINUTES_IN_DAY
            if (end <= start) end += MINUTES_IN_DAY
            if (start > MINUTES_IN_DAY || end > 2 * MINUTES_IN_DAY) return null
            start..end
        }
    }

    private const val MINUTES_IN_DAY = 24 * 60
}
