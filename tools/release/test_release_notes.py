"""Run with: python3 -m unittest discover -s tools/release"""
import unittest

from release_notes import SIGNING_CERT_SHA256, changelog_section, release_notes, unwrap

CHANGELOG = """# Changelog

## Unreleased

## [0.1.0-beta.4] - 2026-12-11

The first paragraph is wrapped
across two lines.

### Added

- A top-level item that is wrapped
  onto a second line:
  - A nested item, also
    wrapped.
  - A second nested item.
- Run this:

  ```bash
  first line
  second line
  ```

| Check | Workflow |
| --- | --- |
| a | b |

## [0.1.0-beta.40] - 2027-01-01

- A later version whose number starts the same way.

## [0.1.0-beta.3] - 2026-06-07

- Older.
"""


class ReleaseNotesTest(unittest.TestCase):
    def test_section_stops_at_the_next_version_heading(self):
        section = changelog_section(CHANGELOG, "0.1.0-beta.4")
        self.assertIn("### Added", section)
        self.assertFalse(any("later version" in line or "Older" in line for line in section))

    def test_version_is_not_matched_by_prefix(self):
        section = changelog_section(CHANGELOG, "0.1.0-beta.40")
        self.assertEqual([line for line in section if line], ["- A later version whose number starts the same way."])

    def test_paragraphs_and_list_items_are_joined(self):
        lines = unwrap(changelog_section(CHANGELOG, "0.1.0-beta.4"))
        self.assertIn("The first paragraph is wrapped across two lines.", lines)
        self.assertIn("- A top-level item that is wrapped onto a second line:", lines)
        self.assertIn("  - A nested item, also wrapped.", lines)
        self.assertIn("  - A second nested item.", lines)

    def test_code_and_tables_keep_their_lines(self):
        lines = unwrap(changelog_section(CHANGELOG, "0.1.0-beta.4"))
        start = lines.index("  ```bash")
        self.assertEqual(lines[start : start + 4], ["  ```bash", "  first line", "  second line", "  ```"])
        self.assertIn("| --- | --- |", lines)
        self.assertIn("| a | b |", lines)

    def test_notes_end_with_install_instructions(self):
        notes = release_notes(CHANGELOG, "v0.1.0-beta.4", "owner/repo")
        self.assertTrue(notes.startswith("The first paragraph is wrapped across two lines.\n"))
        self.assertIn("gh attestation verify tether-go-v0.1.0-beta.4.apk --repo owner/repo", notes)
        self.assertIn("apksigner verify --print-certs tether-go-v0.1.0-beta.4.apk", notes)
        self.assertIn(f"`{SIGNING_CERT_SHA256}`", notes)

    def test_missing_section_fails(self):
        with self.assertRaises(SystemExit):
            release_notes(CHANGELOG, "v9.9.9", "owner/repo")


if __name__ == "__main__":
    unittest.main()
