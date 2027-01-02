"""Calendars and events on this computer: one JSON file in ~/.local/share/lical (written atomically,
private). The format is docs/DATA.md – the same on Android."""

import errno
import json
import os
import time
import uuid
from contextlib import contextmanager
from datetime import date, datetime, timedelta
from pathlib import Path

from cryptography.exceptions import InvalidTag

from . import holidays, rules, vault
from .i18n import _

# Named in the app's language when they are first created (ids stay the same everywhere).
DEFAULT_CALENDARS = [
    {"id": "privat", "name": _("Privat"), "color": "blue", "visible": True},
    {"id": "arbeit", "name": _("Arbeit"), "color": "orange", "visible": True},
    {"id": "familie", "name": _("Familie"), "color": "green", "visible": True},
]


# The holiday calendar (card 7a9187d6): computed, read-only, kept apart from the own calendars.
# "chosen": the user switched it on or off himself (Android hides it while a phone holiday calendar shows).
DEFAULT_HOLIDAYS = {"name": _("Feiertage"), "color": "purple", "visible": True, "state": "", "chosen": False}


def data_dir():
    return Path(os.environ.get("XDG_DATA_HOME") or Path.home() / ".local" / "share") / "lical"


def sealed_path(path):
    """Where the sealed calendar lives next to the old plain file: kalender.json → kalender.lical (card 401b90b4)."""
    return Path(path).with_suffix(".lical")


def previous_path(path):
    """The version before the newest one (card a9fc3cdf), sealed like it."""
    return Path(path).with_suffix(".vorige.lical")


def _wipe(path):
    """The old plain file: overwritten with zeros, then removed (as far as the file system lets us)."""
    try:
        size = path.stat().st_size
        with open(path, "r+b") as handle:
            handle.write(b"\0" * size)
            handle.flush()
            os.fsync(handle.fileno())
    finally:
        path.unlink(missing_ok=True)


class Store:
    def __init__(self, path=None, key=None):
        """[key]: the 32 bytes that seal the file; by default the keyring's for the real calendar, else one per process."""
        self.path = Path(path) if path else data_dir() / "kalender.json"
        self.sealed = sealed_path(self.path)
        self.before = previous_path(self.path)
        # The newest version could not be read, the one before it could: when that one was written. The damaged file is put
        # aside with the next save. [unsaved]: what is in memory is not on the disk – "voll" or "anders".
        self.older = None
        self.unsaved = None
        if key is None:
            real = self.path == data_dir() / "kalender.json" and os.environ.get("LICAL_SCHLUESSEL") != "prozess"   # tests: per process
            key = vault.keyring_key(create=not (self.sealed.exists() or self.before.exists())) if real else vault.process_key()
        self.key = key
        # Privacy first (card 401b90b4): without a key nothing is written – never plain text again; a file
        # that cannot be opened (other key, damaged) is never written over. [problem] says why, for the window.
        self.problem = None
        self.calendars = [dict(calendar) for calendar in DEFAULT_CALENDARS]
        self.events = []
        self.holidays = dict(DEFAULT_HOLIDAYS)
        self.listeners = []
        data, plain = None, False
        if self.sealed.exists() or self.before.exists():
            if self.key is None:
                self.problem = {
                    "gesperrt": _("Deine Termine sind noch verschlossen, weil der Schlüsselbund gesperrt ist. LiCal zeigt und speichert deshalb nichts. "
                                  "Melde dich am Computer ab und wieder an, oder entsperre ihn in „Passwörter und Verschlüsselung“. Öffne LiCal dann neu."),
                    "fehlt": _("Im GNOME-Schlüsselbund fehlt der Schlüssel deiner Termine. Entsperren hilft hier nicht. Stell den "
                               "Schlüsselbund aus einer Sicherung wieder her. Bis dahin lässt LiCal die Kalenderdatei unverändert."),
                    "stumm": _("Der GNOME-Schlüsselbund antwortet nicht. LiCal zeigt deshalb keine Termine und speichert nichts, "
                               "bis er wieder erreichbar ist und du LiCal neu öffnest."),
                }[vault.why_no_key()]
            else:
                data = self._read(self.sealed)
                if data is None:
                    data = self._read(self.before)
                    if data is not None:
                        self.older = datetime.fromtimestamp(self.before.stat().st_mtime)
                if data is None:
                    self.problem = _("Die Kalenderdatei lässt sich mit diesem Schlüssel nicht öffnen. LiCal lässt sie unverändert "
                                     "und speichert nichts darüber.")
        elif self.path.exists():
            data, plain = self._plain(), True
            if data is None:
                self.problem = _("Deine Termine lassen sich nicht öffnen. Die Datei ist beschädigt. LiCal hat nichts gelöscht.")
            elif self.key is None:
                self.problem = _("Der GNOME-Schlüsselbund ist nicht erreichbar. Deine Termine bleiben unverschlüsselt, "
                                 "und Änderungen werden nicht gespeichert, bis er wieder erreichbar ist.")
        elif self.key is None:
            self.problem = _("Der GNOME-Schlüsselbund ist nicht erreichbar. LiCal speichert keine Termine ohne Verschlüsselung.")
        if data:
            self.calendars = data.get("calendars") or self.calendars
            self.events = data.get("events") or []
            self.holidays.update(data.get("holidays") or {})
        if self.problem is None:
            # A calendar from before: sealed now. A plain file next to a readable sealed one (cut off between the two
            # steps): wiped as well.
            if plain:
                self._keep()
            if self.path.exists() and self.unsaved is None:
                _wipe(self.path)
        self.forget_steps()
        # As long as there is a [problem] nothing is taken on (card 33194901): it would look kept and be gone with the window. [on_refused]: say why.
        self.on_refused = lambda: None
        self._first = json.dumps([self.calendars, self.events], ensure_ascii=False) if self.problem else None

    def _refuse(self):
        calendars, events = json.loads(self._first)
        shown = {calendar["id"]: calendar.get("visible", True) for calendar in self.calendars}      # showing and hiding is no change of them
        calendars = [dict(calendar, visible=shown.get(calendar["id"], calendar.get("visible", True))) for calendar in calendars]
        refused = [calendars, events] != [self.calendars, self.events]
        self.calendars, self.events = calendars, events
        if refused:
            self.on_refused()

    def _read(self, path):
        """A sealed version, or None: not there, another key, damaged."""
        try:
            data = json.loads(vault.open_sealed(self.key, path.read_bytes()))
            return data if isinstance(data, dict) else None
        except (OSError, InvalidTag, ValueError):
            return None

    def _plain(self):
        try:
            data = json.loads(self.path.read_text())
            return data if isinstance(data, dict) else None
        except ValueError:
            return None

    # ---- undo and redo (Strg+Z, card d7be15f4 8): each save is one step, as what the changed events were before ----

    MOST_STEPS = 100
    SAME_EVENT_SECONDS = 1.5          # typing into one event is one step

    def _state(self):
        return {event["id"]: json.dumps(event, ensure_ascii=False, sort_keys=True) for event in self.events}, \
            json.dumps([{k: v for k, v in calendar.items() if k != "visible"} for calendar in self.calendars], ensure_ascii=False)

    _held = _waits = False          # inside together(): nothing is written yet; something has to be

    def forget_steps(self):
        self.undo_steps, self.redo_steps, self._known, self._last, self._open = [], [], self._state(), (None, 0.0), False

    def _difference(self, now):
        """What has to be put back to get from [now] to what was known: events by id (None: not there) and the calendars."""
        (events, calendars), (before, calendars_before) = now, self._known
        changed = {i: before.get(i) for i in before.keys() | events.keys() if before.get(i) != events.get(i)}
        return changed, calendars_before if calendars_before != calendars else None

    def _note(self):
        now = self._state()
        changed, calendars = self._difference(now)
        if not changed and calendars is None:
            return
        one = next(iter(changed)) if len(changed) == 1 and calendars is None else None
        gone = one is not None and one not in now[0]
        same = one is not None and not gone and one == self._last[0] and time.monotonic() - self._last[1] < self.SAME_EVENT_SECONDS
        if self.undo_steps and (self._open == "more" or (not self._open and same)):
            events, older = self.undo_steps[-1]
            self.undo_steps[-1] = ({**changed, **events}, older if older is not None else calendars)
        else:
            self.undo_steps = self.undo_steps[-self.MOST_STEPS + 1:] + [(changed, calendars)]
        self._open = "more" if self._open else False
        self._last = (None if gone else one, time.monotonic())
        self.redo_steps = []
        self._known = now

    @contextmanager
    def together(self):
        """Several saves that are one step (a series split in two), written once at the end: with only the shortened
        beginning on the disk, a full disk and the end of LiCal would take everything after it."""
        before = self.events, self.calendars, list(self.undo_steps), list(self.redo_steps), self._known, self._last
        self._open, self._held, self._waits = "first", True, False
        try:
            yield
        except BaseException:          # half a step is none
            self.events, self.calendars, self.undo_steps, self.redo_steps, self._known, self._last = before
            self._waits = False
            raise
        finally:
            self._open = self._held = False
        if self._waits:
            self._keep()
            self._tell()

    def _back(self, steps, others):
        if not steps:
            return False
        events, calendars = steps.pop()
        if calendars is not None:
            shown = {calendar["id"]: calendar.get("visible", True) for calendar in self.calendars}
            self.calendars = [dict(calendar, visible=shown.get(calendar["id"], True)) for calendar in json.loads(calendars)]
        self.events = [event for event in self.events if event["id"] not in events] + [json.loads(text) for text in events.values() if text is not None]
        now = self._state()
        others.append(self._difference(now))
        self._known, self._last = now, (None, 0.0)
        self.save()
        return True

    def undo(self):
        return self._back(self.undo_steps, self.redo_steps)

    def redo(self):
        return self._back(self.redo_steps, self.undo_steps)

    def _write(self):
        if self.key is None or self.problem is not None:
            return
        self.path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
        text = json.dumps({"version": 1, "calendars": self.calendars, "holidays": self.holidays, "events": self.events}, ensure_ascii=False, indent=1)
        temporary = self.sealed.with_suffix(".tmp")
        try:
            fd = os.open(temporary, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
            with os.fdopen(fd, "wb") as handle:
                handle.write(vault.seal(self.key, text.encode()))
                handle.flush()
                os.fsync(handle.fileno())        # really on the disk before it takes the place of the old one
            if self.sealed.exists():
                if self.older is not None:
                    self.sealed.rename(self.sealed.with_suffix(f".beschaedigt-{time.time_ns() // 1_000_000}.lical"))
                else:
                    self._keep_before()
            os.replace(temporary, self.sealed)
        except OSError:
            temporary.unlink(missing_ok=True)
            raise
        self.older = None

    def _keep_before(self):
        """The version so far gets a second name: at no moment there is none. Without one (a file system that cannot) saving goes on."""
        second = self.before.with_suffix(".tmp")
        try:
            second.unlink(missing_ok=True)
            os.link(self.sealed, second)
            os.replace(second, self.before)
        except OSError:
            second.unlink(missing_ok=True)

    def _keep(self):
        """Write; what fails is remembered, the window says so and tries again (card a9fc3cdf)."""
        try:
            self._write()
            self.unsaved = None
        except OSError as error:
            self.unsaved = "voll" if error.errno in (errno.ENOSPC, errno.EDQUOT) else "anders"
        return self.unsaved is None

    def try_again(self):
        """Once more what could not be saved; True when it is on the disk now."""
        if self.unsaved is None:
            return True
        if self._keep():
            if self.path.exists():
                _wipe(self.path)
            return True
        return False

    def save(self):
        if self.problem is not None:
            self._refuse()
        else:
            self._note()
            if self._held:
                self._waits = True
                return
            self._keep()
        self._tell()

    def _tell(self):
        for listener in list(self.listeners):
            listener()

    def calendar(self, calendar_id):
        if calendar_id == holidays.CALENDAR:
            return {"id": holidays.CALENDAR, **self.holidays}
        return next((calendar for calendar in self.calendars if calendar["id"] == calendar_id), None)

    def is_read_only(self, calendar_id):
        return calendar_id == holidays.CALENDAR or self.problem is not None

    def set_holidays(self, **fields):
        """Show/hide (then "chosen"), color, Bundesland of the holiday calendar."""
        if "visible" in fields:
            fields["chosen"] = True
        self.holidays.update(fields)
        self.save()

    def visible_events(self):
        shown = {calendar["id"] for calendar in self.calendars if calendar.get("visible", True)}
        return [event for event in self.events if event.get("calendar") in shown]

    def occurrences(self, start, end):
        found = rules.occurrences(self.visible_events(), start, end)
        if self.holidays.get("visible", True):
            days = holidays.events(start, end - timedelta(days=1), self.holidays.get("state", ""))
            found = sorted(found + rules.occurrences(days, start, end), key=rules.sort_key)
        return found

    def set_visible(self, calendar_id, visible):
        if calendar_id == holidays.CALENDAR:
            self.set_holidays(visible=visible)
            return
        calendar = self.calendar(calendar_id)
        if calendar is not None:
            calendar["visible"] = visible
            self.save()

    # ---- calendars (sidebar: new, rename, color, delete) ----

    def add_calendar(self, name, color):
        calendar = {"id": uuid.uuid4().hex, "name": name, "color": color, "visible": True}
        self.calendars.append(calendar)
        self.save()
        return calendar

    def update_calendar(self, calendar_id, **fields):
        calendar = self.calendar(calendar_id)
        if calendar is not None:
            calendar.update(fields)
            self.save()

    def delete_calendar(self, calendar_id):
        """The calendar and its events (the sidebar asks first). The last one stays."""
        if len(self.calendars) <= 1:
            return False
        self.calendars = [calendar for calendar in self.calendars if calendar["id"] != calendar_id]
        self.events = [event for event in self.events if event.get("calendar") != calendar_id]
        self.save()
        return True

    def put(self, event):
        event.setdefault("id", uuid.uuid4().hex)
        self.events = [other for other in self.events if other["id"] != event["id"]] + [event]
        self.save()
        return event

    def delete(self, event_id):
        self.events = [event for event in self.events if event["id"] != event_id]
        self.save()


def demo_events(today=None):
    """Examples around today for screenshots and the first look (tools/demo-ubuntu.py) – never mixed
    into real data."""
    today = today or date.today()
    monday = today - timedelta(days=today.weekday())

    def at(day, hour, minute=0):
        return (datetime(day.year, day.month, day.day, hour, minute)).strftime("%Y-%m-%dT%H:%M")

    def d(offset):
        return monday + timedelta(days=offset)

    items = [
        ("arbeit", "Jour fixe Team", at(d(0), 9), at(d(0), 10), False, "FREQ=WEEKLY;BYDAY=MO", "Besprechungsraum 2"),
        ("arbeit", "Review Release 2.2", at(d(1), 10), at(d(1), 11, 30), False, None, ""),
        ("arbeit", "Kundentermin Müller", at(d(1), 11), at(d(1), 12), False, None, "Köln"),
        ("privat", "Zahnarzt", at(d(2), 8, 30), at(d(2), 9, 15), False, None, "Dr. Weber"),
        ("arbeit", "Mittag mit Jens", at(d(2), 12, 30), at(d(2), 13, 30), False, None, ""),
        ("familie", "Elternabend", at(d(3), 19), at(d(3), 20, 30), False, None, "Grundschule"),
        ("privat", "Laufen", at(d(4), 7), at(d(4), 8), False, "FREQ=WEEKLY;BYDAY=TU,FR", ""),
        ("familie", "Kino mit Mia", at(d(5), 20), at(d(5), 22, 15), False, None, "Cinedom"),
        ("familie", "Mias Geburtstag", d(9).isoformat(), d(10).isoformat(), True, "FREQ=YEARLY", ""),
        ("privat", "Urlaub Kreta", d(16).isoformat(), d(23).isoformat(), True, None, ""),
        ("arbeit", "Messe Köln", at(d(8), 9), at(d(10), 17), False, None, "Koelnmesse"),
        ("arbeit", "Sprint-Planung", at(d(14), 10), at(d(14), 12), False, "FREQ=WEEKLY;INTERVAL=2;BYDAY=MO", ""),
        ("privat", "Steuerberater", at(d(11), 16), at(d(11), 17), False, None, ""),
        ("familie", "Oma besuchen", at(d(6), 14), at(d(6), 17), False, None, ""),
        ("arbeit", "Tag der offenen Tür", d(-3).isoformat(), d(-2).isoformat(), True, None, ""),
        ("privat", "Wochenmarkt", at(d(5), 9), at(d(5), 10), False, "FREQ=WEEKLY;BYDAY=SA", ""),
        ("arbeit", "1:1 mit Sabine", at(d(3), 14), at(d(3), 14, 30), False, "FREQ=WEEKLY;BYDAY=TH", ""),
        ("arbeit", "Abgabe Konzept", d(4).isoformat(), d(5).isoformat(), True, None, ""),
    ]
    events = []
    for index, (calendar, title, start, end, all_day, rrule, place) in enumerate(items):
        event = {"id": f"demo{index}", "calendar": calendar, "title": title, "allDay": all_day, "start": start, "end": end}
        if rrule:
            event["rrule"] = rrule
        if place:
            event["location"] = place
        events.append(event)
    return events
