"""A stored event in a calendar that is only to read stays where it is, dragged or moved by keyboard (card 0865d4bc); one of the user's own
moves. Needs no window.   python3 linux/tests/test_schreibschutz.py"""
import copy
import sys
from datetime import date, timedelta
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lical import rules  # noqa: E402
from lical.window import CalendarWindow  # noqa: E402

EVENTS = [{"id": name, "calendar": name, "title": "Probe", "allDay": False, "start": "2027-01-15T10:00", "end": "2027-01-15T11:00"} for name in ("eigen", "nur-lesen")]


def world():
    store = SimpleNamespace(events=copy.deepcopy(EVENTS), saved=[], is_read_only=lambda calendar: calendar == "nur-lesen")
    store.put = store.saved.append
    return store


for name, moves in (("eigen", True), ("nur-lesen", False)):
    item = next(event for event in EVENTS if event["id"] == name)
    store = world()
    start = rules.as_datetime(rules.parse(item["start"])) + timedelta(hours=1)
    CalendarWindow.move_event(SimpleNamespace(store=store), dict(item), start=start, end=start + timedelta(hours=1))
    CalendarWindow.move_event(SimpleNamespace(store=store), dict(item), days=1)
    view = SimpleNamespace(selected_item=dict(item))
    window = SimpleNamespace(store=store, current_view=lambda view=view: view, select_moved=lambda *_a: None)
    CalendarWindow.move_selected(window, minutes=15)
    CalendarWindow.move_selected(window, days=1)
    assert [saved["start"] for saved in store.saved] == (["2027-01-15T11:00", "2027-01-16T10:00", "2027-01-15T10:15", "2027-01-16T10:00"] if moves else []), (name, store.saved)

# Deleted: by menu, Delete or Backspace, they all end in delete_occurrence. A repeating one does not even ask.
import lical.window as windows  # noqa: E402

for name, goes in (("eigen", True), ("nur-lesen", False)):
    for rrule in ("", "FREQ=DAILY"):
        store, asked = world(), []
        store.delete = store.saved.append
        next(event for event in store.events if event["id"] == name)["rrule"] = rrule
        windows.ask_delete = lambda *_a: asked.append(name)
        CalendarWindow.delete_occurrence(SimpleNamespace(store=store), name, "2027-01-15T10:00")
        assert (store.saved, asked) == (([], [name]) if goes and rrule else ([name], []) if goes else ([], [])), (name, rrule, store.saved, asked)

# Another calendar for an event: neither out of one that is only to read nor into it.
for name, target, goes in (("eigen", "zweiter", True), ("eigen", "nur-lesen", False), ("nur-lesen", "eigen", False)):
    store = world()
    CalendarWindow.set_calendar(SimpleNamespace(store=store), {"id": name}, target)
    assert [saved["calendar"] for saved in store.saved] == ([target] if goes else []), (name, target, store.saved)

# A new event goes into the first visible calendar that may be written, else into a hidden one – never into one only to read.
for calendars, into in (((("nur-lesen", True), ("eigen", True)), ["eigen"]), ((("nur-lesen", True), ("eigen", False)), ["eigen"]), ((("nur-lesen", True),), [])):
    store = world()
    store.calendars = [{"id": name, "visible": visible} for name, visible in calendars]
    window = SimpleNamespace(store=store, tell_problem=lambda: False, mode="week", go_to=lambda _day: None, current_view=lambda: None)
    store.occurrences = lambda *_a: []
    CalendarWindow.create_event(window, date(2027, 1, 15), 10)
    assert [saved["calendar"] for saved in store.saved] == into, (calendars, store.saved)
# While the calendar cannot be opened nothing new is taken on, and it is said why (card 33194901).
store, told = world(), []
window = SimpleNamespace(store=store, tell_problem=lambda: told.append(1) or True)
CalendarWindow.create_event(window, date(2027, 1, 15), 10)
CalendarWindow.show_quick_add(window)
CalendarWindow.ask_import(window, "", "probe.ics")
assert (store.saved, len(told)) == ([], 3)
print("ok – Schreibschutz beim Verschieben, Löschen, Anlegen und Wechseln des Kalenders")
