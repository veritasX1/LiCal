"""The clock on screen (card 13cb929d): the now line moves with the minute, not up to a minute late, and „today“ changes at midnight."""

import time

from gi.repository import GLib


def wait_ms(now):
    """Until just after the next full minute."""
    return int((60 - now % 60) * 1000) + 20


def every_minute(widget, function):
    """Calls function at every full minute while widget is on screen, and at once when it comes back (window opened again)."""
    timer = [0]

    def tick():
        timer[0] = GLib.timeout_add(wait_ms(time.time()), tick)
        function()
        return False

    def stop(_widget):
        if timer[0]:
            GLib.source_remove(timer[0])
            timer[0] = 0
    widget.connect("map", lambda _w: timer[0] or tick())
    widget.connect("unmap", stop)


def every_day(widget, function):
    """Calls function when the date changed since the last look."""
    seen = [time.localtime()[:3]]

    def look():
        today = time.localtime()[:3]
        if today != seen[0]:
            seen[0] = today
            function()
    every_minute(widget, look)
