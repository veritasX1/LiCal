"""Strg+Z (card d7be15f4, 8): what was changed or deleted comes back exactly, and goes again.   python3 tests/test_undo.py"""

import copy
import os
import sys
import tempfile
from pathlib import Path

os.environ["XDG_DATA_HOME"] = tempfile.mkdtemp(prefix="lical-test-")
os.environ["LICAL_SCHLUESSEL"] = "prozess"
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from lical.store import Store  # noqa: E402

store = Store()


def state():
    return sorted(copy.deepcopy(store.events), key=lambda e: e["id"]), copy.deepcopy(store.calendars)


def event(i, **more):
    return {"id": i, "calendar": "privat", "title": f"Termin {i}", "allDay": False, "start": "2026-10-05T10:00", "end": "2026-10-05T11:00", **more}


assert not store.undo() and not store.redo()
states = [state()]
for change in (
        lambda: store.put(event("a", notes="Zeile 1\nZeile 2", rrule="FREQ=WEEKLY", alerts=[10])),
        lambda: store.put(event("b", calendar="arbeit")),
        lambda: store.delete("a"),
        lambda: store.add_calendar("Kegeln", "red"),
        lambda: store.update_calendar("arbeit", name="Büro"),
        lambda: store.delete_calendar("arbeit")):
    change()
    states.append(state())
assert [e["id"] for e in store.events] == []
for back in reversed(states[:-1]):
    assert store.undo() and state() == back
assert not store.undo()
for forth in states[1:]:
    assert store.redo() and state() == forth
assert not store.redo()

# what is stored is what is shown
for _ in range(3):
    store.undo()
assert sorted(Store(key=store.key).events, key=lambda e: e["id"]) == state()[0]
# a new change: nothing to redo any more; showing and hiding a calendar is no step and stays as it is
store.put(event("c"))
assert not store.redo()
steps = len(store.undo_steps)
store.set_visible("familie", False)
assert len(store.undo_steps) == steps
store.delete_calendar("arbeit")
store.undo()
assert store.calendar("familie")["visible"] is False and store.calendar("arbeit")
# what the question before deleting promises (card cd51f42f): the calendar comes back with its events
store.put(event("g", calendar="arbeit"))
before = state()
assert store.delete_calendar("arbeit") and not any(e["calendar"] == "arbeit" for e in store.events)
assert store.undo() and state() == before and any(e["id"] == "g" for e in store.events)

# typing into one event is one step, deleting it right after is one of its own
before = state()
for title in ("K", "Ki", "Kino"):
    store.put(event("d", title=title))
store.delete("d")
assert store.undo() and next(e for e in store.events if e["id"] == "d")["title"] == "Kino"
assert store.undo() and state() == before
# a series split in two is one step
store.put(event("e", rrule="FREQ=DAILY"))
before = state()
with store.together():
    store.put(event("e", rrule="FREQ=DAILY;COUNT=3"))
    store.put(event("f", rrule="FREQ=DAILY"))
assert store.undo() and state() == before
for n in range(150):
    store.put(event(f"n{n}"))
assert len(store.undo_steps) == 100
print("ok – Widerrufen und Wiederholen")
