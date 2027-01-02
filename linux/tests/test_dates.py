"""Card e8fff09f: 3/4 is the third of April except where the month comes first, the same cases as on Android (DatesTest). No window."""

import json
import os
import sys
from datetime import date
from pathlib import Path
from unittest import mock

HERE = Path(__file__).resolve()
sys.path.insert(0, str(HERE.parents[1]))
from lical import alerts, dates, i18n, inspector, theme, window  # noqa: E402

CASES = json.loads((HERE.parents[2] / "shared" / "cases" / "dates.json").read_text())
DAY = date.fromisoformat(CASES["day"])
MONTHS = {code: json.loads((HERE.parents[1] / "lical" / "locale" / f"{code}.json").read_text()) for code in ("en", "fr")}


def setting(language, region):
    """The computer of somebody who reads [language] and lives in [region]."""
    i18n._language = language
    for name in ("LC_ALL", "LC_TIME", "LANG"):
        os.environ.pop(name, None)
    if region:
        os.environ["LC_TIME"] = f"en_{region}.UTF-8"
    theme.MONTHS = tuple(MONTHS.get(language, {}).get(m, m) for m in ("Januar", "Februar", "März", "April"))


kept, before, months = dict(os.environ), i18n._language, theme.MONTHS
try:
    for language, region, full, short, words in CASES["written"]:
        setting(language, region)
        assert (dates.numeric(DAY), dates.numeric(DAY, year=False), theme.date_text(DAY, weekday=False)) == (full, short, words), (language, region)
        for day in (DAY, date(2026, 12, 11), date(2027, 1, 31)):
            assert dates.parse(dates.numeric(day), DAY) == day, "what is shown can be typed"
            assert dates.parse(dates.numeric(day, year=False), day) == day, "also without the year"
    for language, region, typed, wanted in CASES["typed"]:
        setting(language, region)
        assert dates.parse(typed, DAY) == (wanted and date.fromisoformat(wanted)), (language, region, typed)
    label = "Go to date (DD/MM/YYYY)"
    assert MONTHS["en"]["Gehe zu Datum (TT.MM.JJJJ)"] == label
    setting("en", "GB"); assert dates.hint(label) == label
    setting("en", "US"); assert dates.hint(label) == "Go to date (MM/DD/YYYY)"
    setting("en", "GB"); os.environ["LANG"] = "en_US.UTF-8"
    assert dates.region() == "GB", "the formats count, not the language"
    for name in ("LC_ALL", "LC_TIME", "LANG"):
        os.environ.pop(name, None)
    os.environ["LANG"] = "C.UTF-8"; assert dates.style() == "en"
finally:
    i18n._language, theme.MONTHS = before, months
    os.environ.clear(); os.environ.update(kept)
# One place only: nobody writes or reads such a date on his own.
for module in (alerts, inspector, theme, window):
    source = Path(module.__file__).read_text()
    assert "day.month}/" not in source and "def parse_date" not in source, module.__name__
print("ok")
