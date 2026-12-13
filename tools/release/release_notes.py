#!/usr/bin/env python3
"""Write the GitHub release notes for one tag from CHANGELOG.md.

Usage: release_notes.py <tag> <owner/repo> [changelog path]

The notes are the changelog section for the tag's version followed by install
instructions. CHANGELOG.md is hard-wrapped for reading in an editor, and
GitHub renders a line end inside a release body as a line break, so wrapped
paragraphs and list items are joined back into single lines here.
"""
import re
import sys

LIST_ITEM = re.compile(r"^\s*(?:[-*+]|\d+[.)])\s+")
FENCE = re.compile(r"^\s*(```|~~~)")


def changelog_section(changelog: str, version: str) -> list[str]:
    """The lines under "## [version]" up to the next "## " heading."""
    heading = f"## [{version}]"
    lines: list[str] = []
    found = False
    for line in changelog.splitlines():
        if not found:
            found = line.startswith(heading)
            continue
        if line.startswith("## "):
            break
        lines.append(line)
    return lines


def unwrap(lines: list[str]) -> list[str]:
    """Join the wrapped lines of each paragraph and list item.

    Headings, tables, blank lines and fenced code keep their line structure.
    A list item keeps its indentation, so nested lists stay nested.
    """
    out: list[str] = []
    block: list[str] = []
    in_fence = False

    def flush() -> None:
        if block:
            out.append(" ".join(block))
            block.clear()

    for line in lines:
        if FENCE.match(line):
            flush()
            in_fence = not in_fence
            out.append(line)
        elif in_fence:
            out.append(line)
        elif not line.strip():
            flush()
            out.append("")
        elif line.lstrip().startswith(("#", "|")):
            flush()
            out.append(line)
        elif LIST_ITEM.match(line):
            flush()
            block.append(line.rstrip())
        elif block:
            block.append(line.strip())
        else:
            block.append(line.rstrip())
    flush()
    return out


# The release key's certificate. The release workflow refuses to publish an APK
# signed with anything else; keep the two in step.
SIGNING_CERT_SHA256 = "5ced92c8ff3b28a4d0e6439b0720adba529e40e2e4d540009efc88ced2c83965"


def install_section(tag: str, repo: str) -> list[str]:
    return [
        "## Installing",
        "",
        "Every release from v0.1.0-beta.5 on is signed with the same Tether Go release "
        "key, so it installs over the previous one and keeps saved hosts, keys and "
        "sessions. Earlier releases were debug-signed: if one of those is installed, "
        "uninstall it first, in every profile it is installed in (Android refuses the "
        "update while any copy with another signature remains).",
        "",
        "Verify the download before installing:",
        "",
        "```bash",
        "sha256sum -c SHA256SUMS",
        f"gh attestation verify tether-go-{tag}.apk --repo {repo}",
        f"apksigner verify --print-certs tether-go-{tag}.apk",
        "```",
        "",
        f"The signing certificate's SHA-256 digest is `{SIGNING_CERT_SHA256}`.",
    ]


def release_notes(changelog: str, tag: str, repo: str) -> str:
    version = tag.removeprefix("v")
    body = unwrap(changelog_section(changelog, version))
    while body and not body[0]:
        body.pop(0)
    while body and not body[-1]:
        body.pop()
    if not body:
        raise SystemExit(f'CHANGELOG.md has no "## [{version}]" section. See RELEASE.md.')
    return "\n".join(body + [""] + install_section(tag, repo)) + "\n"


def main(argv: list[str]) -> None:
    if len(argv) not in (3, 4):
        raise SystemExit(__doc__)
    path = argv[3] if len(argv) == 4 else "CHANGELOG.md"
    with open(path, encoding="utf-8") as handle:
        changelog = handle.read()
    sys.stdout.reconfigure(encoding="utf-8", newline="\n")
    sys.stdout.write(release_notes(changelog, argv[1], argv[2]))


if __name__ == "__main__":
    main(sys.argv)
