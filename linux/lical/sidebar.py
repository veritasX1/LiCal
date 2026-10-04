"""The sidebar like macOS Calendar: the calendars with colored check boxes (click: show/hide), and a
small month at the bottom to jump to a day."""

from datetime import date, timedelta

import gi

gi.require_version("Gtk", "4.0")
from gi.repository import GObject, Gtk

from . import rules, theme


class CalendarCheck(Gtk.DrawingArea):
    """A rounded check box in the calendar's color (filled with a white tick when shown)."""

    def __init__(self, color_name, active):
        super().__init__(content_width=16, content_height=16, valign=Gtk.Align.CENTER)
        self.color_name = color_name
        self.active = active
        self.set_draw_func(self.draw)

    def draw(self, _area, cr, width, height):
        color = theme.system(self.color_name)
        theme.rounded(cr, 1, 1, 14, 14, 3.5)
        if self.active:
            cr.set_source_rgb(*color)
            cr.fill()
            cr.set_source_rgb(1, 1, 1)
            cr.set_line_width(1.8)
            cr.set_line_cap(1)
            cr.set_line_join(1)
            cr.move_to(4.3, 8.2)
            cr.line_to(6.9, 10.8)
            cr.line_to(11.7, 5.2)
            cr.stroke()
        else:
            cr.set_source_rgb(*color)
            cr.set_line_width(1.5)
            theme.rounded(cr, 1.75, 1.75, 12.5, 12.5, 3)
            cr.stroke()


class MiniMonth(Gtk.DrawingArea):
    """The small month at the bottom of the sidebar: ‹ Oktober 2026 ›, weekday letters, days."""
    __gsignals__ = {"day-selected": (GObject.SignalFlags.RUN_FIRST, None, (object,))}

    def __init__(self):
        super().__init__(content_height=196)
        self.month = date.today().replace(day=1)
        self.selected = date.today()
        self.areas = []
        self.set_draw_func(self.draw)
        click = Gtk.GestureClick()
        click.connect("pressed", self.on_pressed)
        self.add_controller(click)

    def show(self, day):
        self.selected = day
        self.month = day.replace(day=1)
        self.queue_draw()

    def draw(self, _area, cr, width, height):
        palette = theme.Palette()
        self.areas = []
        theme.text(cr, f"{theme.MONTHS[self.month.month - 1]} {self.month.year}", width / 2, 4, 13, palette.label, weight=600, align="center")
        for direction, x in ((-1, 14), (1, width - 14)):
            cr.set_source_rgb(*palette.secondary)
            cr.set_line_width(1.6)
            cr.set_line_cap(1)
            cr.move_to(x + 2.5 * direction * -1, 8)
            cr.line_to(x + 2.5 * direction, 12.5)
            cr.line_to(x + 2.5 * direction * -1, 17)
            cr.stroke()
            self.areas.append(("month", direction, x - 12, 0, 24, 24))
        column = (width - 8) / 7
        for index, letter in enumerate(theme.WEEKDAYS_LETTER):
            theme.text(cr, letter, 4 + column * index + column / 2, 30, 10.5, palette.secondary, weight=500, align="center")
        today = date.today()
        for row, week in enumerate(rules.month_weeks(self.month.year, self.month.month)):
            for index, day in enumerate(week):
                cx = 4 + column * index + column / 2
                cy = 56 + row * 23
                color = palette.label if day.month == self.month.month else palette.tertiary
                weight = 500
                if day == today:
                    cr.set_source_rgb(*palette.red)
                    theme.circle(cr, cx, cy, 10)
                    cr.fill()
                    color, weight = palette.today_text, 600
                elif day == self.selected:
                    cr.set_source_rgba(*palette.label, 0.12)
                    theme.circle(cr, cx, cy, 10)
                    cr.fill()
                theme.text(cr, str(day.day), cx, cy - 7.5, 11.5, color, weight=weight, align="center", tabular=True)
                self.areas.append(("day", day, cx - column / 2, cy - 11, column, 22))

    def on_pressed(self, _gesture, _presses, x, y):
        for kind, payload, ax, ay, aw, ah in self.areas:
            if ax <= x < ax + aw and ay <= y < ay + ah:
                if kind == "month":
                    self.month = (self.month + timedelta(days=32 * payload)).replace(day=1) if payload > 0 else (self.month - timedelta(days=1)).replace(day=1)
                    self.queue_draw()
                else:
                    self.selected = payload
                    self.queue_draw()
                    self.emit("day-selected", payload)
                return


class Sidebar(Gtk.Box):
    __gsignals__ = {"day-selected": (GObject.SignalFlags.RUN_FIRST, None, (object,))}

    def __init__(self, store):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, css_classes=["lical-sidebar"], width_request=228, hexpand=False)
        self.store = store
        self.list = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=1, vexpand=True)
        scroller = Gtk.ScrolledWindow(child=self.list, vexpand=True, hscrollbar_policy=Gtk.PolicyType.NEVER)
        self.append(scroller)
        self.mini = MiniMonth()
        self.mini.set_margin_start(10)
        self.mini.set_margin_end(10)
        self.mini.set_margin_bottom(10)
        self.mini.connect("day-selected", lambda _m, day: self.emit("day-selected", day))
        self.append(self.mini)
        self.refresh()

    def refresh(self):
        child = self.list.get_first_child()
        while child is not None:
            following = child.get_next_sibling()
            self.list.remove(child)
            child = following
        heading = Gtk.Label(label="Auf diesem Computer", xalign=0, css_classes=["lical-sidebar-heading"])
        self.list.append(heading)
        for calendar in self.store.calendars:
            self.list.append(self.calendar_row(calendar))

    def calendar_row(self, calendar):
        row = Gtk.Box(spacing=8, css_classes=["lical-sidebar-row"])
        check = CalendarCheck(calendar["color"], calendar.get("visible", True))
        row.append(check)
        row.append(Gtk.Label(label=calendar["name"], xalign=0, hexpand=True, ellipsize=3))
        click = Gtk.GestureClick()

        def toggle(*_args):
            check.active = not check.active
            check.queue_draw()
            self.store.set_visible(calendar["id"], check.active)
        click.connect("released", toggle)
        row.add_controller(click)
        row.set_tooltip_text("Ein- oder ausblenden")
        return row
