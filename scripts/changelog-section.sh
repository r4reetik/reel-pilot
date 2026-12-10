#!/usr/bin/env bash
# Print one section of CHANGELOG.md (Keep a Changelog format) without its "## [...]" heading.
#
#   scripts/changelog-section.sh <version|Unreleased> [changelog-file]
#
#   scripts/changelog-section.sh 1.5.0          # or v1.5.0
#   scripts/changelog-section.sh Unreleased     # pending notes, e.g. for a pre-release
#
# Empty "### Added"-style subsections are dropped, leading/trailing blank lines trimmed.
# Used by scripts/release.sh (tag message) and .github/workflows/release.yml (release notes).
#
# Exit status: 0 printed, 1 usage/file error, 3 no such section, 4 section is empty.
# Portable: bash 3.2+ and any POSIX awk (macOS/BSD or GNU).
set -euo pipefail

usage() {
  sed -n '2,13s/^# \{0,1\}//p' "$0"
}

case "${1:-}" in
  -h | --help) usage; exit 0 ;;
  "") usage >&2; exit 1 ;;
esac

version=${1#v}
changelog=${2:-"$(cd "$(dirname "$0")/.." && pwd)/CHANGELOG.md"}
[ -f "$changelog" ] || { echo "changelog-section: no such file: $changelog" >&2; exit 1; }

set +e
awk -v target="$version" '
  BEGIN { target = tolower(target); found = 0; n = 0 }
  /^## / {
    if (found) exit
    if (substr($0, 1, 4) == "## [") {
      rest = substr($0, 5)
      end = index(rest, "]")
      if (end > 0 && tolower(substr(rest, 1, end - 1)) == target) found = 1
    }
    next
  }
  # Link reference definitions ("[1.5.0]: https://...") close the last section.
  found && /^\[[^]]+\]: / { exit }
  found { lines[++n] = $0 }
  END {
    if (!found) exit 3
    # Drop "### X" subsections that have no content before the next one.
    m = 0
    for (i = 1; i <= n; i++) {
      if (lines[i] ~ /^### /) {
        has = 0
        for (j = i + 1; j <= n && lines[j] !~ /^### /; j++)
          if (lines[j] ~ /[^[:space:]]/) { has = 1; break }
        if (!has) {
          # Skip the heading and the blank lines that follow it.
          while (i + 1 <= n && lines[i + 1] !~ /[^[:space:]]/) i++
          continue
        }
      }
      out[++m] = lines[i]
    }
    first = 1
    while (first <= m && out[first] !~ /[^[:space:]]/) first++
    last = m
    while (last >= first && out[last] !~ /[^[:space:]]/) last--
    if (first > last) exit 4
    # Squeeze runs of blank lines; keep a blank line before each subsection heading.
    prev_blank = 0
    for (i = first; i <= last; i++) {
      blank = (out[i] !~ /[^[:space:]]/)
      if (out[i] ~ /^### / && i > first && !prev_blank) print ""
      if (!(blank && prev_blank)) print out[i]
      prev_blank = blank
    }
  }
' "$changelog"
status=$?
set -e

case $status in
  0) ;;
  3) echo "changelog-section: no '## [$version]' section in $changelog" >&2 ;;
  4) echo "changelog-section: the '## [$version]' section in $changelog is empty" >&2 ;;
  *) echo "changelog-section: awk failed ($status)" >&2 ;;
esac
exit "$status"
