"""LiCal for Ubuntu – a calendar in the look and feel of Apple's Calendar (card 93f6a101)."""

import sys
from pathlib import Path

import gi

gi.require_version("Gtk", "4.0")
gi.require_version("Adw", "1")
from gi.repository import Adw, Gdk, Gio, Gtk

from . import theme  # noqa: F401  (registers the font)
from .store import Store
from .window import CalendarWindow

APP_ID = "io.github.veritasx1.LiCal"


def load_css():
    provider = Gtk.CssProvider()
    provider.load_from_path(str(Path(__file__).resolve().parent / "style.css"))
    Gtk.StyleContext.add_provider_for_display(Gdk.Display.get_default(), provider, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION)


class Application(Adw.Application):
    def __init__(self, store=None, application_id=APP_ID):
        super().__init__(application_id=application_id, flags=Gio.ApplicationFlags.DEFAULT_FLAGS)
        self.store = store
        self.new_event = "--neuer-termin" in sys.argv

    def do_activate(self):
        window = self.get_active_window()
        if window is None:
            load_css()
            window = CalendarWindow(self, self.store or Store())
        window.present()
        if self.new_event:
            self.new_event = False
            from gi.repository import GLib
            GLib.timeout_add(300, lambda: window.show_quick_add() and False)


def main():
    """LICAL_DEMO=1: a look with example events in a temporary folder – real data stays untouched.
    --icon: only renew the launcher icon (today's date); --neuer-termin: open with ＋."""
    import os
    if "--icon" in sys.argv:
        from . import icon
        icon.update()
        return 0
    try:
        from . import icon
        icon.update()
    except Exception as error:
        print("LiCal: Icon nicht erneuert:", error)
    store = None
    if os.environ.get("LICAL_DEMO") == "1":
        import tempfile
        from datetime import date
        from .store import demo_events
        store = Store(Path(tempfile.mkdtemp(prefix="lical-demo-")) / "kalender.json")
        store.events = demo_events(date.today())
        store.save()
        return Application(store, application_id=APP_ID + ".Demo").run(sys.argv[:1])
    return Application(store).run([arg for arg in sys.argv if arg != "--neuer-termin"])
