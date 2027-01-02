"""One event as iCalendar text (RFC 5545) – for passing it on as a QR code (card b483dadf). The
standard format: even an iPhone's camera offers "Add to Calendar" for it. Only this event goes into
the code – no calendar, no other people's data (privacy first). Twin: Ics.kt (shared/cases/ics.json)."""

import re
from datetime import date, datetime, timedelta, timezone
from zoneinfo import ZoneInfo

from .i18n import _
from .rules import parse, rule_readable, stamp


def known_zone(name):
    """An IANA zone this computer knows (Outlook's "W. Europe Standard Time" is not one – then floating)."""
    from zoneinfo import ZoneInfo
    try:
        ZoneInfo(name)
        return "/" in name
    except Exception:
        return False


def escape(text):
    return text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\n").replace("\n", "\\n")


def unescape(text):
    result, index = [], 0
    while index < len(text):
        char = text[index]
        if char == "\\" and index + 1 < len(text):
            following = text[index + 1]
            result.append("\n" if following in "nN" else following)
            index += 2
            continue
        result.append(char)
        index += 1
    return "".join(result)


def moment(value, all_day):
    when = parse(value)
    return when.strftime("%Y%m%d") if all_day else when.strftime("%Y%m%dT%H%M%S")


def to_ics(event):
    """The event as a VCALENDAR with one VEVENT (times as floating local time, all-day as dates)."""
    all_day = bool(event.get("allDay"))
    kind = ";VALUE=DATE" if all_day else (f";TZID={event['tz']}" if event.get("tz") else "")
    lines = ["BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//LiCal//DE", "BEGIN:VEVENT",
             f"SUMMARY:{escape(event.get('title', ''))}",
             f"DTSTART{kind}:{moment(event['start'], all_day)}",
             f"DTEND{kind}:{moment(event['end'], all_day)}"]
    if event.get("location"):
        lines.append(f"LOCATION:{escape(event['location'])}")
    if event.get("notes"):
        lines.append(f"DESCRIPTION:{escape(event['notes'])}")
    if event.get("rrule"):
        lines.append(f"RRULE:{event['rrule']}")
        if event.get("exdates"):        # the days left out (card 4fd0996e), each with the time the event would have had
            at = "" if all_day else moment(event["start"], False)[8:]
            lines.append(f"EXDATE{kind}:" + ",".join(day.replace("-", "") + at for day in event["exdates"]))
    lines += ["END:VEVENT", "END:VCALENDAR"]
    return "\r\n".join(lines) + "\r\n"


def event_fields(text):
    """The lines of the first VEVENT: {name: (value, parameters)}; EXDATE, which may come several times: a list of those."""
    unfolded = text.replace("\r\n ", "").replace("\n ", "").replace("\r\n\t", "").replace("\n\t", "")
    inside = False
    fields = {}
    for line in unfolded.replace("\r\n", "\n").split("\n"):
        if line.strip() == "BEGIN:VEVENT":
            inside = True
            continue
        if line.strip() == "END:VEVENT":
            break
        if not inside or ":" not in line:
            continue
        name, value = line.split(":", 1)
        key, *params = name.split(";")
        if key.upper() == "EXDATE":
            fields.setdefault("EXDATE", []).append((value, params))
        else:
            fields.setdefault(key.upper(), (value, params))
    return fields


def rule_lost(text):
    """The event says it repeats, but not in a way that can be read – whoever takes it over is told (card f4d478a9)."""
    return not rule_readable(event_fields(text).get("RRULE", ("", []))[0])


def days_lost(text):
    """The series leaves out days that cannot be read – whoever takes it over is told (card 4fd0996e)."""
    event = from_ics(text)
    return bool(event and event.get("rrule")) and _left_out(event_fields(text), event["allDay"], event.get("tz"))[1]


def _left_out(fields, all_day, own):
    """The days an event leaves out, as LiCal keeps them (in the event's own zone), and whether some could not be read."""
    days, lost = set(), False
    for values, params in fields.get("EXDATE", []):
        zone = _zone(params)
        for value in filter(None, (part.strip() for part in values.split(","))):
            try:
                if not re.fullmatch("[0-9]{8}(T[0-9]{4}([0-9]{2})?Z?)?", value):
                    raise ValueError(value)
                day = date(int(value[:4]), int(value[4:6]), int(value[6:8]))
                if len(value) > 8 and not all_day:
                    at = datetime(day.year, day.month, day.day, int(value[9:11]), int(value[11:13]))
                    there = timezone.utc if value.endswith("Z") else ZoneInfo(zone) if zone and zone != own else None
                    if there is not None:
                        at = at.replace(tzinfo=there).astimezone(ZoneInfo(own) if own else None)
                    day = at.date()
                days.add(day.isoformat())
            except (ValueError, OverflowError):
                lost = True
    return sorted(days), lost


def _zone(params):
    zone = next((param.split("=", 1)[1].strip('"') for param in params if param.upper().startswith("TZID=")), None)
    return zone if zone and known_zone(zone) else None


def count(text):
    """How many events the text holds; a changed day of a series is not one of its own (card 68e7702b: only the first is taken over)."""
    lines = [line.strip() for line in text.replace("\r\n", "\n").split("\n")]
    return lines.count("BEGIN:VEVENT") - sum(line.upper().startswith("RECURRENCE-ID") for line in lines)


def from_ics(text):
    """The first VEVENT of iCalendar text as a LiCal event without id/calendar (None if there is none, or none with a start
    that can be read). Times with "Z" (UTC) become local time; floating times stay; TZID times keep their zone ("tz"). A
    repetition that cannot be read is left out."""
    try:
        return _event(event_fields(text))
    except (ValueError, OverflowError):
        return None


def _event(fields):
    if "DTSTART" not in fields:
        return None

    def when(field):
        value, params = fields[field]
        value = value.strip()
        if "VALUE=DATE" in [param.upper() for param in params] or len(value) == 8:
            if not re.match("[0-9]{8}", value):
                raise ValueError(value)
            return date(int(value[:4]), int(value[4:6]), int(value[6:8])).isoformat(), True
        if not re.match("[0-9]{8}T[0-9]{4}", value):
            raise ValueError(value)
        moment = datetime(int(value[:4]), int(value[4:6]), int(value[6:8]), int(value[9:11]), int(value[11:13]))
        if value.endswith("Z"):  # UTC → the local time of this computer
            moment = moment.replace(tzinfo=timezone.utc).astimezone().replace(tzinfo=None)
        return stamp(moment), False

    start, all_day = when("DTSTART")
    end = None
    if "DTEND" in fields:
        try:
            end = when("DTEND")[0]
        except (ValueError, OverflowError):
            pass
    end = end or stamp(parse(start) + (timedelta(days=1) if all_day else timedelta(hours=1)))
    event = {"title": unescape(fields.get("SUMMARY", ("Termin", []))[0]).strip() or _("Termin"), "allDay": all_day, "start": start, "end": end}
    zone = _zone(fields["DTSTART"][1])
    if zone and not all_day:
        event["tz"] = zone
    if "LOCATION" in fields and fields["LOCATION"][0].strip():
        event["location"] = unescape(fields["LOCATION"][0]).strip()
    if "DESCRIPTION" in fields and fields["DESCRIPTION"][0].strip():
        event["notes"] = unescape(fields["DESCRIPTION"][0]).strip()
    if "RRULE" in fields and fields["RRULE"][0].strip() and rule_readable(fields["RRULE"][0]):
        event["rrule"] = fields["RRULE"][0].strip()
        days = _left_out(fields, all_day, event.get("tz"))[0]
        if days:
            event["exdates"] = days
    return event

