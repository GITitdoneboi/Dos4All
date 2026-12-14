import unittest

from gui.dos2android_gui import game_id_from_title


class GameIdFromTitleTests(unittest.TestCase):
    def test_creates_a_valid_slug(self):
        self.assertEqual("my-dos-game", game_id_from_title("My DOS Game!"))

    def test_uses_a_fallback_for_punctuation_only_titles(self):
        self.assertEqual("dos-game", game_id_from_title("!!!"))

    def test_limits_the_slug_to_forty_characters(self):
        self.assertEqual(40, len(game_id_from_title("a" * 60)))


if __name__ == "__main__":
    unittest.main()
