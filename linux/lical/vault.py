"""The calendar file sealed on the computer (card 401b90b4, like LiMail): AES-256-GCM, the key in the GNOME keyring
(libsecret), never in a file. Twin of Sealer.kt; both write the same format: b"LICAL1", 12 bytes nonce, ciphertext + tag.

Only the real calendar (in the data folder) uses the keyring. The demo, tests and any other path get a key that lives
as long as the process – the same for every Store of that process, so a file written there can be read again."""

import base64
import os

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

MAGIC = b"LICAL1"
SCHEMA_NAME = "io.github.veritasx1.LiCal"
_process_key = os.urandom(32)


def is_sealed(data):
    return data[:len(MAGIC)] == MAGIC


def seal(key, plain):
    nonce = os.urandom(12)
    return MAGIC + nonce + AESGCM(key).encrypt(nonce, plain, MAGIC)


def open_sealed(key, data):
    """Raises cryptography.exceptions.InvalidTag for a wrong key or a changed file."""
    start = len(MAGIC)
    return AESGCM(key).decrypt(data[start:start + 12], data[start + 12:], MAGIC)


def process_key():
    return _process_key


def _entry():
    import gi
    gi.require_version("Secret", "1")
    from gi.repository import Secret
    return Secret, Secret.Schema.new(SCHEMA_NAME, Secret.SchemaFlags.NONE, {"art": Secret.SchemaAttributeType.STRING})


def why_no_key():
    """Why the keyring gave no key: "gesperrt" (the entry is there), "fehlt" (it is not, unlocking does not help) or "stumm" (no
    answer). Asks nobody to unlock."""
    try:
        Secret, schema = _entry()
        return "gesperrt" if Secret.password_search_sync(schema, {"art": "kalender"}, Secret.SearchFlags.NONE, None) else "fehlt"
    except Exception:  # no keyring service, no libsecret
        return "stumm"


def keyring_key(create=True):
    """Made once at random, then always the same. None when there is no keyring (then nothing is sealed).
    [create] False: a sealed file is there already – a fresh key could never open it, so none is made."""
    try:
        Secret, schema = _entry()
        found = Secret.password_lookup_sync(schema, {"art": "kalender"}, None)
        if found:
            return base64.b64decode(found)
        # A locked keyring whose question was turned down answers „nothing found“, without an error. A fresh key would take the
        # place of the one there, and the calendar could never be read again (card ee739be1). The search asks nobody to unlock.
        if not create or Secret.password_search_sync(schema, {"art": "kalender"}, Secret.SearchFlags.NONE, None):
            return None
        fresh = os.urandom(32)
        if Secret.password_store_sync(schema, {"art": "kalender"}, Secret.COLLECTION_DEFAULT, "LiCal – Schlüssel der Kalenderdatei",
                                      base64.b64encode(fresh).decode(), None):
            return fresh
    except Exception:  # no keyring service, locked and refused, no libsecret
        pass
    return None
