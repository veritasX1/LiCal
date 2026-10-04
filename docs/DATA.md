# Datenformat (Ubuntu und Android gleich)

Kalender: `{"id", "name", "color": "red|orange|yellow|green|blue|purple|brown|teal|pink|indigo|mint", "visible": bool}`

Termin: `{"id", "calendar", "title", "allDay": bool, "start", "end", "location"?, "notes"?, "url"?, "rrule"?, "exdates"?}`
- Zeiten als Wanduhrzeit `2026-10-04T09:00`, ganztägig als Datum `2026-10-04`.
- Ganztägiges `end` ist der Tag nach dem letzten Tag (wie iCalendar DTEND).
- `rrule`: Teilmenge von iCalendar RRULE – FREQ=DAILY|WEEKLY|MONTHLY|YEARLY, INTERVAL, COUNT, UNTIL=YYYYMMDD,
  BYDAY (wöchentlich). `exdates`: ausgelassene Tage `YYYY-MM-DD`.
