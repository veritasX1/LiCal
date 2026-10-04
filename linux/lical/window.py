"""The main window like macOS Calendar: toolbar (sidebar, new event | Tag Woche Monat Jahr | search),
sidebar with calendars and a small month, and the view with its large title and ‹ Heute ›."""

from datetime import date, timedelta

import gi

gi.require_version("Gtk", "4.0")
gi.require_version("Adw", "1")
from gi.repository import Adw, GLib, Gtk

import uuid
from datetime import datetime

from . import editing, rules, theme
from .inspector import Inspector, ask_delete
from .month_view import MonthView
from .sidebar import Sidebar
from .timeline_view import TimelineView
from .year_view import YearView

MODES = (("day", "Tag"), ("week", "Woche"), ("month", "Monat"), ("year", "Jahr"))


class Segmented(Gtk.Box):
    """A segmented control like Apple's: a gray capsule, the chosen segment a raised white pill."""

    def __init__(self, items, on_change):
        super().__init__(css_classes=["lical-segmented"], valign=Gtk.Align.CENTER)
        self.buttons = {}
        self.on_change = on_change
        for key, label in items:
            button = Gtk.Button(label=label, css_classes=["lical-segment"])
            button.connect("clicked", lambda _b, key=key: self.select(key, notify=True))
            self.append(button)
            self.buttons[key] = button

    def select(self, key, notify=False):
        for other, button in self.buttons.items():
            if other == key:
                button.add_css_class("selected")
            else:
                button.remove_css_class("selected")
        if notify:
            self.on_change(key)


class Chevron(Gtk.DrawingArea):
    """A thin chevron like Apple's (the icon theme's arrows look like angle brackets)."""

    def __init__(self, direction):
        super().__init__(content_width=12, content_height=12, valign=Gtk.Align.CENTER, halign=Gtk.Align.CENTER)
        self.direction = direction
        self.set_draw_func(self.draw)

    def draw(self, _area, cr, width, height):
        color = self.get_color()
        cr.set_source_rgba(color.red, color.green, color.blue, color.alpha)
        cr.set_line_width(1.7)
        cr.set_line_cap(1)
        cr.set_line_join(1)
        x = width / 2 + (1 if self.direction < 0 else -1)
        cr.move_to(x - 2.5 * self.direction, height / 2 - 5)
        cr.line_to(x + 2.5 * self.direction, height / 2)
        cr.line_to(x - 2.5 * self.direction, height / 2 + 5)
        cr.stroke()


def glass_button(icon, tooltip):
    button = Gtk.Button(icon_name=icon, css_classes=["lical-glass", "circular"], tooltip_text=tooltip, valign=Gtk.Align.CENTER)
    button.update_property([Gtk.AccessibleProperty.LABEL], [tooltip])
    return button


class CalendarWindow(Adw.ApplicationWindow):
    def __init__(self, application, store):
        super().__init__(application=application, title="LiCal", default_width=1240, default_height=820)
        self.store = store
        self.mode = "month"
        self.day = date.today()

        header = Adw.HeaderBar(css_classes=["lical-toolbar"])
        self.sidebar_button = Gtk.ToggleButton(icon_name="sidebar-show-symbolic", active=True, css_classes=["lical-glass", "circular"],
                                               tooltip_text="Kalenderliste", valign=Gtk.Align.CENTER)
        header.pack_start(self.sidebar_button)
        new = glass_button("list-add-symbolic", "Neuer Termin")
        new.connect("clicked", lambda _b: self.create_event(self.day))
        header.pack_start(new)
        self.segmented = Segmented(MODES, self.set_mode)
        header.set_title_widget(self.segmented)
        header.pack_end(glass_button("system-search-symbolic", "Suchen"))

        self.sidebar = Sidebar(store)
        self.sidebar.connect("day-selected", lambda _s, day: self.go_to(day))
        self.sidebar_button.connect("toggled", lambda button: self.sidebar.set_visible(button.get_active()))

        # Title row: "Oktober 2026" (month bold, year regular) and ‹ Heute ›.
        self.title = Gtk.Label(xalign=0, hexpand=True, css_classes=["lical-title"], use_markup=True)
        navigation = Gtk.Box(css_classes=["lical-nav"], valign=Gtk.Align.CENTER, spacing=6)
        back = Gtk.Button(child=Chevron(-1), css_classes=["lical-glass", "circular", "lical-small"], tooltip_text="Zurück")
        today = Gtk.Button(label="Heute", css_classes=["lical-glass", "lical-pill"], tooltip_text="Zu heute")
        forward = Gtk.Button(child=Chevron(1), css_classes=["lical-glass", "circular", "lical-small"], tooltip_text="Weiter")
        back.connect("clicked", lambda _b: self.step(-1))
        forward.connect("clicked", lambda _b: self.step(1))
        today.connect("clicked", lambda _b: self.go_to(date.today()))
        for button in (back, today, forward):
            navigation.append(button)
        title_row = Gtk.Box(css_classes=["lical-title-row"])
        title_row.append(self.title)
        title_row.append(navigation)

        self.month_view = MonthView(store)
        self.month_view.connect("month-changed", lambda _v, step: self.step(step))
        self.month_view.connect("day-selected", lambda _v, day: self.select_day(day))
        self.stack = Gtk.Stack(transition_type=Gtk.StackTransitionType.CROSSFADE, transition_duration=120)
        self.stack.add_named(self.month_view, "month")
        self.week_view = TimelineView(store, days=7)
        self.day_view = TimelineView(store, days=1)
        self.year_view = YearView(store)
        for view in (self.week_view, self.day_view):
            view.connect("day-selected", lambda _v, day: (self.go_to(day), self.set_mode("day")))
        self.year_view.connect("day-activated", lambda _v, day: (self.go_to(day), self.set_mode("day")))
        self.year_view.connect("month-activated", lambda _v, day: (self.go_to(day), self.set_mode("month")))
        self.year_view.connect("year-changed", lambda _v, step: self.step(step))
        self.month_view.connect("day-activated", lambda _v, day: self.create_event(day))
        self.month_view.connect("more-activated", lambda _v, day: (self.go_to(day), self.set_mode("day")))
        for view in (self.month_view, self.week_view, self.day_view):
            view.connect("event-opened", lambda view, item, _area: self.open_inspector(view, item))
        for view in (self.week_view, self.day_view):
            view.connect("slot-activated", lambda _v, moment: self.create_event(moment.date(), moment.hour))
        keys = Gtk.EventControllerKey()
        keys.connect("key-pressed", self.on_key)
        self.add_controller(keys)
        self.stack.add_named(self.week_view, "week")
        self.stack.add_named(self.day_view, "day")
        self.stack.add_named(self.year_view, "year")

        content = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, css_classes=["lical-content"], hexpand=True)
        content.append(title_row)
        content.append(self.stack)
        content.set_hexpand(True)
        body = Gtk.Box()
        body.append(self.sidebar)
        body.append(content)
        view = Adw.ToolbarView(content=body)
        view.add_top_bar(header)
        self.set_content(view)
        store.listeners.append(self.refresh)
        # Dark appearance: a class on the window (the CSS media query does not follow Adwaita's switch).
        Adw.StyleManager.get_default().connect("notify::dark", lambda *_a: self.follow_appearance())
        self.follow_appearance()
        self.set_mode("month")

    def follow_appearance(self):
        if Adw.StyleManager.get_default().get_dark():
            self.add_css_class("lical-dark")
        else:
            self.remove_css_class("lical-dark")
        self.refresh()

    def set_mode(self, mode):
        self.mode = mode
        self.segmented.select(mode)
        self.stack.set_visible_child_name(mode)
        self.refresh()

    def step(self, direction):
        if self.mode == "month":
            self.day = rules.add_months(self.day.replace(day=1), direction)
        elif self.mode == "year":
            self.day = self.day.replace(year=self.day.year + direction)
        elif self.mode == "week":
            self.day += timedelta(days=7 * direction)
        else:
            self.day += timedelta(days=direction)
        self.refresh()

    # ---- events: open, create, delete ----

    def current_view(self):
        return {"month": self.month_view, "week": self.week_view, "day": self.day_view}.get(self.mode)

    def open_inspector(self, view, item):
        """The inspector next to the event, as on the Mac (the arrow points at it)."""
        from gi.repository import Gdk
        area = view.area_of(item["key"]) if view is not None else None
        if area is None:
            return
        if len(area) == 5:  # timeline: (in_header, x, y, w, h)
            in_header, x, y, w, h = area
            target = view.header if in_header else view.body
        else:
            x, y, w, h = area
            target = view
        inspector = Inspector(self, self.store, item)
        inspector.set_parent(target)
        inspector.set_pointing_to(Gdk.Rectangle(x=int(x), y=int(y), width=int(w), height=int(h)))
        inspector.set_position(Gtk.PositionType.RIGHT)
        inspector.connect("closed", lambda popover: GLib.idle_add(lambda: popover.unparent() and False))
        inspector.popup()
        self.inspector = inspector
        if not item.get("title") or item.get("title") == "Neuer Termin":
            inspector.title.grab_focus()
            inspector.title.select_region(0, -1)

    def create_event(self, day, hour=None):
        """＋ or a double click: "Neuer Termin" in the first visible calendar, then straight into the inspector."""
        calendar = next((c["id"] for c in self.store.calendars if c.get("visible", True)), self.store.calendars[0]["id"])
        event = editing.new_event(day, datetime.now(), calendar, uuid.uuid4().hex, hour)
        self.store.put(event)
        if self.mode == "year":
            self.go_to(day)
            self.set_mode("day")
        else:
            self.go_to(day)
        view = self.current_view()
        key = f"{event['id']}@{event['start']}"
        item = next((i for i in self.store.occurrences(day, day + timedelta(days=1)) if i["key"] == key), None)

        if view is None or item is None:
            return
        view.selected_key = key
        view.selected_item = item
        tries = {"left": 40}

        def open_when_drawn():
            # The inspector points at the event, so wait until the view has drawn it.
            tries["left"] -= 1
            if view.area_of(key) is None and tries["left"] > 0:
                return True
            self.open_inspector(view, item)
            return False
        GLib.timeout_add(25, open_when_drawn)

    def delete_occurrence(self, event_id, occurrence_start):
        series = next((event for event in self.store.events if event["id"] == event_id), None)
        if series is None:
            return
        if not series.get("rrule"):
            self.store.delete(event_id)
            return

        def choice(response):
            if response == "one":
                self.store.put(editing.skip_occurrence(series, occurrence_start))
            elif response == "all":
                self.store.delete(event_id)
        self.delete_dialog = ask_delete(self, series.get("title", ""), choice)

    def on_key(self, _controller, keyval, _code, _state):
        from gi.repository import Gdk
        view = self.current_view()
        item = getattr(view, "selected_item", None) if view is not None else None
        focus = self.get_focus()
        if isinstance(focus, (Gtk.Text, Gtk.TextView, Gtk.Entry)):
            return False
        if item and keyval in (Gdk.KEY_Delete, Gdk.KEY_BackSpace):
            self.delete_occurrence(item["id"], item["start"])
            return True
        if item and keyval in (Gdk.KEY_Return, Gdk.KEY_KP_Enter):
            self.open_inspector(view, item)
            return True
        return False

    def go_to(self, day):
        self.day = day
        self.month_view.selected_day = day
        self.refresh()

    def select_day(self, day):
        self.day = day
        self.sidebar.mini.show(day)

    def refresh(self):
        month = theme.MONTHS[self.day.month - 1]
        if self.mode == "year":
            self.title.set_markup(f"<b>{self.day.year}</b>")
        elif self.mode == "day":
            self.title.set_markup(f"<b>{self.day.day}. {month}</b> {self.day.year}  "
                                  f"<span size='60%' foreground='#8e8e93'>{theme.WEEKDAYS_LONG[self.day.weekday()]}</span>")
        else:
            self.title.set_markup(f"<b>{month}</b> {self.day.year}")
        self.month_view.show_month(self.day)
        self.week_view.show_day(self.day)
        self.day_view.show_day(self.day)
        self.year_view.show_year(self.day.year)
        self.sidebar.mini.show(self.day)
        self.sidebar.refresh()
