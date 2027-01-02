"""The order of day and month in numbers (card e8fff09f): 5.10.2026 · 05/10/2026, in America 10/5/2026 – and reading it back.
Free of drawing code: alerts need it too. The twin of Dates in Android's Theme.kt, the same rule as in LiNotes."""

import os
import re
from datetime import date

from .i18n import language

# Where the month comes first in English. Everywhere else 3/4 is the third of April.
MONTH_FIRST = {"US", "PH", "PR", "GU", "VI", "AS", "MP", "UM"}


def region():
    """The country of the computer's date formats (GNOME: Region › Formats), or ""."""
    setting = next((os.environ[name] for name in ("LC_ALL", "LC_TIME", "LANG") if os.environ.get(name)), "")
    found = re.match(r"[a-z]{2,3}_([A-Z]{2})", setting)
    return found[1] if found else ""


def style():
    """The language, and for English the order of day and month: "en-US" has the month first."""
    return "en-US" if language() == "en" and region() in MONTH_FIRST else language()


def hint(text):
    """A label that names the order, as [parse] reads it: (DD/MM/YYYY) or (MM/DD/YYYY)."""
    return text.replace("DD/MM/", "MM/DD/") if style() == "en-US" else text


def numeric(day, year=True):
    """5.10.2026 · 05/10/2026 · 10/5/2026"""
    how = style()
    if how == "en-US":
        return f"{day.month}/{day.day}" + (f"/{day.year}" if year else "")
    if how in ("en", "fr"):
        return f"{day.day:02d}/{day.month:02d}" + (f"/{day.year}" if year else "")
    return f"{day.day}.{day.month}." + (str(day.year) if year else "")


def parse(text, fallback):
    """What somebody typed, as [numeric] writes it: with dots always the day first, with slashes as the language and the
    region have it. Without a year: that of [fallback]. None: no date."""
    match = re.match(r"^\s*(\d{1,2})([./])(\d{1,2})(?:[./](\d{2,4})?)?\s*$", text)
    if not match:
        return None
    first, second = int(match.group(1)), int(match.group(3))
    day, month = (second, first) if match.group(2) == "/" and style() == "en-US" else (first, second)
    year = int(match.group(4)) if match.group(4) else fallback.year
    if year < 100:
        year += 2000
    try:
        return date(year, month, day)
    except ValueError:
        return None
