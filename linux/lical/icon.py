"""LiCal's icon like Apple's Calendar: a white rounded square with today's weekday in red and the day
of the month large below it. Rewritten at every start and by a daily timer (install.sh), so the
launcher always shows today."""

import subprocess
from datetime import date
from pathlib import Path
import os

APP_ID = "io.github.veritasx1.LiCal"
WEEKDAYS = ("MO", "DI", "MI", "DO", "FR", "SA", "SO")


def svg(day=None):
    day = day or date.today()
    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 512 512">
  <defs>
    <linearGradient id="face" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0" stop-color="#ffffff"/>
      <stop offset="1" stop-color="#f1f1f4"/>
    </linearGradient>
    <filter id="shadow" x="-10%" y="-10%" width="120%" height="125%">
      <feDropShadow dx="0" dy="6" stdDeviation="9" flood-color="#000000" flood-opacity="0.22"/>
    </filter>
  </defs>
  <rect x="40" y="36" width="432" height="432" rx="96" fill="url(#face)" filter="url(#shadow)"/>
  <text x="256" y="168" text-anchor="middle" font-family="Inter, Ubuntu Sans, sans-serif" font-size="92" font-weight="600"
        fill="#ff3b30" letter-spacing="2">{WEEKDAYS[day.weekday()]}</text>
  <text x="256" y="388" text-anchor="middle" font-family="Inter, Ubuntu Sans, sans-serif" font-size="236" font-weight="300"
        fill="#1c1c1e" letter-spacing="-8">{day.day}</text>
</svg>
"""


def data_home():
    return Path(os.environ.get("XDG_DATA_HOME") or Path.home() / ".local" / "share")


def update(day=None):
    """Write today's icon into the user's icon theme (only if the launcher is installed)."""
    base = data_home() / "icons" / "hicolor"
    target = base / "scalable" / "apps" / f"{APP_ID}.svg"
    if not (data_home() / "applications" / f"{APP_ID}.desktop").exists():
        return False
    text = svg(day)
    if target.exists() and target.read_text() == text:
        return False
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(text)
    try:
        import gi
        gi.require_version("GdkPixbuf", "2.0")
        from gi.repository import GdkPixbuf
        for size in (32, 48, 64, 128, 256, 512):
            folder = base / f"{size}x{size}" / "apps"
            folder.mkdir(parents=True, exist_ok=True)
            GdkPixbuf.Pixbuf.new_from_file_at_size(str(target), size, size).savev(str(folder / f"{APP_ID}.png"), "png", [], [])
    except Exception as error:
        print("LiCal: PNG-Icons nicht erzeugt:", error)
    subprocess.run(["gtk-update-icon-cache", "-q", "-f", "-t", str(base)], check=False)
    return True
