"""How often an event repeats, in words (card a46324f4): the cases Android replays (shared/cases/repeats.json, --update writes them),
and that no language leaves German in.   python3 linux/tests/test_repeats.py"""
import json
import os
import re
import subprocess
import sys
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CASES = ROOT / "shared" / "cases" / "repeats.json"
sys.path.insert(0, str(ROOT / "linux"))
FRIDAY = "2027-01-15"
FIRST = "2027-02-01"
RULES = [(None, FRIDAY), ("", FRIDAY), ("FREQ=DAILY", FRIDAY), ("FREQ=DAILY;INTERVAL=3", FRIDAY), ("FREQ=WEEKLY", FRIDAY), ("FREQ=WEEKLY", None),
         ("FREQ=WEEKLY;INTERVAL=2", FRIDAY), ("FREQ=WEEKLY;INTERVAL=2", None), ("FREQ=WEEKLY;BYDAY=FR,MO", FRIDAY), ("FREQ=WEEKLY;BYDAY=MO,WE,FR;INTERVAL=2", FRIDAY),
         ("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR,SA,SU", FRIDAY), ("FREQ=WEEKLY;BYDAY=XX", FRIDAY), ("FREQ=MONTHLY", FRIDAY), ("FREQ=MONTHLY", None), ("FREQ=MONTHLY;INTERVAL=3", FRIDAY),
         ("FREQ=MONTHLY;INTERVAL=3", None), ("FREQ=MONTHLY;BYDAY=2TU", FRIDAY), ("FREQ=MONTHLY;BYMONTHDAY=-1", FRIDAY), ("FREQ=YEARLY", FRIDAY), ("FREQ=YEARLY", None),
         ("FREQ=YEARLY;INTERVAL=4", "2028-02-29"), ("FREQ=YEARLY;INTERVAL=4", None), ("FREQ=YEARLY;BYMONTH=5;BYDAY=2SU", "2027-05-09"), ("FREQ=DAILY;BYDAY=MO,TU", FRIDAY),
         ("FREQ=WEEKLY;BYMONTH=1", FRIDAY), ("FREQ=WEEKLY;UNTIL=20270630", FRIDAY), ("FREQ=WEEKLY;UNTIL=20270630T215959Z", FRIDAY), ("FREQ=DAILY;COUNT=5", FRIDAY),
         ("FREQ=DAILY;COUNT=1", FRIDAY), ("FREQ=DAILY;INTERVAL=0", FRIDAY), ("FREQ=HOURLY", FRIDAY), ("FREQ=WEEKLY;UNTIL=20271340", FRIDAY), ("FREQ=DAILY;COUNT=0", FRIDAY), ("Unsinn", FRIDAY),
         ("FREQ=MONTHLY", FIRST), ("FREQ=MONTHLY;INTERVAL=2", FIRST)]

# With the event's zone: the end in UTC on its day there (card b3f5f654)
ZONED = [("FREQ=WEEKLY;UNTIL=20270630T220000Z", FRIDAY, "Europe/Berlin"), ("FREQ=WEEKLY;UNTIL=20270630T215959Z", FRIDAY, "Europe/Berlin"),
         ("FREQ=WEEKLY;UNTIL=20270701T035959Z", FRIDAY, "America/New_York"), ("FREQ=WEEKLY;UNTIL=20270630", FRIDAY, "Europe/Berlin"),
         ("FREQ=WEEKLY;UNTIL=20270630T220000", FRIDAY, "Europe/Berlin"), ("FREQ=WEEKLY;UNTIL=20270630T996000Z", FRIDAY, "Europe/Berlin")]
ALL = [(rule, day, None) for rule, day in RULES] + ZONED


def case_of(rule, day, tz, text):
    return {"rrule": rule, "day": day, **({"tz": tz} if tz else {}), "text": text}


def texts():
    from lical.editing import repeat_text
    return [case_of(rule, day, tz, repeat_text(rule, date.fromisoformat(day) if day else None, tz)) for rule, day, tz in ALL]


def spoken(language):
    answer = subprocess.run([sys.executable, "-B", __file__, "--print"], capture_output=True, text=True, check=True, env={**os.environ, "LICAL_LANGUAGE": language})
    return [case["text"] for case in json.loads(answer.stdout)]


def main():
    if "--print" in sys.argv:
        print(json.dumps(texts()))
        return
    german = spoken("de")
    cases = [case_of(*case, text) for case, text in zip(ALL, german)]
    if "--update" in sys.argv:
        CASES.write_text(json.dumps(cases, ensure_ascii=False, indent=1) + "\n")
    assert json.loads(CASES.read_text()) == cases, "shared/cases/repeats.json veraltet (--update, Kotlin nachziehen)"
    known = {(case["rrule"], case["day"]): case["text"] for case in cases if "tz" not in case}
    assert [text.rpartition(", bis ")[2] for text in german[len(RULES):]] == ["1. Juli 2027"] + ["30. Juni 2027"] * 5, german[len(RULES):]
    assert known[("FREQ=WEEKLY;UNTIL=20270630", FRIDAY)] == "Jede Woche am Freitag, bis 30. Juni 2027"
    assert known[("FREQ=MONTHLY;BYDAY=2TU", FRIDAY)] == "Jeden Monat"            # never a day that may be wrong
    assert known[("FREQ=HOURLY", FRIDAY)] is None and known[(None, FRIDAY)] is None
    for language in ("en", "fr"):
        other = spoken(language)
        assert [text is None for text in other] == [text is None for text in german]
        left = [text for text, was in zip(other, german) if text and text == was]
        assert not left, (language, left)
        if language == "fr":          # „le 1er“, and only the first (card cd51f42f)
            first = [text for (rule, day, _tz), text in zip(ALL, other) if text and day == FIRST]
            assert first == ["Chaque mois le 1er", "Tous les 2 mois le 1er"], first
            assert not [text for text in other if text and re.search(r"\ble 1(?!er|\d)", text)], other
        print(language, *dict.fromkeys(text for text in other if text), sep="\n  ")
    print(f"ok – Wiederholung in Worten ({len(cases)} Zwillingsfälle, drei Sprachen)")


if __name__ == "__main__":
    main()
