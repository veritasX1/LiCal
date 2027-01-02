"""Card b483dadf: events as iCalendar text for QR codes – both ways, umlauts and special characters,
all-day, repeating, foreign iCalendar (folded lines, UTC, no DTEND). Cases for Android's IcsTest in
shared/cases/ics.json (python3 tests/test_ics.py --update after a deliberate change)."""

import json
import os
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
os.environ["TZ"] = "Europe/Berlin"  # UTC times become local time – the cases are for Berlin (Android's test sets the same)
time.tzset()
from lical import ics  # noqa: E402

CASES_FILE = Path(__file__).resolve().parents[2] / "shared" / "cases" / "ics.json"

EVENTS = [
    {"title": "Zahnarzt", "allDay": False, "start": "2026-10-07T08:30", "end": "2026-10-07T09:15", "location": "Dr. Weber, Köln"},
    {"title": "Urlaub; Kreta, Süden", "allDay": True, "start": "2026-10-12", "end": "2026-10-17", "notes": "Zeile 1\nZeile 2 \\ Ende"},
    {"title": "Jour fixe", "allDay": False, "start": "2026-10-05T09:00", "end": "2026-10-05T10:00", "rrule": "FREQ=WEEKLY;BYDAY=MO"},
    {"title": "Call New York", "allDay": False, "start": "2026-10-19T09:00", "end": "2026-10-19T10:00", "tz": "America/New_York"},
    # Days left out (card 4fd0996e): local time over the change of the clocks, all-day, another zone
    {"title": "Chor", "allDay": False, "start": "2027-01-04T09:00", "end": "2027-01-04T10:00", "rrule": "FREQ=WEEKLY;COUNT=20", "exdates": ["2027-01-11", "2027-04-05"]},
    {"title": "Putzdienst", "allDay": True, "start": "2027-01-04", "end": "2027-01-05", "rrule": "FREQ=WEEKLY;BYDAY=MO", "exdates": ["2027-01-11"]},
    {"title": "Call", "allDay": False, "start": "2027-01-04T20:00", "end": "2027-01-04T21:00", "rrule": "FREQ=WEEKLY", "exdates": ["2027-01-11"], "tz": "America/New_York"},
]
FOREIGN = [
    "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nDTSTART:20261009T180000Z\r\nDTEND:20261009T193000Z\r\nSUMMARY:Konzert im\r\n  Park\r\nEND:VEVENT\r\nEND:VCALENDAR",
    "BEGIN:VEVENT\nSUMMARY:Feiertag\nDTSTART;VALUE=DATE:20261003\nEND:VEVENT",
    "BEGIN:VEVENT\nDTSTART;TZID=Europe/Berlin:20261010T110000\nSUMMARY:Ohne Ende\nLOCATION:\nEND:VEVENT",
    "kein Kalender",
    "BEGIN:VEVENT\nDTSTART;TZID=W. Europe Standard Time:20261010T110000\nDTEND;TZID=W. Europe Standard Time:20261010T120000\nSUMMARY:Outlook\nEND:VEVENT",
]
# What cannot be read (card f4d478a9): no start – no event; no end – the usual length; no rule – once
START, END = "DTSTART:20261201T100000", "DTEND:20261201T110000"
ODD = ["\n".join(["BEGIN:VEVENT", "SUMMARY:Probe", *lines, "END:VEVENT"]) for lines in (
    ("DTSTART:",), ("DTSTART:gestern",), ("DTSTART:abcdefgh",), ("DTSTART:20261301T100000",), ("DTSTART:20261201T",), ("DTSTART:20260230",),
    ("DTSTART;VALUE=DATE:20261301",), ("DTSTART;VALUE=DATE:99991231",), (START, "DTEND:xx"), (START, "DTEND:20261301T100000"),
    ("DTSTART:00010101T100000", "DTEND:00010101T110000"),
    (START, END, "RRULE:FREQ=WEEKLY;UNTIL=morgenfrueh"), (START, END, "RRULE:FREQ=DAILY;COUNT=99999999999"), (START, END, "RRULE:FREQ=DAILY;INTERVAL=abc"),
    (START, END, "RRULE:FREQ=WEEKLY;UNTIL=20270101T000000Z"),
    ("DTSTART:00000101T100000",), ("DTSTART;VALUE=DATE:00000101",), (START, "DTEND:00000101T100000"), (START, END, "RRULE:FREQ=DAILY;COUNT=" + "9" * 21),
    (START, END, "RRULE:FREQ=DAILY;COUNT=0"), (START, END, "RRULE:FREQ=DAILY;UNTIL=00000101"), (START, END, "RRULE:"), (START, END, "RRULE:Unsinn"),
    (START, END, "RRULE:FREQ=HOURLY"), (START, END, "RRULE:INTERVAL=2"), (START, END, "RRULE: "), (START, END, "RRULE:freq=weekly"))]

MANY = ["\r\n".join(["BEGIN:VCALENDAR", *(line for extra in events for line in ["BEGIN:VEVENT", "SUMMARY:Probe", START, *extra, "END:VEVENT"]), "END:VCALENDAR"])
        for events in ([], [[]], [[], [], []], [["RRULE:FREQ=DAILY"], ["RECURRENCE-ID:20261202T100000"]], [["RRULE:FREQ=DAILY"], ["RECURRENCE-ID;TZID=Europe/Berlin:20261202T100000"], []])]

# A series of others with days left out (card 4fd0996e): the lines, the days LiCal keeps, something lost
B, N, W = "DTSTART;TZID=Europe/Berlin:20270104T090000", "DTSTART;TZID=America/New_York:20270104T200000", "RRULE:FREQ=WEEKLY;COUNT=9"
OUT = [
    ((B, W, "EXDATE;TZID=Europe/Berlin:20270111T090000"), ["2027-01-11"], False),
    ((B, W, "EXDATE;TZID=Europe/Berlin:20270118T090000,20270111T090000", "EXDATE:20270125T080000Z"), ["2027-01-11", "2027-01-18", "2027-01-25"], False),
    ((N, W, "EXDATE:20270112T010000Z"), ["2027-01-11"], False),                                          # the next day already in world time
    ((N, W, "EXDATE;TZID=Europe/Berlin:20270112T020000"), ["2027-01-11"], False),
    (("DTSTART:20270104T233000Z", W, "EXDATE:20270111T233000Z"), ["2027-01-12"], False),                 # the start is the 5th here
    (("DTSTART;VALUE=DATE:20270104", W, "EXDATE;VALUE=DATE:20270111,20270118"), ["2027-01-11", "2027-01-18"], False),
    ((B, W, "EXDATE;VALUE=DATE:20270111"), ["2027-01-11"], False),
    ((B, W, "EXDATE;TZID=W. Europe Standard Time:20270111T090000"), ["2027-01-11"], False),
    ((B, W, "EXDATE:morgen,20270111T090000,20271301T090000"), ["2027-01-11"], True),
    ((B, W, "EXDATE:20270111T250000"), [], True), ((B, W, "EXDATE:00000111"), [], True), ((B, W, "EXDATE:"), [], False),
    ((B, "EXDATE:20270111T080000Z"), [], False), ((B, "RRULE:Unsinn", "EXDATE:morgen"), [], False),      # no series: nothing to leave out
]
OUT_TEXTS = ["\r\n".join(["BEGIN:VEVENT", "SUMMARY:Serie", *lines, "END:VEVENT"]) for lines, _days, _lost in OUT]


def build():
    cases = [{"kind": "to", "event": event, "result": ics.to_ics(event)} for event in EVENTS]
    cases += [{"kind": "from", "text": text, "result": ics.from_ics(text)} for text in FOREIGN + ODD + OUT_TEXTS]
    cases += [{"kind": "lost", "text": text, "result": ics.rule_lost(text)} for text in FOREIGN + ODD]
    cases += [{"kind": "count", "text": text, "result": ics.count(text)} for text in MANY]
    cases += [{"kind": "days_lost", "text": text, "result": ics.days_lost(text)} for text in OUT_TEXTS]
    return cases


def main():
    for event in EVENTS:
        back = ics.from_ics(ics.to_ics(event))
        assert back == event, (back, event)
    for text, (lines, days, lost) in zip(OUT_TEXTS, OUT):
        assert (ics.from_ics(text).get("exdates", []), ics.days_lost(text)) == (days, lost), lines
    # seen in the calendar, not only in the file: the day stays empty
    from datetime import date
    from lical import rules
    shown = [item["start"] for item in rules.occurrences([dict(ics.from_ics(ics.to_ics(EVENTS[4])), id="x")], date(2027, 1, 1), date(2027, 1, 20))]
    assert shown == ["2027-01-04T09:00", "2027-01-18T09:00"], shown
    from lical.share import shared_event
    assert shared_event(EVENTS[4], False)["exdates"] == EVENTS[4]["exdates"]
    assert ics.from_ics(FOREIGN[0]) == {"title": "Konzert im Park", "allDay": False, "start": "2026-10-09T20:00", "end": "2026-10-09T21:30"}
    assert ics.from_ics(FOREIGN[1]) == {"title": "Feiertag", "allDay": True, "start": "2026-10-03", "end": "2026-10-04"}
    assert ics.from_ics(FOREIGN[2])["end"] == "2026-10-10T12:00" and ics.from_ics(FOREIGN[2])["tz"] == "Europe/Berlin"
    assert "tz" not in ics.from_ics(FOREIGN[4])  # Outlook's Windows zone names: floating
    assert "DTSTART;TZID=America/New_York:20261019T090000" in ics.to_ics(EVENTS[3])
    assert ics.from_ics(FOREIGN[3]) is None
    assert [ics.from_ics(text) for text in ODD[:8]] == [None] * 8
    assert [ics.from_ics(text)["end"] for text in ODD[8:11]] == ["2026-12-01T11:00", "2026-12-01T11:00", "0001-01-01T11:00"]
    assert ["rrule" in ics.from_ics(text) for text in ODD[11:15]] == [False, False, False, True]
    assert [ics.rule_lost(text) for text in ODD[8:15]] == [False] * 3 + [True] * 3 + [False]
    assert [ics.from_ics(text) for text in ODD[15:17]] == [None] * 2 and [ics.rule_lost(text) for text in ODD[17:]] == [False] + [True] * 3 + [False] + [True] * 3 + [False] * 2
    assert ["rrule" in ics.from_ics(text) for text in ODD[21:]] == [False] * 5 + [True]
    assert "SUMMARY:Urlaub\\; Kreta\\, Süden" in ics.to_ics(EVENTS[1])
    assert [ics.count(text) for text in MANY] == [0, 1, 3, 1, 2] and ics.from_ics(MANY[2])["title"] == "Probe"
    cases = build()
    if "--update" in sys.argv or not CASES_FILE.exists():
        CASES_FILE.write_text(json.dumps(cases, ensure_ascii=False, indent=1) + "\n")
    assert json.loads(CASES_FILE.read_text()) == json.loads(json.dumps(cases)), "shared/cases/ics.json veraltet (--update)"
    print(f"ok – Termine als iCalendar ({len(cases)} Zwillingsfälle)")


if __name__ == "__main__":
    main()
