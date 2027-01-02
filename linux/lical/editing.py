"""Editing rules shared by Ubuntu and Android – the twin of Editing.kt (cases in shared/cases/editing.json,
written by tests/test_editing.py). They only change event dicts; the screens call them."""

from datetime import date, datetime, timedelta

from . import rules
from .rules import as_datetime, parse, stamp
from .i18n import _, everywhere

REPEATS = (
    (None, _("Nie")),
    ("FREQ=DAILY", _("Täglich")),
    ("FREQ=WEEKLY", _("Wöchentlich")),
    ("FREQ=WEEKLY;INTERVAL=2", _("Alle 2 Wochen")),
    ("FREQ=MONTHLY", _("Monatlich")),
    ("FREQ=YEARLY", _("Jährlich")),
)


# Absences (card 471febc2): key, label, and whether the person is away (not reachable as usual).
ABSENCES = (
    ("urlaub", _("Urlaub"), True),
    ("krank", _("Krank"), True),
    ("weiterbildung", _("Weiterbildung"), True),
    ("freistellung", _("Freistellung"), True),
    ("abwesend", _("Abwesend"), True),
    ("dienstreise", _("Dienstreise"), True),
    ("anderer_ort", _("An einem anderen Ort tätig"), False),
    ("homeoffice", _("Im Homeoffice"), False),
    ("office", _("Im Office"), False),
    ("anwesend", _("Anwesend"), False),
)
ABSENCE_LABELS = {key: label for key, label, _away in ABSENCES}
_ABSENCE_NAMES = ("Urlaub", "Krank", "Weiterbildung", "Freistellung", "Abwesend", "Dienstreise", "An einem anderen Ort tätig", "Im Homeoffice", "Im Office", "Anwesend")


def is_default_title(title):
    """No title of the person's own: empty, or what new_event gives – in any language of the app (cards bd82e0d3, 157269ec)."""
    return not (title or "").strip() or title in everywhere("Neuer Termin")


def set_absence(event, kind):
    """Make an event an absence of this kind (None: an ordinary event again). An absence is all-day;
    an empty or generic title becomes the kind's name."""
    result = dict(event)
    if kind is None:
        result.pop("absence", None)
        result.pop("deputy", None)
        return result
    result = set_all_day(result, True)
    result["absence"] = kind
    if is_default_title(result.get("title")) or any(result.get("title") in everywhere(name) for name in _ABSENCE_NAMES):
        result["title"] = ABSENCE_LABELS.get(kind, kind)
    return result


def set_deputy(event, name):
    """Who stands in (a name, later a team member); empty: nobody."""
    result = dict(event)
    if name and name.strip():
        result["deputy"] = name.strip()
    else:
        result.pop("deputy", None)
    return result


def absence_weeks(event, weeks):
    """The quick choices "1–4 Wochen": all-day from the start, so many weeks long."""
    result = set_all_day(event, True)
    first = parse(result["start"])
    result["end"] = stamp(first + timedelta(days=7 * weeks))
    return result


def absence_text(event):
    """"Urlaub · Vertretung: Jens" for views and lists ("" for an ordinary event)."""
    if not event.get("absence"):
        return ""
    text = ABSENCE_LABELS.get(event["absence"], event["absence"])
    if event.get("deputy"):
        text += _(" · Vertretung: {value}", value=event['deputy'])
    return text


def new_event(day, now, calendar, event_id, hour=None):
    """A new event like Apple's: on today the next full hour, on another day 9:00 (or the hour that was
    double-clicked), one hour long, titled "Neuer Termin"."""
    if hour is None:
        hour = min(23, now.hour + 1) if day == now.date() else 9
    start = datetime(day.year, day.month, day.day, hour)
    return {"id": event_id, "calendar": calendar, "title": _("Neuer Termin"), "allDay": False,
            "start": stamp(start), "end": stamp(start + timedelta(hours=1))}


def duration(event):
    return as_datetime(parse(event["end"])) - as_datetime(parse(event["start"]))


def set_start(event, start):
    """Move the start; the length stays (like Apple)."""
    length = duration(event)
    result = dict(event)
    if event.get("allDay"):
        day = start.date() if isinstance(start, datetime) else start
        result["start"] = stamp(day)
        result["end"] = stamp(day + max(timedelta(days=1), length))
    else:
        moment = start if isinstance(start, datetime) else datetime(start.year, start.month, start.day,
                                                                    parse(event["start"]).hour, parse(event["start"]).minute)
        result["start"] = stamp(moment)
        result["end"] = stamp(moment + length)
    return result


def set_end(event, end):
    """Change the end; never before the start (all-day: at least the start day; timed: at least 5 min).
    All-day `end` here is the last day shown, stored as the day after (iCalendar)."""
    result = dict(event)
    start = parse(event["start"])
    if event.get("allDay"):
        last = end.date() if isinstance(end, datetime) else end
        result["end"] = stamp(max(last, start) + timedelta(days=1))
    else:
        moment = end if isinstance(end, datetime) else datetime(end.year, end.month, end.day, parse(event["end"]).hour, parse(event["end"]).minute)
        result["end"] = stamp(max(moment, start + timedelta(minutes=5)))
    return result


def last_day(event):
    """The last day an all-day event covers (what the editor shows as "Ende")."""
    end = parse(event["end"])
    return (end - timedelta(days=1)) if event.get("allDay") else end.date()


def set_all_day(event, on):
    """Switch between all-day and timed: all-day keeps the days; timed gets 9:00–10:00 on the first
    day (Apple keeps the last times – we have none for an all-day event). Alerts start over."""
    if bool(event.get("allDay")) == on:
        return dict(event)
    result = dict(event, allDay=on)
    result.pop("alerts", None)  # the choices differ (Apple starts over too)
    start = parse(event["start"])
    if on:
        first = start.date()
        last = parse(event["end"]).date() if parse(event["end"]).time() != datetime.min.time() or parse(event["end"]).date() == first \
            else parse(event["end"]).date() - timedelta(days=1)
        result["start"] = stamp(first)
        result["end"] = stamp(max(first, last) + timedelta(days=1))
    else:
        result["start"] = stamp(datetime(start.year, start.month, start.day, 9))
        result["end"] = stamp(datetime(start.year, start.month, start.day, 10))
    return result


def repeat_label(rrule):
    for rule, label in REPEATS:
        if (rule or None) == (rrule or None):
            return label
    return _("Benutzerdefiniert")


def repeat_text(rrule, day, *zones):
    """How often, in words – twin of Editing.repeatText: „Jede Woche am Freitag, bis 30. Juni 2027“. None: it does not repeat, or the rule
    cannot be read. day: the day shown, None where it is not the rule's own (another time zone).
    zones: where an end in UTC is meant, the first one that is known (rules.until_moment); none: its day as written."""
    from . import theme
    from .i18n import language
    if not rrule or not rules.rule_readable(rrule):
        return None
    parts = rules.rule_parts(rrule)
    frequency, count = parts.get("FREQ"), int(parts["COUNT"]) if "COUNT" in parts else None
    if count == 1 or not frequency:
        return None
    n = max(1, int(parts.get("INTERVAL") or 1))
    more = any(key.startswith("BY") and not (frequency == "WEEKLY" and key == "BYDAY") for key in parts)
    if more and frequency in ("DAILY", "WEEKLY"):
        return _("Wiederholter Termin")
    at = None if more else day
    if frequency == "DAILY":
        often = _("Jeden Tag") if n == 1 else _("Alle {n} Tage", n=n)
    elif frequency == "WEEKLY":
        codes = ("MO", "TU", "WE", "TH", "FR", "SA", "SU")
        chosen = sorted({codes.index(code[-2:]) for code in parts.get("BYDAY", "").split(",") if code[-2:] in codes})
        names = [theme.WEEKDAYS_LONG[index] for index in (chosen or [at.weekday()])] if at else []
        if language() == "fr":
            names = [name.lower() for name in names]
        days = _("{a} und {b}", a=(", le " if language() == "fr" else ", ").join(names[:-1]), b=names[-1]) if len(names) > 1 else "".join(names)
        if not names:
            often = _("Jede Woche") if n == 1 else _("Alle {n} Wochen", n=n)
        elif len(names) == 7 and n == 1:
            often = _("Jeden Tag")
        else:
            often = _("Jede Woche am {days}", days=days) if n == 1 else _("Alle {n} Wochen am {days}", n=n, days=days)
    elif frequency == "MONTHLY":
        if at is None:
            often = _("Jeden Monat") if n == 1 else _("Alle {n} Monate", n=n)
        else:
            number = "1er" if at.day == 1 and language() == "fr" else at.day
            often = _("Jeden Monat am {day}.", day=number) if n == 1 else _("Alle {n} Monate am {day}.", n=n, day=number)
    elif at is None:
        often = _("Jedes Jahr") if n == 1 else _("Alle {n} Jahre", n=n)
    else:
        often = _("Jedes Jahr am {date}", date=theme.day_month(at)) if n == 1 else _("Alle {n} Jahre am {date}", n=n, date=theme.day_month(at))
    if "UNTIL" in parts:
        moment = rules.until_moment(parts["UNTIL"], *zones)
        return _("{rule}, bis {date}", rule=often, date=theme.date_text(moment.date() if moment else rules.until_day(parts["UNTIL"]), weekday=False))
    return _("{rule}, {count}-mal", rule=often, count=count) if count else often


def apply_to_series(series, occurrence_start, edited):
    """An occurrence was edited (`edited` holds its new start/end and the other fields): the whole
    series takes the fields and moves by the same amount of time."""
    result = dict(edited)
    shift = as_datetime(parse(edited["start"])) - as_datetime(parse(occurrence_start))
    length = duration(edited)
    base = as_datetime(parse(series["start"])) + shift
    if edited.get("allDay"):
        result["start"] = stamp(base.date())
        result["end"] = stamp(base.date() + max(timedelta(days=1), length))
    else:
        result["start"] = stamp(base)
        result["end"] = stamp(base + length)
    for key in ("id", "rrule", "exdates"):
        if key in series:
            result[key] = series[key]
        else:
            result.pop(key, None)
    return result


def skip_occurrence(series, occurrence_start):
    """"Nur diesen Termin löschen": the day goes into the series' exceptions."""
    result = dict(series)
    day = occurrence_start[:10]
    result["exdates"] = sorted(set(series.get("exdates") or []) | {day})
    return result


WEEKDAYS = ["MO", "TU", "WE", "TH", "FR", "SA", "SU"]


def shift_byday(rule, days):
    """A series moved to another weekday keeps its pattern (4d36ef6): BYDAY=MO moved a day later is BYDAY=TU.
    A leading number (monthly „2MO“) stays."""
    if not rule or not days % 7:
        return rule
    parts = []
    for part in rule.split(";"):
        if part.startswith("BYDAY="):
            shifted = []
            for token in part[6:].split(","):
                number, code = token[:-2], token[-2:]
                shifted.append(number + WEEKDAYS[(WEEKDAYS.index(code) + days) % 7] if code in WEEKDAYS else token)
            part = "BYDAY=" + ",".join(shifted)
        parts.append(part)
    return ";".join(parts)


def detach_occurrence(series, occurrence_start, edited, new_id):
    """„Nur diesen Termin“ (card cf07ab69, 4): the edited occurrence becomes an event of its own, without repetition;
    the series skips that day. Returns (series, single)."""
    single = {key: value for key, value in edited.items() if key not in ("rrule", "exdates")}
    single["id"] = new_id
    return skip_occurrence(series, occurrence_start), single


def end_series(series, occurrence_start):
    """„Alle zukünftigen Termine löschen“ (card a56f0f39): the series ends the day before this occurrence, what was stays.
    None: nothing would be left – the whole series goes."""
    head, tail = split_series(series, occurrence_start, {**series, "start": occurrence_start}, "")
    if tail is None:
        return None
    first, day = series["start"][:10], occurrence_start[:10]
    return head if rules.occurrences([head], date.fromisoformat(first), date.fromisoformat(day), series.get("tz")) else None


def change_repeat(series, occurrence_start, edited, new_id):
    """Another repeat rule chosen at an occurrence (`edited` holds it; none: „Nie“, only this one stays): what was before stays
    as it is, the new rule counts from here. Days deleted later stay deleted. Returns (head, tail) like split_series; the
    tail is None when nothing was before it."""
    rule = edited.get("rrule")
    if rule and rule == series.get("rrule"):
        return split_series(series, occurrence_start, edited, new_id)
    head = end_series(series, occurrence_start) if series.get("rrule") else None
    fresh = {key: value for key, value in edited.items() if key not in ("rrule", "exdates")}
    fresh["id"] = new_id if head else series["id"]
    if rule:
        fresh["rrule"] = rule
        exdates = [day for day in series.get("exdates") or [] if day >= occurrence_start[:10] and day != fresh["start"][:10]]
        if exdates:
            fresh["exdates"] = exdates
    return (head, fresh) if head else (fresh, None)


def split_series(series, occurrence_start, edited, new_id):
    """„Alle zukünftigen Termine“: the series ends the day before this occurrence, a new series with the edits starts at
    it (its exceptions from that day on go with it; a COUNT is shared out). From the first occurrence on it is simply the
    whole series: (apply_to_series(…), None). Returns (head, tail)."""
    day = occurrence_start[:10]
    if day <= series["start"][:10]:
        return apply_to_series(series, occurrence_start, edited), None
    parts = [part for part in series["rrule"].split(";") if part]
    count = next((int(part[6:]) for part in parts if part.startswith("COUNT=")), None)
    last = date.fromisoformat(day) - timedelta(days=1)
    head_rule = ";".join([part for part in parts if not part.startswith(("COUNT=", "UNTIL="))] + [f"UNTIL={last:%Y%m%d}"])
    tail_parts = parts
    if count is not None:
        bare = {**series, "exdates": []}
        # Counted in the series' own zone – the day boundary is there (4d36ef6).
        done = len(rules.occurrences([bare], date.fromisoformat(series["start"][:10]), date.fromisoformat(day), series.get("tz")))
        tail_parts = [f"COUNT={max(1, count - done)}" if part.startswith("COUNT=") else part for part in parts]
    exdates = series.get("exdates") or []
    head = {**series, "rrule": head_rule}
    moved_days = (date.fromisoformat(edited["start"][:10]) - date.fromisoformat(day)).days
    tail = {**{key: value for key, value in edited.items() if key != "exdates"}, "id": new_id, "rrule": shift_byday(";".join(tail_parts), moved_days)}
    head.pop("exdates", None)
    if [d for d in exdates if d < day]:
        head["exdates"] = [d for d in exdates if d < day]
    if [d for d in exdates if d >= day]:
        tail["exdates"] = [d for d in exdates if d >= day]
    return head, tail

