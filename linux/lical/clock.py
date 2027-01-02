"""Times as the computer shows them (card ab8fe819): 14:51 or 2:51 PM, as chosen in GNOME's settings. Only for the eyes – what is
stored stays 24 hours. The same cases as on Android (Clock.kt): shared/cases/clock.json."""

import re

_settings = None


def twelve():
    global _settings
    if _settings is None:
        try:
            from gi.repository import Gio
            source = Gio.SettingsSchemaSource.get_default()
            schema = source and source.lookup("org.gnome.desktop.interface", True)
            _settings = Gio.Settings.new("org.gnome.desktop.interface") if schema and schema.has_key("clock-format") else False
        except (ImportError, ValueError):
            _settings = False
    return bool(_settings) and _settings.get_string("clock-format") == "12h"


def watch(changed):
    """changed() whenever the person switches between 12 and 24 hours."""
    twelve()
    if _settings:
        _settings.connect("changed::clock-format", lambda *_a: changed())


def _half(at):
    return "AM" if at.hour < 12 else "PM"


def bare(at):
    """Without AM and PM: beside the red line of now, where the hours around it say it."""
    return f"{(at.hour + 11) % 12 + 1}:{at.minute:02d}" if twelve() else f"{at.hour:02d}:{at.minute:02d}"


def text(at):
    return bare(at) + ("\u00a0" + _half(at) if twelve() else "")


def span(start, end, between="–"):
    """"1:00–2:00 PM": the half of the day is said once if it is the same."""
    return (bare(start) if twelve() and _half(start) == _half(end) else text(start)) + between + text(end)


def hour(value):
    """A full hour beside the lines of a day."""
    return f"{(value + 11) % 12 + 1}\u00a0{'AM' if value < 12 else 'PM'}" if twelve() else f"{value:02d}:00"


def parse(words):
    """9:30, 09.30, 930, 9, 2:51 PM, 2pm → (hour, minute), whatever is chosen; None: no time."""
    match = re.match(r"^(\d{1,2})(?::?(\d{2}))?\s*([ap]m)?$", words.strip().replace(".", ":"), re.IGNORECASE)
    if not match:
        return None
    hours, minutes, half = int(match.group(1)), int(match.group(2) or 0), (match.group(3) or "").lower()
    if minutes > 59 or hours > 23 or half and not 1 <= hours <= 12:
        return None
    return (hours % 12 + (12 if half == "pm" else 0) if half else hours), minutes
