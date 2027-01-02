"""Card 0f57944b: an event dragged in the night the clocks change – with and without a zone of its own, same values as Android's
MovesTest. The length stays, and undoing brings everything back.   python3 tests/test_zeitumstellung.py"""
import copy
import os
import sys
import tempfile
from datetime import date, timedelta
from pathlib import Path
from types import SimpleNamespace

for name in ("XDG_DATA_HOME", "XDG_CONFIG_HOME"):
    os.environ[name] = tempfile.mkdtemp(prefix="lical-test-")
os.environ["LICAL_SCHLUESSEL"] = "prozess"
os.environ["TZ"] = "Europe/Berlin"
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import gi  # noqa: E402
gi.require_version("Gtk", "4.0"); gi.require_version("Adw", "1")
from lical import rules  # noqa: E402
from lical.store import Store  # noqa: E402
from lical.window import CalendarWindow  # noqa: E402

SPRING, AUTUMN = date(2027, 3, 28), date(2027, 10, 31)
store, bad = Store(), []


def shown(day):
    return [item for item in store.occurrences(day, day + timedelta(days=1)) if item["id"] == "k"]


def drag(day, zone, start, end, before, after, stored, seen):
    """Dragged by so many minutes at its start and at its end, as the day view reports it."""
    for old in [e for e in store.events if e["id"] == "k"]:
        store.delete(old["id"])
    event = {"id": "k", "calendar": "privat", "title": "Kaffee", "allDay": False, "start": start, "end": end, **({"tz": zone} if zone else {})}
    store.put(event)
    was = copy.deepcopy(store.events)
    store._last = (None, 0.0)          # as if some seconds had passed: changes right after one another count as one step
    item, = shown(day)
    CalendarWindow.move_event(SimpleNamespace(store=store), item, rules.parse(item["start"]) + timedelta(minutes=before),
                              rules.parse(item["end"]) + timedelta(minutes=after))
    now = next(e for e in store.events if e["id"] == "k")
    found = (now["start"], now["end"]), [i["start"][11:] for i in shown(day)], now.get("tz")
    if found != (stored, [seen], zone):
        bad.append(f"{day} {zone or 'ohne Zeitzone'} {before:+}/{after:+}: {found} statt {(stored, [seen], zone)}")
    if not store.undo() or store.events != was:
        bad.append(f"{day} {zone or 'ohne Zeitzone'} {before:+}/{after:+}: Widerrufen stellt nicht alles wieder her")


for d in (SPRING, AUTUMN):
    drag(d, None, f"{d}T01:30", f"{d}T02:30", 60, 60, (f"{d}T02:30", f"{d}T03:30"), "02:30")
    drag(d, None, f"{d}T01:30", f"{d}T02:30", 90, 90, (f"{d}T03:00", f"{d}T04:00"), "03:00")
# In New York nothing changes that night. Dropped in the missing hour it is shown after it; in the double hour the first counts.
NY, eve = "America/New_York", "2027-03-27"
drag(SPRING, NY, f"{eve}T20:30", f"{eve}T21:30", 60, 60, (f"{eve}T21:30", f"{eve}T22:30"), "03:30")
drag(SPRING, NY, f"{eve}T20:30", f"{eve}T21:30", 90, 90, (f"{eve}T21:00", f"{eve}T22:00"), "03:00")
drag(SPRING, NY, f"{eve}T20:30", f"{eve}T21:30", 0, 30, (f"{eve}T20:30", f"{eve}T22:00"), "01:30")          # only its edge
eve = "2027-10-30"
drag(AUTUMN, NY, f"{eve}T19:30", f"{eve}T20:30", 60, 60, (f"{eve}T20:30", f"{eve}T21:30"), "02:30")
drag(AUTUMN, NY, f"{eve}T19:30", f"{eve}T20:30", 90, 90, (f"{eve}T22:00", f"{eve}T23:00"), "03:00")
drag(AUTUMN, NY, f"{eve}T21:30", f"{eve}T22:30", 0, 30, (f"{eve}T21:30", f"{eve}T23:00"), "02:30")          # starts in the second 02:30 and stays there
# An all-day event gets no time, even if one is handed over.
store.put({"id": "g", "calendar": "privat", "title": "Ganztägig", "allDay": True, "start": "2027-03-28", "end": "2027-03-29"})
item = next(i for i in store.occurrences(SPRING, SPRING + timedelta(days=1)) if i["id"] == "g")
CalendarWindow.move_event(SimpleNamespace(store=store), item, rules.as_datetime(SPRING).replace(hour=10), rules.as_datetime(SPRING).replace(hour=11))
whole = next(e for e in store.events if e["id"] == "g")
if (whole["allDay"], whole["start"], whole["end"]) != (True, "2027-03-28", "2027-03-29"):
    bad.append(f"ganztägig: {whole}")
print("\n".join(bad) if bad else "ok – Verschieben am Tag der Zeitumstellung (11 Fälle)")
sys.exit(bool(bad))
