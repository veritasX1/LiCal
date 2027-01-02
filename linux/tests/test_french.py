"""The French texts say „vous“ throughout: python3 linux/tests/test_french.py"""
import json
import pathlib
import re
import unittest

CATALOGUE = pathlib.Path(__file__).resolve().parents[1] / "lical" / "locale" / "fr.json"
INFORMAL = re.compile(r"\b(tu|ton|ta|tes|toi|te)\b", re.I)


class French(unittest.TestCase):
    def test_says_vous(self):
        texts = json.loads(CATALOGUE.read_text("utf-8"))
        self.assertEqual([], [k for k, text in texts.items() if INFORMAL.search(json.dumps(text, ensure_ascii=False))])


if __name__ == "__main__":
    unittest.main()
