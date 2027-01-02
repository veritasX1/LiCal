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
from lical import store as store_module  # noqa: E402
from lical.store import Store, sealed_path  # noqa: E402

EVENT = {"id": "z", "calendar": "privat", "title": "Zahnarzt", "allDay": False, "start": "2026-10-07T08:30",
         "end": "2026-10-07T09:15", "location": "Praxis Weber", "notes": "geheim"}


class Keyring:
    """The GNOME keyring as LiCal sees it. Locked and the question turned down: „nothing found“; storing asks again. Never the real one."""

    def __init__(self, Secret):
        self.value, self.locked, self.stored = None, False, 0
        Secret.password_lookup_sync = lambda *_: None if self.locked else self.value
        Secret.password_search_sync = lambda *_: [object()] if self.value else []
        Secret.password_store_sync = self.store

    def store(self, *args):
        self.value, self.locked, self.stored = args[4], False, self.stored + 1
        return True


def keyring_cases():
    """Card ee739be1: the first question turned down, the second answered – the key there must stay."""
    import gi
    gi.require_version("Secret", "1")
    from gi.repository import Secret
    folder = SCRATCH / "zweiter"
    os.environ["XDG_DATA_HOME"] = str(folder)
    os.environ.pop("LICAL_SCHLUESSEL")
    try:
        ring = Keyring(Secret)
        first = Store()
        assert first.key and ring.stored == 1, "erster Start: ein Schlüssel entsteht"
        first.events.append(EVENT)
        first.save()
        ring.locked = True
        shut = Store()
        assert shut.key is None and shut.problem and shut.events == [] and ring.stored == 1, "der Schlüssel wurde überschrieben"
        assert "gesperrt" in shut.problem, shut.problem
        ring.locked = False
        back = Store()
        assert back.key == first.key and [e["title"] for e in back.events] == ["Zahnarzt"] and back.problem is None
        # an entry, but no file (moved away): it stays all the same
        sealed_path(back.path).rename(folder / "weg.lical")
        ring.locked = True
        assert Store().key is None and ring.stored == 1, "der Schlüssel wurde ohne Kalenderdatei überschrieben"
        ring.locked = False
        assert Store().key == first.key
        # the file, but no entry any more: a fresh key would not open it either
        (folder / "weg.lical").rename(sealed_path(back.path))
        ring.value = None
        gone = Store().problem
        assert "Entsperren hilft hier nicht" in gone and ring.stored == 1, gone
        ask, Secret.password_search_sync = Secret.password_search_sync, None          # no keyring at all
        lookup, Secret.password_lookup_sync = Secret.password_lookup_sync, None
        assert "antwortet nicht" in Store().problem and ring.stored == 1
        Secret.password_search_sync, Secret.password_lookup_sync = ask, lookup
        # a plain calendar from before still gets its key
        sealed_path(back.path).unlink()
        back.path.write_text(json.dumps({"version": 1, "events": [EVENT]}))
        moved = Store()
        assert moved.key and ring.stored == 2 and [e["title"] for e in Store().events] == ["Zahnarzt"] and not back.path.exists()
    finally:
        os.environ["XDG_DATA_HOME"] = str(SCRATCH)
        os.environ["LICAL_SCHLUESSEL"] = "prozess"


def main():
    keyring_cases()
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
    again_raw = sealed.read_bytes()
    assert not plain.exists() and not plain.with_suffix(".tmp").exists()

    # A wrong key or a changed byte: refused, nothing read.
    for key, data in ((os.urandom(32), raw), (vault.process_key(), raw[:-1] + bytes([raw[-1] ^ 1]))):
        try:
            vault.open_sealed(key, data)
            raise AssertionError("falscher Schlüssel bzw. geänderte Datei wurde angenommen")
        except InvalidTag:
            pass

    # a plain file left next to a readable sealed one (cut off between sealing and wiping) – wiped.
    plain.write_text(json.dumps({"version": 1, "events": [EVENT]}))
    Store(plain)
    assert not plain.exists(), "Klartext neben der versiegelten Datei blieb liegen"

    # no keyring (keyring_key gives None) for the real calendar – nothing written, never plain text, reason told.
    real = SCRATCH / "lical" / "kalender.json"
    os.environ.pop("LICAL_SCHLUESSEL")
    keyring, vault.keyring_key = vault.keyring_key, lambda create=True: None
    try:
        store_module.data_dir.cache_clear() if hasattr(store_module.data_dir, "cache_clear") else None
        locked = Store(real)
        assert locked.key is None and locked.problem and locked.events == []   # the sealed file stays shut
        locked.events.append(EVENT)
        locked.save()
        assert not real.exists(), "ohne Schlüssel wurde Klartext geschrieben"
        assert sealed_path(real).read_bytes() == again_raw, "versiegelte Datei ohne Schlüssel verändert"
    finally:
        vault.keyring_key = keyring
        os.environ["LICAL_SCHLUESSEL"] = "prozess"
    # A sealed file, but no key: no events shown, nothing written over it, a reason given.
    blind = Store.__new__(Store)
    Store.__init__(blind, plain, key=b"\0" * 32)
    assert blind.problem and blind.events == []
    blind.events.append(EVENT)
    blind.save()
    assert sealed_path(plain).read_bytes() == again_raw, "unlesbare Datei wurde überschrieben"

    # The twin format: what Android writes (fixed key and nonce in shared/cases) opens here.
    case = json.loads((Path(__file__).resolve().parents[2] / "shared" / "cases" / "vault.json").read_text())
    opened = vault.open_sealed(bytes.fromhex(case["key"]), bytes.fromhex(case["sealed"]))
    assert opened.decode() == case["plain"]
    print("ok – Kalenderdatei versiegelt (Umstellung, Klartext weg, falscher Schlüssel abgewiesen, Format wie Android)")


if __name__ == "__main__":
    main()
