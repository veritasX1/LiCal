"""Card 33194901: the real window while the keyring is locked – ＋, a double click, a new calendar and a file are answered with the reason, nothing
new stands in the calendar, and what can be read is only to read. Pictures with --shots <folder>."""

import json
import os
import sys
import tempfile
import time
from datetime import date
from pathlib import Path

SCRATCH = tempfile.mkdtemp(prefix="lical-test-")
os.environ["XDG_DATA_HOME"] = os.environ["XDG_CONFIG_HOME"] = os.environ["XDG_CACHE_HOME"] = SCRATCH
os.environ["LICAL_SCHLUESSEL"] = "prozess"
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import gi  # noqa: E402

gi.require_version("Gtk", "4.0")
gi.require_version("Adw", "1")
gi.require_version("Graphene", "1.0")
from gi.repository import GLib, Graphene, Gtk  # noqa: E402

from lical import app as app_module, store as store_module  # noqa: E402

SHOTS = Path(sys.argv[sys.argv.index("--shots") + 1]) if "--shots" in sys.argv else None


def settle(seconds=0.5):
    end = time.time() + seconds
    while time.time() < end:
        GLib.MainContext.default().iteration(False)
        time.sleep(0.005)


def shot(window, name):
    if SHOTS is None:
        return
    SHOTS.mkdir(parents=True, exist_ok=True)
    snapshot = Gtk.Snapshot()
    Gtk.WidgetPaintable.new(window).snapshot(snapshot, window.get_width(), window.get_height())
    node = snapshot.to_node()
    if node is not None:
        window.get_renderer().render_texture(node, Graphene.Rect().init(0, 0, window.get_width(), window.get_height())).save_to_png(str(SHOTS / name))


class Test(app_module.Application):
    def do_activate(self):
        try:
            self.run_checks()
            print("ok – gesperrte Termine (Ubuntu)")
            code = 0
        except Exception:
            import traceback
            traceback.print_exc()
            code = 1
        sys.stdout.flush()
        os._exit(code)

    def run_checks(self):
        path = Path(SCRATCH) / "kalender.json"
        path.write_text(json.dumps({"version": 1, "calendars": store_module.DEFAULT_CALENDARS, "events": [
            {"id": "z", "calendar": "privat", "title": "Zahnarzt", "allDay": False, "location": "Husum", "start": f"{date.today()}T09:00", "end": f"{date.today()}T10:00"}]}))
        was = path.read_bytes()
        store_module.vault.process_key = lambda: None
        self.store = store_module.Store(path)
        app_module.Application.do_activate(self)
        window = self.get_active_window()
        settle(1)
        assert window.problem_dialog.get_body() == self.store.problem
        shot(window, "gesperrt-hinweis.png")
        for name, attempt in (("plus", window.show_quick_add), ("doppelklick", lambda: window.create_event(date.today(), 10)),
                              ("kalender", window.new_calendar), ("datei", lambda: window.ask_import("BEGIN:VCALENDAR", "probe.ics"))):
            window.problem_dialog.force_close()
            settle()
            assert window.problem_dialog is None, name
            attempt()
            settle()
            assert window.problem_dialog is not None, name
        window.problem_dialog.force_close()
        settle()
        assert [e["title"] for e in self.store.events] == ["Zahnarzt"] and len(self.store.calendars) == len(store_module.DEFAULT_CALENDARS)
        window.set_mode("week")
        settle()
        item = next(i for i in self.store.occurrences(date.today(), date.fromordinal(date.today().toordinal() + 1)) if i["title"] == "Zahnarzt")
        window.open_inspector(window.current_view(), item)
        settle()
        said = []

        def read(widget):
            if isinstance(widget, Gtk.Label):
                said.append(widget.get_label())
            child = widget.get_first_child()
            while child:
                read(child)
                child = child.get_next_sibling()
        read(window.inspector)
        assert "Zahnarzt" in said and "Husum" in said and any(text.endswith("· nur lesen") and "bundesweit" not in text for text in said), said
        assert any("9:00" in text and "10:00" in text for text in said), said
        shot(window, "gesperrt-termin.png")
        assert path.read_bytes() == was and not store_module.sealed_path(path).exists()


Test(None, application_id="de.lisoftware.lical.test.gesperrt").run([])
