"""Making a calendar: it says that it lives on this computer only (card 511b4d11), has a button, and the white point is on the colour
that is taken (card fa61560e). Needs a window.   [BILDER=folder] python3 linux/tests/test_new_calendar.py"""
import os
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import cairo  # noqa: E402
import gi  # noqa: E402

gi.require_version("Gtk", "4.0")
gi.require_version("Adw", "1")
gi.require_version("Graphene", "1.0")
from gi.repository import Adw, Gdk, GLib, Graphene, Gtk  # noqa: E402

from lical import sidebar, theme  # noqa: E402

SAID = sidebar._("Liegt nur auf diesem Gerät. Geht es verloren, sind auch die Termine weg.")
Adw.init()
css = Gtk.CssProvider()
css.load_from_path(str(Path(sidebar.__file__).with_name("style.css")))
Gtk.StyleContext.add_provider_for_display(Gdk.Display.get_default(), css, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION)


def walk(widget, kind):
    if isinstance(widget, kind):
        yield widget
    child = widget.get_first_child()
    while child:
        yield from walk(child, kind)
        child = child.get_next_sibling()


def settle(seconds=0.4):
    end = time.time() + seconds
    while time.time() < end:
        GLib.MainContext.default().iteration(False)
        time.sleep(0.005)


class Store:
    problem = None

    def __init__(self):
        self.calendars, self.made = [{"id": "a", "name": "Privat", "color": "red"}], []

    def calendar(self, which):
        return {"id": which, "name": "Feiertage", "color": "orange"}

    def add_calendar(self, name, color):
        self.made.append((name, color))


store = Store()
side = sidebar.Sidebar(store)
window = Gtk.Window(child=side, default_width=228, default_height=640)
window.present()
settle()
shown = []


def in_a_window(_anchor, box):
    """In place of the popover: what is drawn in an open popover cannot be read back."""
    shown.append(Gtk.Window(child=box))
    shown[-1].popdown = shown[-1].close
    shown[-1].present()
    return shown[-1]


side.popover = in_a_window


def picture(widget, name):
    if os.environ.get("BILDER"):
        for _n in range(10):
            settle(0.2)
            snapshot = Gtk.Snapshot()
            Gtk.WidgetPaintable.new(widget).snapshot(snapshot, widget.get_width(), widget.get_height())
            if (node := snapshot.to_node()) is not None:
                area = Graphene.Rect().init(0, 0, widget.get_width(), widget.get_height())
                widget.get_native().get_renderer().render_texture(node, area).save_to_png(f"{os.environ['BILDER']}/{name}.png")
                return


def opened():
    side.new_calendar(side.heading)
    settle()
    box = shown[-1].get_child()
    return box, next(walk(box, Gtk.Entry)), next((b for b in walk(box, Gtk.Button) if b.get_label() == sidebar._("Hinzufügen")), None), list(walk(box, Gtk.DrawingArea))


def point(dots):
    """The colours whose dot is drawn with the white point, as the screen gets it."""
    with_point = []
    for name, dot in zip(theme.CALENDAR_COLORS, dots):
        paper = cairo.ImageSurface(cairo.FORMAT_ARGB32, 20, 20)
        for _n in range(30):                     # nothing to read while it is being drawn
            snapshot = Gtk.Snapshot()
            Gtk.WidgetPaintable.new(dot).snapshot(snapshot, 20, 20)
            if (node := snapshot.to_node()) is not None:
                break
            settle(0.1)
        node.draw(cairo.Context(paper))
        paper.flush()
        middle = paper.get_data()[10 * paper.get_stride() + 40:][:3]
        if min(middle) > 250:
            with_point.append(name)
    return with_point


def click(dot):
    dot.get_ancestor(Gtk.Button).emit("clicked")
    settle()


# the sentence, in the list and where one is made
assert [label.get_wrap() for label in walk(side, Gtk.Label) if label.get_label() == SAID] == [True], "not in the list"
assert side.measure(Gtk.Orientation.HORIZONTAL, -1)[1] <= 260, "the sentence makes the sidebar wide"
box, name, add, dots = opened()
assert len([label for label in walk(box, Gtk.Label) if label.get_label() == SAID]) == 1
assert box.measure(Gtk.Orientation.HORIZONTAL, -1)[1] < 420

# the point follows every choice
assert add is not None, "no button"
assert point(dots) == ["orange"], point(dots)
for colour in ("green", "purple", "mint"):
    click(dots[theme.CALENDAR_COLORS.index(colour)])
    assert point(dots) == [colour], (colour, point(dots))
buttons = [dot.get_ancestor(Gtk.ToggleButton) for dot in dots]
assert [b.get_tooltip_text() for b in buttons][:2] == [sidebar._("Rot"), sidebar._("Orange")] and len({b.get_tooltip_text() for b in buttons}) == 11

# the keyboard (card e6f68286): it reaches every colour, going there takes none, Space or Enter does; exactly one is taken, also when it is taken again
for button in buttons:
    assert button.grab_focus() and button.is_focus(), button.get_tooltip_text()
assert point(dots) == ["mint"]
buttons[0].grab_focus()
assert shown[-1].child_focus(Gtk.DirectionType.RIGHT) and buttons[1].is_focus() and point(dots) == ["mint"]
shown[-1].set_focus_visible(True)
picture(box, "farbe-tastatur")
buttons[1].activate()
settle()
assert point(dots) == ["orange"] and [b.get_active() for b in buttons].index(True) == 1
for _n in range(2):
    click(dots[theme.CALENDAR_COLORS.index("mint")])
    assert point(dots) == ["mint"] and [b.get_active() for b in buttons].count(True) == 1

# the button: only with a name, and one calendar however often one clicks
assert not add.get_sensitive()
name.set_text("   ")
name.emit("activate")
assert not add.get_sensitive() and store.made == []
name.set_text(" Verein ")
assert add.get_sensitive()
picture(box, "neuer-kalender")
add.emit("clicked")
add.emit("clicked")
name.emit("activate")
assert store.made == [("Verein", "mint")], store.made
settle()

# Enter still works
_box, name, _add, _dots = opened()
name.set_text("Chor")
name.emit("activate")
assert store.made[1:] == [("Chor", "orange")], store.made
settle()
picture(side, "kalenderliste")
print("ok – neuer Kalender: Hinweis, Farbpunkt, Knopf und Eingabetaste")
