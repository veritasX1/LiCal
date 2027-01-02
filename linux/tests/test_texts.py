"""Nothing stays German in English and French (card 260bd82f): every German sentence in the source of both apps is in the
catalogues, and a translation keeps its placeholders.   python3 linux/tests/test_texts.py"""
import json
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LINUX, ANDROID = ROOT / "linux" / "lical", ROOT / "android" / "app" / "src" / "main" / "java"
CATALOGUES = {language: json.loads((LINUX / "locale" / f"{language}.json").read_text("utf-8")) for language in ("en", "fr")}
GERMAN = re.compile(r"[äöüß]|\b(der|die|das|den|dem|und|nicht|ist|wird|für|mit|von|ein|eine|kein|keine|noch|zum|zur|auf|dein|deine|ohne|bitte)\b", re.I)
STRING = re.compile(r'"((?:[^"\\]|\\.)*)"')
# Not shown to anyone: patterns, SQL, the log, the names of keys in the keyring, errors the app answers in its own words.
HIDDEN = re.compile(r"\(\?|\b(SELECT|INSERT|UPDATE|CREATE|DELETE|ALTER) ")
CALLS = re.compile(r"\b(Log\.\w|log\.\w+|print|listLog|add_event|Event|demo)\(|android\.util\.Log")


def sentences():
    """(file, line, text) of each German text: two words or more, beginning like a sentence."""
    for path in sorted([*LINUX.rglob("*.py"), *ANDROID.rglob("*.kt")]):
        blank = lambda m: "\n" * m[0].count("\n")       # noqa: E731
        source = re.sub(r"/\*[\s\S]*?\*/", blank, re.sub(r'"""[\s\S]*?"""', blank, path.read_text("utf-8")))
        for number, line in enumerate(source.split("\n"), 1):
            for found in STRING.finditer(line):
                before = STRING.sub("", line[:found.start()])
                if re.search(r"#|//", before):
                    break
                text = found[1].replace("\\n", "\n").replace('\\"', '"').replace("\\$", "$").replace("\\u00A0", "\xa0").strip()
                if " " in text and re.match(r"[„A-ZÄÖÜ(]", text) and GERMAN.search(text) and not HIDDEN.search(text) and not CALLS.search(before):
                    yield path.name, number, text


class Texts(unittest.TestCase):
    def test_every_german_sentence_has_a_translation(self):
        for language, texts in CATALOGUES.items():
            forms = "\n".join([*texts, *KEPT])
            self.assertEqual([], [s for s in sentences() if s[2] not in forms], language)

    def test_translations_keep_their_placeholders(self):
        names = lambda text: set(re.findall(r"\{(\w+)\}", text))      # noqa: E731
        for language, texts in CATALOGUES.items():
            for german, translated in texts.items():
                for form in translated.values() if isinstance(translated, dict) else [translated]:
                    missing = names(german) - names(form)
                    self.assertTrue(not missing or isinstance(translated, dict) and missing == {"n"}, (language, german, form))


# German on purpose: the invented week of the demo and the entry in the keyring.
KEPT = ("Kundentermin Müller", "Messe Köln", "Mittag mit Jens", "Kino mit Mia", "Tag der offenen Tür", "LiCal – Schlüssel der Kalenderdatei")

class Words(unittest.TestCase):
    """Decided on 01.01.2027: before an event it is an „Erinnerung“, and English is British throughout."""

    def test_a_reminder_is_called_reminder(self):
        for language, wrong in (("en", r"\balerts?\b"), ("fr", r"\balertes?\b")):
            self.assertEqual([], [(k, v) for k, v in CATALOGUES[language].items() if re.search(wrong, str(v), re.I) or re.search(r"\bHinweis(e|en)?\b|hinweisen", k)], language)

    def test_british(self):
        american = re.compile(r"\b(colou?rful|colors?|gray|centers?|canceled|favorites?|behaviors?|organiz\w+|recogniz\w+|customiz\w+|licenses?)\b(?<!colourful)", re.I)
        found = [v for v in map(str, CATALOGUES["en"].values()) if american.search(v.replace("General Public License", ""))]
        self.assertEqual([], found)


if __name__ == "__main__":
    unittest.main()
