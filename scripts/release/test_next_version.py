"""Tests of next_version.py: python3 -m unittest discover -s scripts/release (CORE-REL-1 basis, docker/docs/releasing.md)."""

import unittest

from next_version import ReleaseError, next_version


def version(tags, change, alpha):
    return next_version(tags, change, alpha)["version"]


class NextVersionTest(unittest.TestCase):
    def test_the_first_alpha_is_a_minor_alpha_without_any_tag(self):
        result = next_version([], "minor", True)
        self.assertEqual(result, {"version": "0.1.0-alpha.1", "tag": "v0.1.0-alpha.1", "stable": "false",
                                  "previous_tag": ""})

    def test_alphas_count_up(self):
        self.assertEqual(version(["v0.1.0-alpha.1"], "minor", True), "0.1.0-alpha.2")
        self.assertEqual(version(["v0.1.0-alpha.1", "v0.1.0-alpha.2"], "minor", True), "0.1.0-alpha.3")

    def test_the_prd_examples_after_0_1_0(self):
        # architecture/releases.md: after 0.1.0 a minor alpha is 0.2.0-alpha.1 and the next one 0.2.0-alpha.2.
        tags = ["v0.1.0-alpha.1", "v0.1.0"]
        self.assertEqual(version(tags, "minor", True), "0.2.0-alpha.1")
        tags.append("v0.2.0-alpha.1")
        self.assertEqual(version(tags, "minor", True), "0.2.0-alpha.2")
        tags.append("v0.2.0-alpha.2")
        # A minor release without alpha after them is 0.2.0.
        result = next_version(tags, "minor", False)
        self.assertEqual(result["version"], "0.2.0")
        self.assertEqual(result["stable"], "true")
        self.assertEqual(result["previous_tag"], "v0.2.0-alpha.2")

    def test_stable_after_alphas(self):
        self.assertEqual(version(["v0.1.0-alpha.1", "v0.1.0-alpha.3"], "minor", False), "0.1.0")

    def test_patch_and_major(self):
        self.assertEqual(version(["v0.2.0"], "patch", False), "0.2.1")
        self.assertEqual(version(["v0.2.1"], "major", False), "1.0.0")
        self.assertEqual(version(["v0.2.1"], "major", True), "1.0.0-alpha.1")

    def test_versions_are_compared_as_numbers_not_text(self):
        self.assertEqual(version(["v0.9.0", "v0.10.0"], "minor", False), "0.11.0")
        self.assertEqual(version(["v0.1.0-alpha.9", "v0.1.0-alpha.10"], "minor", True), "0.1.0-alpha.11")

    def test_a_release_that_is_not_newer_is_refused(self):
        with self.assertRaisesRegex(ReleaseError, "not newer than 0.2.0-alpha.2"):
            next_version(["v0.1.0", "v0.2.0-alpha.2"], "patch", True)

    def test_the_change_applies_to_the_newest_stable_release(self):
        self.assertEqual(version(["v0.1.0", "v0.2.0-alpha.1", "v0.2.0"], "minor", False), "0.3.0")
        self.assertEqual(version(["v0.1.0", "v0.2.0-alpha.1", "v0.2.0"], "patch", True), "0.2.1-alpha.1")

    def test_other_tags_are_ignored(self):
        self.assertEqual(version(["0.5.0", "v1", "v0.3.0-beta.1", "vx", "v0.1.0-alpha.1"], "minor", True),
                         "0.1.0-alpha.2")

    def test_unknown_change_is_refused(self):
        with self.assertRaises(ReleaseError):
            next_version([], "huge", False)


if __name__ == "__main__":
    unittest.main()
