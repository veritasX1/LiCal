package io.github.veritasx1.lical

import io.github.veritasx1.lical.i18n.tr

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** One event as iCalendar text (RFC 5545) – for passing it on as a QR code (card b483dadf). Even an
 *  iPhone's camera offers "Add to Calendar" for it. Only this event goes into the code – no calendar,
 *  no other people's data (privacy first). Twin of linux/lical/ics.py (shared/cases/ics.json). */
object Ics {
    private val DAY = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val MOMENT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

    private val DATE = Regex("^[0-9]{8}")
    private val TIME = Regex("^[0-9]{8}T[0-9]{4}")

    fun escape(text: String) = text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
        .replace("\r\n", "\n").replace("\n", "\\n")

    fun unescape(text: String): String {
        val result = StringBuilder()
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (char == '\\' && index + 1 < text.length) {
                val following = text[index + 1]
                result.append(if (following == 'n' || following == 'N') '\n' else following)
                index += 2
                continue
            }
            result.append(char)
            index += 1
        }
        return result.toString()
    }

    private fun moment(value: String, allDay: Boolean): String {
        val at = Rules.parse(value).at
        return if (allDay) at.format(DAY) else at.format(MOMENT)
    }

    /** The event as a VCALENDAR with one VEVENT (times as floating local time, all-day as dates). */
    fun toIcs(event: Event): String {
        val kind = if (event.allDay) ";VALUE=DATE" else event.tz?.let { ";TZID=$it" } ?: ""
        val lines = mutableListOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//LiCal//DE", "BEGIN:VEVENT",
            "SUMMARY:${escape(event.title)}",
            "DTSTART$kind:${moment(event.start, event.allDay)}",
            "DTEND$kind:${moment(event.end, event.allDay)}")
        if (event.location.isNotEmpty()) lines += "LOCATION:${escape(event.location)}"
        if (event.notes.isNotEmpty()) lines += "DESCRIPTION:${escape(event.notes)}"
        event.rrule?.let { lines += "RRULE:$it" }
        if (event.rrule != null && event.exdates.isNotEmpty()) {       // the days left out (card 4fd0996e), each with the time the event would have had
            val at = if (event.allDay) "" else moment(event.start, false).substring(8)
            lines += "EXDATE$kind:" + event.exdates.joinToString(",") { it.replace("-", "") + at }
        }
        lines += listOf("END:VEVENT", "END:VCALENDAR")
        return lines.joinToString("\r\n") + "\r\n"
    }

    /** The lines of the first VEVENT: name to value and parameters. */
    private fun fields(text: String): Map<String, Pair<String, List<String>>> = lines(text).let { all ->
        val fields = mutableMapOf<String, Pair<String, List<String>>>()
        for ((name, value) in all) fields.putIfAbsent(name, value)
        fields
    }

    private fun lines(text: String): List<Pair<String, Pair<String, List<String>>>> {
        val unfolded = text.replace("\r\n ", "").replace("\n ", "").replace("\r\n\t", "").replace("\n\t", "")
        var inside = false
        val fields = mutableListOf<Pair<String, Pair<String, List<String>>>>()
        for (line in unfolded.replace("\r\n", "\n").split("\n")) {
            if (line.trim() == "BEGIN:VEVENT") { inside = true; continue }
            if (line.trim() == "END:VEVENT") break
            if (!inside || ':' !in line) continue
            val name = line.substringBefore(':')
            val value = line.substringAfter(':')
            val parts = name.split(";")
            fields += parts[0].uppercase() to (value to parts.drop(1))
        }
        return fields
    }

    /** The event says it repeats, but not in a way that can be read – whoever takes it over is told (card f4d478a9). */
    fun ruleLost(text: String) = !Rules.ruleReadable(fields(text)["RRULE"]?.first)

    /** The series leaves out days that cannot be read – whoever takes it over is told (card 4fd0996e). */
    fun daysLost(text: String, zone: ZoneId = ZoneId.systemDefault()) = fromIcs(text, zone)?.let { it.rrule != null && leftOut(text, it.allDay, it.tz, zone).second } == true

    private val LEFT_OUT = Regex("[0-9]{8}(T[0-9]{4}([0-9]{2})?Z?)?")

    /** The days an event leaves out, as LiCal keeps them (in the event's own zone), and whether some could not be read. */
    private fun leftOut(text: String, allDay: Boolean, own: String?, zone: ZoneId): Pair<List<String>, Boolean> {
        val days = sortedSetOf<String>()
        var lost = false
        for ((_, line) in lines(text).filter { it.first == "EXDATE" }) {
            val there = zoneOf(line.second)
            for (value in line.first.split(",").map { it.trim() }.filter { it.isNotEmpty() }) try {
                require(LEFT_OUT.matches(value))
                val day = java.time.LocalDate.of(value.substring(0, 4).toInt(), value.substring(4, 6).toInt(), value.substring(6, 8).toInt())
                require(day.year >= 1)
                days += Rules.stamp(if (value.length > 8 && !allDay) {
                    val at = day.atTime(value.substring(9, 11).toInt(), value.substring(11, 13).toInt())
                    val from = if (value.endsWith("Z")) ZoneOffset.UTC else there?.takeIf { it != own }?.let { ZoneId.of(it) }
                    (from?.let { at.atZone(it).withZoneSameInstant(own?.let { name -> ZoneId.of(name) } ?: zone).toLocalDateTime() } ?: at).toLocalDate()
                } else day)
            } catch (error: RuntimeException) { lost = true }
        }
        return days.toList() to lost
    }

    private fun zoneOf(params: List<String>) = params.firstOrNull { it.uppercase().startsWith("TZID=") }?.substringAfter("=")?.trim('"')
        ?.takeIf { '/' in it && runCatching { ZoneId.of(it) }.isSuccess }

    /** How many events the text holds; a changed day of a series is not one of its own (card 68e7702b: only the first is taken over). */
    fun count(text: String) = text.replace("\r\n", "\n").split("\n").map { it.trim() }.let { lines ->
        lines.count { it == "BEGIN:VEVENT" } - lines.count { it.startsWith("RECURRENCE-ID", ignoreCase = true) }
    }

    /** What whoever takes the event over should know: there were more, or its repetition cannot be read. */
    fun hint(text: String): String? = listOfNotNull(
        count(text).takeIf { it > 1 }?.let { tr("In dieser Datei stehen {count} Termine. LiCal kann bisher nur den ersten hinzufügen.", "count" to it) },
        if (ruleLost(text)) tr("Die Wiederholung ist nicht lesbar. LiCal trägt den Termin nur einmal ein.") else null,
        if (daysLost(text)) tr("Einzelne Tage dieser Serie sind gestrichen, aber nicht lesbar. LiCal zeigt den Termin dort trotzdem.") else null,
    ).joinToString(" ").ifEmpty { null }

    /** The first VEVENT of iCalendar text as an event without id/calendar (null if there is none, or none with a start that
     *  can be read). Times with "Z" (UTC) become local time; floating times stay; TZID times keep their zone (tz). A
     *  repetition that cannot be read is left out. */
    fun fromIcs(text: String, zone: ZoneId = ZoneId.systemDefault()): Event? {
        val fields = fields(text)
        if ("DTSTART" !in fields) return null

        fun at(field: String): Pair<String, Boolean>? {
            val (raw, params) = fields.getValue(field)
            val value = raw.trim()
            return try {
                if (params.any { it.uppercase() == "VALUE=DATE" } || value.length == 8) {
                    if (!value.contains(DATE)) return null
                    Rules.stamp(Rules.untilDay(value)) to true
                } else {
                    if (!value.contains(TIME)) return null
                    var moment = LocalDateTime.of(value.substring(0, 4).toInt(), value.substring(4, 6).toInt(), value.substring(6, 8).toInt(),
                        value.substring(9, 11).toInt(), value.substring(11, 13).toInt())
                    if (value.endsWith("Z")) moment = moment.atOffset(ZoneOffset.UTC).atZoneSameInstant(zone).toLocalDateTime()
                    if (moment.year !in 1..9999) null else moment.format(STAMP) to false
                }
            } catch (error: RuntimeException) {
                null
            }
        }

        val (start, allDay) = at("DTSTART") ?: return null
        val end = (if ("DTEND" in fields) at("DTEND")?.first else null)
            ?: Rules.parse(start).at.let { if (allDay) it.plusDays(1) else it.plusHours(1) }.let { if (it.year > 9999) return null else Rules.stamp(Moment(it, !allDay)) }
        fun text(key: String) = fields[key]?.first?.let { unescape(it).trim() }.orEmpty()
        val tz = if (allDay) null else zoneOf(fields.getValue("DTSTART").second)
        val rule = fields["RRULE"]?.first?.trim()?.ifEmpty { null }?.takeIf(Rules::ruleReadable)
        return Event(id = "", calendar = "", title = text("SUMMARY").ifEmpty { tr("Termin") }, allDay = allDay, start = start, end = end,
            location = text("LOCATION"), notes = text("DESCRIPTION"), rrule = rule, exdates = if (rule == null) emptyList() else leftOut(text, allDay, tz, zone).first, tz = tz)
    }
}
