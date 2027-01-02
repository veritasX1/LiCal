"""Card a9fc3cdf: LiCal says when it cannot save, keeps the change and tries again; a damaged file gives way to the version before it."""

import errno
import json
import os
import shutil
import sys
import tempfile
from pathlib import Path

SCRATCH = Path(tempfile.mkdtemp(prefix="lical-test-"))
os.environ["XDG_DATA_HOME"] = str(SCRATCH)
os.environ["LICAL_SCHLUESSEL"] = "prozess"
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lical import store as store_module  # noqa: E402
from lical.store import Store, previous_path, sealed_path  # noqa: E402


def event(title, number="z"):
    return {"id": number, "calendar": "privat", "title": title, "allDay": False, "start": "2026-10-07T08:30", "end": "2026-10-07T09:15"}


def titles(store):
    return [one["title"] for one in store.events]


class Failing:
    """One step of saving fails: open, fsync or replace."""

    def __init__(self, step, number=errno.ENOSPC):
        self.step, self.number = step, number

    def __enter__(self):
        self.real = getattr(os, self.step)

        def fail(*args, **more):
            raise OSError(self.number, os.strerror(self.number))
        setattr(os, self.step, fail)

    def __exit__(self, *_):
        setattr(os, self.step, self.real)


def new(name):
    folder = SCRATCH / name
    folder.mkdir()
    return folder / "kalender.json"


def split_with_a_full_disk():
    """A series split in two reaches the disk as a whole or not at all, wherever it fails (both places that split one)."""
    from types import SimpleNamespace
    from lical import editing, inspector
    course = {"id": "s", "calendar": "privat", "title": "Kurs", "allDay": False, "start": "2027-01-06T18:00", "end": "2027-01-06T19:00", "rrule": "FREQ=WEEKLY"}
    at = {**course, "start": "2027-01-20T18:00", "end": "2027-01-20T19:00"}

    def other_rule(store):
        shown = SimpleNamespace(store=store, updating=False, series=dict(course), occurrence_start=at["start"], event=dict(at), original=dict(at), pending=False,
                                repeat_base=None, clean=inspector.Inspector.clean, show_repeat=lambda: None)
        inspector.Inspector.set_repeat(shown, next(i for i, one in enumerate(editing.REPEATS) if one[0] == "FREQ=DAILY"))
    ways = {"one": lambda store: inspector.store_series_change(store, course, at["start"], {**at, "title": "Neu"}, "one"),
            "future": lambda store: inspector.store_series_change(store, course, at["start"], {**at, "title": "Neu"}, "future"),
            "rule": other_rule}
    for name, change in ways.items():
        for failing in (None, 1, 2):
            path = new(f"teilen-{name}-{failing}")
            store = Store(path)
            store.put(dict(course))
            before, real, written, told = Store(path).events, store._write, [], []
            store.listeners.append(lambda store=store, told=told: told.append(len(store.events)))

            def write(real=real, written=written, failing=failing):
                written.append(1)
                if len(written) == failing:
                    raise OSError(errno.ENOSPC, "voll")
                real()
            store._write = write
            change(store)
            assert len(written) == 1 and told == [2], (name, failing, written, told)
            there = Store(path).events
            if failing == 1:
                assert there == before and store.unsaved == "voll" and len(store.events) == 2, (name, there)
                assert store.try_again() and len(Store(path).events) == 2, name
            else:
                assert there == store.events and len(there) == 2 and store.unsaved is None, (name, there)
            assert store.undo() and store.events == before, name
    # broken off in between: as if nothing had been begun, and it is not written later either
    path = new("teilen-abbruch")
    store = Store(path)
    store.put(dict(course))
    before = Store(path).events
    try:
        with store.together():
            store.put({**course, "rrule": "FREQ=WEEKLY;COUNT=2"})
            raise KeyError("mitten darin")
    except KeyError:
        pass
    assert store.events == before and Store(path).events == before
    store.put(event("Zahnarzt"))
    assert sorted(titles(Store(path))) == ["Kurs", "Zahnarzt"] and store.undo() and store.events == before


def main():
    split_with_a_full_disk()
    # No room, at each step of writing: told, kept in memory, the old file whole, and there once it can be written.
    for step in ("open", "fsync", "replace"):
        path = new(step)
        store = Store(path)
        told = []
        store.listeners.append(lambda store=store, told=told: told.append(store.unsaved))
        store.put(event("Zahnarzt"))
        with Failing(step):
            store.put(event("Elternabend", "y"))
            assert store.unsaved == "voll" and told == [None, "voll"] and titles(store) == ["Zahnarzt", "Elternabend"], step
            assert not store.try_again()
        assert titles(Store(path)) == ["Zahnarzt"] and not list(path.parent.glob("*.tmp")), step
        assert store.try_again() and store.unsaved is None and titles(Store(path)) == ["Zahnarzt", "Elternabend"], step
    with Failing("open", errno.EACCES):
        store.put(event("Kino", "k"))
        assert store.unsaved == "anders"
    store.put(event("Konzert", "l"))
    assert store.unsaved is None and len(Store(path).events) == 4

    # A disk that is really full
    if os.path.exists("/dev/full"):
        try:
            with open("/dev/full", "wb", buffering=0) as full:
                full.write(b"x")
        except OSError as error:
            assert error.errno == errno.ENOSPC

    # The plain file from before is only wiped once the sealed one is there.
    path = new("klartext")
    path.write_text(json.dumps({"version": 1, "events": [event("Zahnarzt")]}))
    with Failing("open"):
        store = Store(path)
        assert titles(store) == ["Zahnarzt"] and store.unsaved == "voll" and "Zahnarzt" in path.read_text()
    assert store.try_again() and not path.exists() and titles(Store(path)) == ["Zahnarzt"]
    path = new("klartext-kaputt")
    path.write_text('{"version": 1, "eve')
    store = Store(path)
    assert "beschädigt" in store.problem and path.read_text() == '{"version": 1, "eve' and not sealed_path(path).exists()

    # The newest file damaged, empty or gone: the one before it, with its time; the damaged one is kept aside.
    for harm in (lambda f: f.write_bytes(f.read_bytes()[:-1] + b"?"), lambda f: f.write_bytes(b""), lambda f: f.unlink()):
        path = new(f"kaputt{harm.__code__.co_firstlineno}-{len(list(SCRATCH.iterdir()))}")
        store = Store(path)
        store.put(event("Zahnarzt"))
        store.put(event("Elternabend", "y"))
        assert Store(path).older is None
        os.utime(previous_path(path), (1_790_000_000, 1_790_000_000))
        sealed = sealed_path(path)
        harm(sealed)
        bad = sealed.read_bytes() if sealed.exists() else None
        back = Store(path)
        assert titles(back) == ["Zahnarzt"] and back.older.timestamp() == 1_790_000_000 and back.problem is None
        assert (sealed.read_bytes() if sealed.exists() else None) == bad, "reading changes nothing"
        back.save()
        aside = list(path.parent.glob("*.beschaedigt-*"))
        assert [f.read_bytes() for f in aside] == ([] if bad is None else [bad]) and back.older is None
        assert titles(Store(path)) == ["Zahnarzt"] and Store(path).older is None

    # Both damaged, or another key: nothing is touched.
    path = new("beide")
    store = Store(path)
    store.put(event("Zahnarzt"))
    store.put(event("Elternabend", "y"))
    was = {f.name: f.read_bytes() for f in path.parent.iterdir()}
    other = Store(path, key=b"7" * 32)
    other.put(event("Fremd"))
    assert other.problem and {f.name: f.read_bytes() for f in path.parent.iterdir()} == was

    # Card 33194901: as long as the file cannot be opened nothing is taken on – it would look kept – and each try is answered.
    plain = new("offen-lesbar")
    plain.parent.mkdir(parents=True, exist_ok=True)
    plain.write_text(json.dumps({"version": 1, "calendars": store.calendars, "events": [event("Zahnarzt")], "holidays": {}}))
    key, store_module.vault.process_key = store_module.vault.process_key, lambda: None
    try:
        readable, empty = Store(plain), Store(new("ohne-schluessel"))
    finally:
        store_module.vault.process_key = key
    for shut in (other, readable, empty):
        first, files, told = (titles(shut), [c["name"] for c in shut.calendars]), {f.name: f.read_bytes() for f in shut.path.parent.glob("*")}, []
        shut.on_refused = lambda: told.append(shut.problem)
        assert shut.problem and all(map(shut.is_read_only, [c["id"] for c in shut.calendars]))
        shut.put(event("Neu", "n"))
        shut.delete("z")
        shut.add_calendar("Garten", "green")
        shut.update_calendar("privat", name="Anders")
        shut.delete_calendar("privat")
        assert (titles(shut), [c["name"] for c in shut.calendars]) == first and not shut.undo()
        assert len(told) == (5 if first[0] else 4) and all(told)          # there was nothing to delete in an empty one
        shut.set_visible("privat", False)                                 # only the view: allowed, nothing to say
        assert shut.calendar("privat")["visible"] is False and len(told) == (5 if first[0] else 4)
        assert {f.name: f.read_bytes() for f in shut.path.parent.glob("*")} == files

    # A file system without second names: saving goes on.
    with Failing("link", errno.EPERM):
        store.put(event("Kino", "k"))
    assert store.unsaved is None and len(Store(path).events) == 3
    for name in ("kalender.lical", "kalender.vorige.lical"):
        raw = (path.parent / name).read_bytes()
        assert raw.startswith(b"LICAL1") and b"Zahnarzt" not in raw and oct((path.parent / name).stat().st_mode & 0o777) == "0o600"
    print("Sichern: in Ordnung")


if __name__ == "__main__":
    try:
        main()
    finally:
        shutil.rmtree(SCRATCH, ignore_errors=True)
