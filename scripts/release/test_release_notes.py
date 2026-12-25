"""Tests of release-notes.sh (CORE-REL-4): python3 -m unittest discover -s scripts/release."""

import pathlib
import subprocess
import tempfile
import unittest

SCRIPT = pathlib.Path(__file__).with_name("release-notes.sh")
API = "openapi: 3.0.3\ninfo:\n  title: Magnest API\n  version: 1.2.0\npaths: {}\n"
GENERATED = "## New\n* Admin › Updates by @someone in #11\n"


def notes(version, stable, admin_notes=""):
    with tempfile.TemporaryDirectory() as folder:
        api = pathlib.Path(folder, "magnest-api.yaml")
        api.write_text(API)
        generated = pathlib.Path(folder, "generated.md")
        generated.write_text(GENERATED)
        return subprocess.run(
            ["sh", str(SCRIPT), version, stable, str(api), admin_notes, str(generated)],
            check=True, capture_output=True, text=True,
        ).stdout


class ReleaseNotesTest(unittest.TestCase):
    def test_names_the_version_and_the_api_version(self):
        self.assertTrue(notes("0.1.0-alpha.1", "false").startswith("Magnest 0.1.0-alpha.1, API 1.2.0."))

    def test_an_alpha_says_that_images_could_be_lost(self):
        self.assertIn("Images could be lost", notes("0.1.0-alpha.1", "false"))
        self.assertNotIn("Images could be lost", notes("0.1.0", "true"))

    def test_what_admins_have_to_do(self):
        self.assertIn("Nothing beyond the usual update.", notes("0.1.0", "true"))
        self.assertIn("Free 2 GB first.", notes("0.1.0", "true", "Free 2 GB first."))
        self.assertIn("set `MAGNEST_VERSION=0.1.0` in `.env`", notes("0.1.0", "true").replace("\n", " "))

    def test_names_the_release_files_as_github_shows_them(self):
        text = notes("0.1.0", "true").replace("\n", " ")
        self.assertIn("`compose.yaml` and `default.env.example`", text)
        self.assertIn("rename `default.env.example` to `.env`", text)
        self.assertNotIn(" `.env.example`", text)

    def test_update_by_hand_starts_with_the_copy(self):
        text = notes("0.1.0", "true").replace("\n", " ")
        self.assertIn("docker compose exec magnest magnest-admin copy-before-update", text)

    def test_ends_with_the_list_of_changes(self):
        self.assertTrue(notes("0.1.0", "true").endswith(GENERATED))


if __name__ == "__main__":
    unittest.main()
