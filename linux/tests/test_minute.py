"""Card 13cb929d: the now line moves with the minute and lies in sight when the day opens, also in the evening.   python3 tests/test_minute.py"""

import os
import sys
import tempfile
import time
from datetime import datetime
from pathlib import Path

os.environ["XDG_DATA_HOME"] = os.environ["XDG_CONFIG_HOME"] = os.environ["XDG_CACHE_HOME"] = tempfile.mkdtemp(prefix="lical-test-")
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import gi  # noqa: E402

gi.require_version("Gtk", "4.0")
from gi.repository import GLib, Gtk  # noqa: E402

from lical import minute, timeline_view  # noqa: E402

assert minute.wait_ms(120.0) == 60020 and minute.wait_ms(179.5) == 520
Gtk.init()


def settle(seconds):
    end = time.time() + seconds
    while time.time() < end:
        GLib.MainContext.default().iteration(False)
        time.sleep(0.005)


calls = []
minute.wait_ms = lambda now: 100          # a minute lasts 0,1 s here
area = Gtk.DrawingArea()
minute.every_minute(area, lambda: calls.append(1))
window = Gtk.Window(child=area)
window.present()
for _ in range(100):          # until the window is there
    settle(0.1)
    if calls:
        break
calls.clear()
settle(1)
assert 5 <= len(calls) <= 11, calls
window.set_visible(False)
settle(0.2)
seen = len(calls)
settle(0.5)
assert len(calls) == seen          # nothing runs behind a closed window
window.set_visible(True)
settle(1.5)
assert len(calls) > seen


class Clock(datetime):
    hour_now = 0

    @classmethod
    def now(cls, tz=None):
        return cls.today().replace(hour=cls.hour_now, minute=40)


class Store:
    def occurrences(self, first, end):
        return []


timeline_view.datetime = Clock
minute.wait_ms = lambda now: 60000
for hour in (3, 9, 14, 20, 23):
    Clock.hour_now = hour
    view = timeline_view.TimelineView(Store(), days=1)
    window = Gtk.Window(child=view, default_width=500, default_height=420)
    view.show_day(datetime.today().date())
    window.present()
    adjustment = view.scroller.get_vadjustment()
    for _ in range(50):
        settle(0.1)
        if adjustment.get_page_size() > 1 and view.get_mapped():
            break
    settle(0.3)
    line = (hour + 40 / 60) * timeline_view.HOUR - adjustment.get_value()
    assert 0 < line < adjustment.get_page_size() - 10, (hour, line, adjustment.get_page_size())
    window.destroy()
print("ok – Jetzt-Linie")
