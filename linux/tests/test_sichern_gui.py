"""Card a9fc3cdf in the real window: the bar while LiCal cannot save, the question when closing, the last good version. Pictures with --shots."""

import errno
import os
import sys
import tempfile
import time
from pathlib import Path

SCRATCH = tempfile.mkdtemp(prefix="lical-test-")
os.environ["XDG_DATA_HOME"] = os.environ["XDG_CONFIG_HOME"] = os.environ["XDG_CACHE_HOME"] = SCRATCH
os.environ["LICAL_SCHLUESSEL"] = "prozess"
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import gi  # noqa: E402

gi.require_version("Gtk", "4.0")
gi.require_version("Adw", "1")
from gi.repository import GLib, Gtk  # noqa: E402

from lical import app as app_module, store as store_module  # noqa: E402

SHOTS = Path(sys.argv[sys.argv.index("--shots") + 1]) if "--shots" in sys.argv else None


def settle(seconds=0.4):
    context = GLib.MainContext.default()
    end = time.time() + seconds
    while time.time() < end:
        context.iteration(False)
        time.sleep(0.005)


def shot(window, name):
    if SHOTS:
        paintable = Gtk.WidgetPaintable.new(window)
        snapshot = Gtk.Snapshot()
        paintable.snapshot(snapshot, window.get_width(), window.get_height())
        window.get_native().get_renderer().render_texture(snapshot.to_node(), None).save_to_png(str(SHOTS / name))


def event(title):
    return {"id": title, "calendar": "privat", "title": title, "allDay": False, "start": "2027-01-04T09:00", "end": "2027-01-04T10:00"}


class App(app_module.Application):
    error = None

    def do_activate(self):
        app_module.Application.do_activate(self)
        GLib.idle_add(self.run_checks)

    def run_checks(self):
        try:
            self.checks()
        except BaseException as error:
            self.error = error
        finally:
            os.fsync = REAL
            self.quit()
        return False

    def checks(self):
        window = self.get_active_window()
        store = window.store
        settle()
        # the newest file was damaged: said with its time, „OK“ saves what is shown
        assert "letzten guten Stand geöffnet, von heute um " in window.older_dialog.get_body(), window.older_dialog.get_body()
        shot(window, "ubuntu-letzter-stand.png")
        window.older_dialog.emit("response", "ok")
        window.older_dialog.force_close()
        settle()
        assert store.older is None and store_module.Store(store.path).older is None
        assert not window.unsaved_bar.get_revealed()
        window.SAVE_AGAIN_SECONDS = 1
        os.fsync = full
        store.put(event("Elternabend"))
        settle()
        assert window.unsaved_bar.get_revealed() and window.unsaved_bar.get_title().startswith("Der Speicher ist voll.") and not window.unsaved_bar.get_button_label()
        shot(window, "ubuntu-nicht-gesichert.png")
        # closing asks, „Offen lassen“ keeps it
        window.close()
        settle()
        assert window.closing_dialog.get_heading() == "LiCal trotzdem schließen?" and window.closing_dialog.get_default_response() == "stay"
        shot(window, "ubuntu-trotzdem-schliessen.png")
        window.closing_dialog.emit("response", "stay")
        window.closing_dialog.force_close()
        settle()
        assert window.get_visible() and window.unsaved_bar.get_revealed()
        # room again: saved by itself, the bar goes
        os.fsync = REAL
        settle(1.6)
        assert not window.unsaved_bar.get_revealed() and [e["title"] for e in store_module.Store(store.path).events] == ["Zahnarzt", "Elternabend"]
        # another reason: a button
        os.fsync = broken
        store.put(event("Kino"))
        settle()
        assert window.unsaved_bar.get_button_label() == "Noch einmal"
        os.fsync = REAL
        window.unsaved_bar.emit("button-clicked")
        settle()
        assert not window.unsaved_bar.get_revealed() and len(store_module.Store(store.path).events) == 3
        # „Trotzdem schließen“ closes
        os.fsync = full
        store.put(event("Konzert"))
        window.close()
        settle()
        window.closing_dialog.emit("response", "close")
        window.closing_dialog.force_close()
        settle()
        assert not window.get_visible()


REAL = os.fsync


def full(_fd):
    raise OSError(errno.ENOSPC, "voll")


def broken(_fd):
    raise OSError(errno.EIO, "kaputt")


def main():
    store = store_module.Store()
    store.put(event("Zahnarzt"))
    store.put(event("weg"))
    store.sealed.write_bytes(b"kaputt")
    app = App(application_id="io.github.veritasx1.LiCalSichernTest")
    app.run([])
    if app.error:
        raise app.error
    print("ok – Hinweis, Nachfrage beim Schließen, letzter guter Stand")


if __name__ == "__main__":
    main()
