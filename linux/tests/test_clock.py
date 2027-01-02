"""Card ab8fe819: times as the computer shows them, the same on Android (ClockTest)."""

import json
import sys
from datetime import datetime, time
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lical import alerts, clock  # noqa: E402

CASES = json.loads((Path(__file__).resolve().parents[2] / "shared" / "cases" / "clock.json").read_text())


def plain(text):
    return text.replace("\u00a0", " ")


for twelve in (False, True):
    with mock.patch.object(clock, "twelve", lambda: twelve):
        for at, long, short, bare in CASES["times"]:
            moment = time.fromisoformat(at)
            assert plain(clock.text(moment)) == (short if twelve else long), at
            assert clock.bare(moment) == (bare if twelve else long), at
            assert clock.parse(clock.text(moment)) == (moment.hour, moment.minute), "what is shown can be typed"
        for hour, long, short in CASES["hours"]:
            assert plain(clock.hour(hour)) == (short if twelve else long), hour
        for start, end, long, short in CASES["ranges"]:
            assert plain(clock.span(time.fromisoformat(start), time.fromisoformat(end))) == (short if twelve else long), start
        for typed, wanted in CASES["typed"]:
            found = clock.parse(typed)
            assert (found and "%02d:%02d" % found) == wanted, typed
        assert plain(alerts.label(900, True)) == ("1 Tag vorher (9:00 AM)" if twelve else "1 Tag vorher (9:00)")
        assert plain(alerts.label(330, True)) == ("1 Tag vorher (6:30 PM)" if twelve else "1 Tag vorher (18:30)")
print("ok")
