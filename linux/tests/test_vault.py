"""Card 401b90b4: the calendar file is sealed on the computer (AES-256-GCM, key in the keyring – here one per process).
A plain file from before is sealed at the first start and wiped; the sealed file names nothing of the events; a wrong
key or a changed byte is refused. The format is the same as Android's (b"LICAL1", nonce, ciphertext + tag)."""

import json
import os
import sys
import tempfile
from pathlib import Path

SCRATCH = Path(tempfile.mkdtemp(prefix="lical-test-"))
os.environ["XDG_DATA_HOME"] = str(SCRATCH)
os.environ["LICAL_SCHLUESSEL"] = "prozess"
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from cryptography.exceptions import InvalidTag  # noqa: E402
from lical import vault  # noqa: E402
from lical.store import Store, sealed_path  # noqa: E402

EVENT = {"id": "z", "calendar": "privat", "title": "Zahnarzt", "allDay": False, "start": "2026-10-07T08:30",
         "end": "2026-10-07T09:15", "location": "Praxis Weber", "notes": "geheim"}


def main():
    # A calendar from before (plain JSON): read, sealed, the plain file gone.
    plain = SCRATCH / "lical" / "kalender.json"
    plain.parent.mkdir(parents=True)
    plain.write_text(json.dumps({"version": 1, "calendars": [], "events": [EVENT]}))
    store = Store(plain)
    assert [e["title"] for e in store.events] == ["Zahnarzt"]
    assert not plain.exists(), "Klartextdatei wurde nicht entfernt"
    sealed = sealed_path(plain)
    raw = sealed.read_bytes()
    assert vault.is_sealed(raw)
    for word in (b"Zahnarzt", b"Weber", b"geheim", b"privat", b"2026-10-07"):
        assert word not in raw, word
    assert oct(sealed.stat().st_mode & 0o777) == "0o600"

    # Saved and read again (same process key) – and nothing plain comes back.
    store.events.append(dict(EVENT, id="y", title="Elternabend"))
    store.save()
    again = Store(plain)
    assert [e["title"] for e in again.events] == ["Zahnarzt", "Elternabend"]
    assert not plain.exists() and not plain.with_suffix(".tmp").exists()

    # A wrong key or a changed byte: refused, nothing read.
    for key, data in ((os.urandom(32), raw), (vault.process_key(), raw[:-1] + bytes([raw[-1] ^ 1]))):
        try:
            vault.open_sealed(key, data)
            raise AssertionError("falscher Schlüssel bzw. geänderte Datei wurde angenommen")
        except InvalidTag:
            pass

    # The twin format: what Android writes (fixed key and nonce in shared/cases) opens here.
    case = json.loads((Path(__file__).resolve().parents[2] / "shared" / "cases" / "vault.json").read_text())
    opened = vault.open_sealed(bytes.fromhex(case["key"]), bytes.fromhex(case["sealed"]))
    assert opened.decode() == case["plain"]
    print("ok – Kalenderdatei versiegelt (Umstellung, Klartext weg, falscher Schlüssel abgewiesen, Format wie Android)")


if __name__ == "__main__":
    main()
