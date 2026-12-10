#!/usr/bin/env bash
# Cut a Reel Pilot release: bump version.properties, rotate CHANGELOG.md, commit, tag and push.
# Pushing the vX.Y.Z tag starts .github/workflows/release.yml, which builds, signs and
# publishes the GitHub Release. Full guide: docs/RELEASING.md.
#
# Works with the stock bash 3.2 and BSD tools on macOS as well as GNU tools on Linux.
set -euo pipefail

usage() {
  cat <<'EOF'
Usage: scripts/release.sh <patch|minor|major|X.Y.Z[-pre]> [options]

Bumps version.properties, moves the CHANGELOG.md "Unreleased" notes into a new version
section, writes them as F-Droid's "What's new" text (fastlane/.../changelogs/<versionCode>.txt),
commits "chore(release): vX.Y.Z", creates the annotated tag vX.Y.Z and pushes the branch and
tag together. The tag triggers the GitHub release workflow.

  patch | minor | major   bump that part of the current version (1.5.0 -> 1.5.1 / 1.6.0 / 2.0.0)
  X.Y.Z                   release exactly this version (must be newer than the current one)
  X.Y.Z-rc.N              pre-release: only version.properties changes; the tag message and
                          GitHub release notes use the current Unreleased notes, which stay
                          in place for the final release

Options:
  -n, --dry-run             show the plan, the file diffs, commit and tag; change nothing
      --no-push             commit and tag locally, don't push
      --skip-checks         skip ./gradlew testDebugUnitTest lintRelease assembleRelease
  -y, --yes                 don't ask for confirmation (required when not on a terminal)
      --allow-branch        release from a branch other than main (hotfixes)
      --allow-empty-changelog
                            release even if the Unreleased section has no entries
  -h, --help                show this help

Environment:
  RELEASE_DATE=YYYY-MM-DD   date for the changelog heading (default: today)
  NO_COLOR=1                plain output

Examples:
  scripts/release.sh patch --dry-run
  scripts/release.sh minor
  scripts/release.sh 2.0.0-rc.1
EOF
}

# ---- output -------------------------------------------------------------------------------
if [ -t 1 ] && [ -z "${NO_COLOR:-}" ]; then
  BOLD=$'\033[1m' DIM=$'\033[2m' RED=$'\033[31m' YELLOW=$'\033[33m' GREEN=$'\033[32m' RESET=$'\033[0m'
else
  BOLD='' DIM='' RED='' YELLOW='' GREEN='' RESET=''
fi
step() { printf '\n%s==> %s%s\n' "$BOLD" "$*" "$RESET"; }
info() { printf '    %s\n' "$*"; }
warn() { printf '%swarning:%s %s\n' "$YELLOW" "$RESET" "$*" >&2; }
die() { printf '%serror:%s %s\n' "$RED" "$RESET" "$*" >&2; exit 1; }
# Run a command that changes something; in --dry-run only show it.
run() {
  local shown='' arg
  for arg in "$@"; do
    case "$arg" in
      *[[:space:]\'\"\(\)\$\;\&\|\<\>\*\?]*) shown="$shown '$arg'" ;;
      *) shown="$shown $arg" ;;
    esac
  done
  if [ "$DRY_RUN" = 1 ]; then
    printf '    %s[dry-run]%s%s\n' "$DIM" "$RESET" "$shown"
  else
    printf '    %s+%s%s\n' "$DIM" "$shown" "$RESET"
    "$@"
  fi
}

# ---- arguments ----------------------------------------------------------------------------
BUMP=''
DRY_RUN=0 PUSH=1 CHECKS=1 ASSUME_YES=0 ALLOW_BRANCH=0 ALLOW_EMPTY=0
while [ $# -gt 0 ]; do
  case "$1" in
    -h | --help) usage; exit 0 ;;
    -n | --dry-run) DRY_RUN=1 ;;
    --no-push) PUSH=0 ;;
    --skip-checks) CHECKS=0 ;;
    -y | --yes) ASSUME_YES=1 ;;
    --allow-branch) ALLOW_BRANCH=1 ;;
    --allow-empty-changelog) ALLOW_EMPTY=1 ;;
    -*) die "unknown option '$1' (see --help)" ;;
    *)
      [ -z "$BUMP" ] || die "give exactly one of patch, minor, major or a version (got '$BUMP' and '$1')"
      BUMP=$1
      ;;
  esac
  shift
done
if [ -z "$BUMP" ]; then
  usage >&2
  exit 2
fi

SCRIPT_DIR=$(cd "$(dirname "$0")" && pwd)
SEMVER_RE='^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-[0-9A-Za-z-]+(\.[0-9A-Za-z-]+)*)?$'

# State for the failure handler: what has been changed so far.
STATE=''
TMP=''
NEW_FILES=''
on_exit() {
  local rc=$?
  [ -n "$TMP" ] && rm -rf "$TMP"
  [ "$rc" = 0 ] && return
  case "$STATE" in
    files)
      git checkout -q HEAD -- version.properties CHANGELOG.md 2>/dev/null || true
      if [ -n "$NEW_FILES" ]; then
        # shellcheck disable=SC2086 # NEW_FILES holds paths without spaces
        git rm -q --cached --ignore-unmatch -- $NEW_FILES 2>/dev/null || true
        # shellcheck disable=SC2086
        rm -f $NEW_FILES
      fi
      warn "release aborted; version.properties and CHANGELOG.md were restored"
      ;;
    committed)
      warn "the release commit exists but tagging failed. Undo it with: git reset --hard HEAD~1"
      ;;
    tagged)
      warn "the release commit and tag $TAG exist locally, but pushing failed. Fix the cause and run:"
      warn "  git push --atomic origin HEAD:refs/heads/$BRANCH refs/tags/$TAG"
      warn "or undo everything with: git tag -d $TAG && git reset --hard HEAD~1"
      ;;
  esac
}
trap on_exit EXIT

# ---- preflight ----------------------------------------------------------------------------
step "Preflight"

cd "$SCRIPT_DIR/.."
git rev-parse --is-inside-work-tree >/dev/null 2>&1 || die "not inside a git work tree"
cd "$(git rev-parse --show-toplevel)"
[ -f version.properties ] || die "version.properties not found at the repo root ($PWD)"
[ -f CHANGELOG.md ] || die "CHANGELOG.md not found at the repo root ($PWD)"
git rev-parse --verify -q HEAD >/dev/null || die "the repository has no commits yet"

BRANCH=$(git symbolic-ref --quiet --short HEAD) || die "HEAD is detached; check out the branch to release from"
if [ "$BRANCH" != main ] && [ "$ALLOW_BRANCH" != 1 ]; then
  die "releases are cut from 'main' (you are on '$BRANCH'); pass --allow-branch for a hotfix branch"
fi
info "branch: $BRANCH"

for marker in MERGE_HEAD CHERRY_PICK_HEAD REVERT_HEAD rebase-merge rebase-apply; do
  [ ! -e "$(git rev-parse --git-path "$marker")" ] || die "a merge/rebase/cherry-pick is in progress; finish or abort it first"
done
DIRTY=$(git status --porcelain --untracked-files=normal)
if [ -n "$DIRTY" ]; then
  printf '%s\n' "$DIRTY" | sed 's/^/      /' >&2
  die "the working tree is not clean; commit, stash or remove the changes above first"
fi
info "working tree clean"

# ---- versions -----------------------------------------------------------------------------
VERSION_LINES=$(grep -c '^version=' version.properties || true)
[ "$VERSION_LINES" = 1 ] || die "version.properties must contain exactly one 'version=' line (found $VERSION_LINES)"
CURRENT=$(sed -n 's/^version=//p' version.properties | tr -d '[:space:]')
[[ $CURRENT =~ $SEMVER_RE ]] || die "version.properties: '$CURRENT' is not a semantic version (MAJOR.MINOR.PATCH)"
CUR_MAJOR=${BASH_REMATCH[1]} CUR_MINOR=${BASH_REMATCH[2]} CUR_PATCH=${BASH_REMATCH[3]} CUR_PRE=${BASH_REMATCH[4]}
CUR_CORE="$CUR_MAJOR.$CUR_MINOR.$CUR_PATCH"
CODE_LINES=$(grep -c '^versionCode=' version.properties || true)
[ "$CODE_LINES" = 1 ] || die "version.properties must contain exactly one 'versionCode=' line (found $CODE_LINES); see the comment at its top"

case "$BUMP" in
  patch | minor | major)
    [ -z "$CUR_PRE" ] || die "the current version $CURRENT is a pre-release; name the version to release, e.g. scripts/release.sh $CUR_CORE"
    case "$BUMP" in
      major) NEXT="$((CUR_MAJOR + 1)).0.0" ;;
      minor) NEXT="$CUR_MAJOR.$((CUR_MINOR + 1)).0" ;;
      patch) NEXT="$CUR_MAJOR.$CUR_MINOR.$((CUR_PATCH + 1))" ;;
    esac
    ;;
  *)
    NEXT=${BUMP#v}
    ;;
esac
[[ $NEXT =~ $SEMVER_RE ]] || die "'$BUMP' is not patch, minor, major or a semantic version like 1.6.0 / 1.6.0-rc.1"
NEXT_MAJOR=${BASH_REMATCH[1]} NEXT_MINOR=${BASH_REMATCH[2]} NEXT_PATCH=${BASH_REMATCH[3]} NEXT_PRE=${BASH_REMATCH[4]}
if [ "$NEXT_MINOR" -ge 100 ] || [ "$NEXT_PATCH" -ge 100 ]; then
  die "$NEXT: MINOR and PATCH must stay below 100 (versionCode = MAJOR*10000 + MINOR*100 + PATCH); bump the next part instead"
fi
# Newer core version, or the same core when promoting a pre-release (1.6.0-rc.1 -> 1.6.0 / -rc.2).
if [ "$NEXT_MAJOR" -ne "$CUR_MAJOR" ]; then
  NEWER=$([ "$NEXT_MAJOR" -gt "$CUR_MAJOR" ] && echo 1 || echo 0)
elif [ "$NEXT_MINOR" -ne "$CUR_MINOR" ]; then
  NEWER=$([ "$NEXT_MINOR" -gt "$CUR_MINOR" ] && echo 1 || echo 0)
elif [ "$NEXT_PATCH" -ne "$CUR_PATCH" ]; then
  NEWER=$([ "$NEXT_PATCH" -gt "$CUR_PATCH" ] && echo 1 || echo 0)
else
  NEWER=$([ -n "$CUR_PRE" ] && [ "$NEXT" != "$CURRENT" ] && echo 1 || echo 0)
fi
[ "$NEWER" = 1 ] || die "$NEXT is not newer than the current version $CURRENT"
NEXT_CODE=$((NEXT_MAJOR * 10000 + NEXT_MINOR * 100 + NEXT_PATCH))
TAG="v$NEXT"
PRERELEASE=0
[ -z "$NEXT_PRE" ] || PRERELEASE=1
info "version: $CURRENT -> $NEXT (versionCode $NEXT_CODE)$([ "$PRERELEASE" = 1 ] && echo ', pre-release')"

if git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
  die "tag $TAG already exists locally"
fi

# ---- remote -------------------------------------------------------------------------------
ORIGIN_URL=$(git remote get-url origin 2>/dev/null || true)
GITHUB_SLUG=''
if [ -n "$ORIGIN_URL" ]; then
  # owner/repo from https://github.com/o/r(.git), git@github.com:o/r(.git), ssh://git@github.com/o/r
  GITHUB_SLUG=$(printf '%s\n' "$ORIGIN_URL" |
    sed -nE 's#^(https?://([^@/]+@)?github\.com/|(ssh://)?git@github\.com[:/])([^/]+/[^/]+)$#\4#p' |
    sed -E 's#\.git$##; s#/$##')
  REACHABLE=1
  if [ "$DRY_RUN" = 0 ]; then
    info "fetching origin"
    if ! git fetch --quiet --tags origin; then
      [ "$PUSH" = 1 ] && die "could not fetch origin ($ORIGIN_URL); can't check that $BRANCH is up to date"
      warn "could not fetch origin; continuing because of --no-push"
    fi
  fi
  # Ask the remote directly (read-only, so --dry-run doesn't fetch into this repo).
  if REMOTE_REFS=$(git ls-remote origin "refs/heads/$BRANCH" "refs/tags/$TAG" 2>/dev/null); then
    REMOTE_SHA=$(printf '%s\n' "$REMOTE_REFS" | awk -v ref="refs/heads/$BRANCH" '$2 == ref { print $1 }')
    REMOTE_TAG=$(printf '%s\n' "$REMOTE_REFS" | awk -v ref="refs/tags/$TAG" '$2 == ref { print $1 }')
  else
    REACHABLE=0 REMOTE_SHA='' REMOTE_TAG=''
    [ "$PUSH" = 1 ] && [ "$DRY_RUN" = 0 ] && die "could not reach origin ($ORIGIN_URL)"
    warn "could not reach origin ($ORIGIN_URL); skipped the up-to-date and remote tag checks"
  fi
  if [ -n "$REMOTE_SHA" ]; then
    if ! git merge-base --is-ancestor "$REMOTE_SHA" HEAD 2>/dev/null; then
      die "$BRANCH is behind (or has diverged from) origin/$BRANCH; pull first"
    fi
    info "up to date with origin/$BRANCH ($(git rev-list --count "$REMOTE_SHA..HEAD") local commit(s) to push)"
  elif [ "$REACHABLE" = 1 ]; then
    info "origin has no '$BRANCH' branch yet; it will be created on push"
  fi
  [ -z "$REMOTE_TAG" ] || die "tag $TAG already exists on origin"
else
  info "no 'origin' remote; nothing to fetch or push"
  PUSH=0
fi

# Signing secrets for the release workflow: warn only, the workflow itself fails loudly.
if [ -n "$GITHUB_SLUG" ] && command -v gh >/dev/null 2>&1 && gh auth status >/dev/null 2>&1; then
  if SECRETS=$(gh secret list --repo "$GITHUB_SLUG" --json name --jq '.[].name' 2>/dev/null); then
    MISSING=''
    for name in REEL_PILOT_KEYSTORE_BASE64 REEL_PILOT_KEYSTORE_PASSWORD REEL_PILOT_KEY_ALIAS REEL_PILOT_KEY_PASSWORD; do
      printf '%s\n' "$SECRETS" | grep -qx "$name" || MISSING="$MISSING $name"
    done
    if [ -n "$MISSING" ]; then
      warn "$GITHUB_SLUG is missing Actions secret(s):$MISSING"
      warn "the release workflow will fail until they exist; see docs/RELEASING.md (one-time setup)"
    else
      info "release signing secrets present on $GITHUB_SLUG"
    fi
  else
    warn "could not list the Actions secrets of $GITHUB_SLUG (no such repo yet, or no admin access); signing secrets not checked"
  fi
fi

# ---- changelog ----------------------------------------------------------------------------
TMP_BASE=${TMPDIR:-/tmp}
TMP=$(mktemp -d "${TMP_BASE%/}/reel-pilot-release.XXXXXX")
NOTES="$TMP/notes.md"
set +e
"$SCRIPT_DIR/changelog-section.sh" Unreleased CHANGELOG.md >"$NOTES" 2>"$TMP/notes.err"
NOTES_RC=$?
set -e
case $NOTES_RC in
  0) ;;
  4)
    [ "$ALLOW_EMPTY" = 1 ] || die "the Unreleased section of CHANGELOG.md is empty; add entries first (or pass --allow-empty-changelog)"
    warn "the Unreleased section is empty (--allow-empty-changelog)"
    printf -- '- No notable changes.\n' >"$NOTES"
    ;;
  *) die "CHANGELOG.md: $(cat "$TMP/notes.err")" ;;
esac
if grep -qiE "^## \[$(printf '%s' "$NEXT" | sed 's/\./\\./g')\]" CHANGELOG.md; then
  die "CHANGELOG.md already has a section for $NEXT"
fi

RELEASE_DATE=${RELEASE_DATE:-$(date +%Y-%m-%d)}
[[ $RELEASE_DATE =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] || die "RELEASE_DATE must look like YYYY-MM-DD (got '$RELEASE_DATE')"

# New version.properties: replace only the version and versionCode lines, keep the comments.
awk -v v="$NEXT" -v code="$NEXT_CODE" '
  /^version=/ { print "version=" v; next }
  /^versionCode=/ { print "versionCode=" code; next }
  { print }
' version.properties >"$TMP/version.properties"

# New CHANGELOG.md (stable releases only; pre-releases leave the notes under Unreleased).
cp CHANGELOG.md "$TMP/CHANGELOG.md"
if [ "$PRERELEASE" = 0 ]; then
  # The repo URL comes from the "[unreleased]: https://github.com/o/r/compare/..." link.
  UNRELEASED_URL=$(grep -iE '^\[unreleased\]: ' CHANGELOG.md | head -n 1 | sed -E 's/^\[[^]]*\]: *//' || true)
  REPO_URL=$(printf '%s' "$UNRELEASED_URL" | sed -E 's#/(compare|commits|tree|releases)(/.*)?$##')
  # Compare against the newest released section if its tag exists, else link the release.
  PREV=$(grep -E '^## \[[0-9]' CHANGELOG.md | head -n 1 | sed -E 's/^## \[([^]]+)\].*/\1/' || true)
  if [ -n "$PREV" ] && git rev-parse -q --verify "refs/tags/v$PREV" >/dev/null; then
    VERSION_URL="$REPO_URL/compare/v$PREV...$TAG"
  else
    VERSION_URL="$REPO_URL/releases/tag/$TAG"
  fi
  [ -n "$REPO_URL" ] || warn "CHANGELOG.md has no '[unreleased]: <repo url>/...' link; version links not updated"
  awk -v next_version="$NEXT" -v date="$RELEASE_DATE" -v notes="$NOTES" \
    -v repo_url="$REPO_URL" -v tag="$TAG" -v version_url="$VERSION_URL" '
    function is_unreleased_heading(line) { return tolower(substr(line, 1, 15)) == "## [unreleased]" }
    skipping && (/^## / || /^\[[^]]+\]: /) { skipping = 0 }
    skipping { next }
    is_unreleased_heading($0) && !done {
      print "## [Unreleased]"
      print ""
      n = split("Added Changed Deprecated Removed Fixed Security", kinds, " ")
      for (i = 1; i <= n; i++) { print "### " kinds[i]; print "" }
      print "## [" next_version "] - " date
      print ""
      while ((getline line < notes) > 0) print line
      close(notes)
      print ""
      skipping = 1
      done = 1
      next
    }
    repo_url != "" && tolower($0) ~ /^\[unreleased\]: / {
      print "[unreleased]: " repo_url "/compare/" tag "...HEAD"
      print "[" next_version "]: " version_url
      next
    }
    { print }
  ' CHANGELOG.md >"$TMP/CHANGELOG.md"
  grep -qE "^## \[$(printf '%s' "$NEXT" | sed 's/\./\\./g')\] - " "$TMP/CHANGELOG.md" ||
    die "could not rotate CHANGELOG.md (no '## [Unreleased]' heading?)"
fi

# F-Droid's "What's new" for this versionCode (stable releases only): the notes as plain text,
# at most 500 characters (counted in bytes, to be safe). Users read it in the app store, so it
# leads with Security, Fixed and Changed, then Added, Removed and Deprecated, and fits as many
# whole entries as it can; if any are left out, it ends with a link to the full notes. A file
# that already exists for this versionCode is kept.
FASTLANE_CHANGELOG=''
if [ "$PRERELEASE" = 0 ]; then
  FASTLANE_CHANGELOG="fastlane/metadata/android/en-US/changelogs/$NEXT_CODE.txt"
  if [ -e "$FASTLANE_CHANGELOG" ]; then
    info "keeping the existing $FASTLANE_CHANGELOG"
    FASTLANE_CHANGELOG=''
  else
    NOTES_URL=${REPO_URL:-}
    [ -n "$NOTES_URL" ] || { [ -z "$GITHUB_SLUG" ] || NOTES_URL="https://github.com/$GITHUB_SLUG"; }
    [ -z "$NOTES_URL" ] || NOTES_URL="$NOTES_URL/releases/tag/$TAG"
    LC_ALL=C awk -v limit=500 -v more="$NOTES_URL" '
      function clean(text,   link) {
        gsub(/\*\*/, "", text); gsub(/`/, "", text)
        while (match(text, /\[[^]]*\]\([^)]*\)/)) {
          link = substr(text, RSTART + 1, RLENGTH - 1); sub(/\]\(.*$/, "", link)
          text = substr(text, 1, RSTART - 1) link substr(text, RSTART + RLENGTH)
        }
        return text
      }
      function flush() { if (cur != "") { n++; items[n] = cur; heads[n] = section; cur = "" } }
      /^### / { flush(); section = substr($0, 5); next }
      /^[ \t]*$/ { flush(); next }
      /^- / { flush(); cur = "- " clean(substr($0, 3)); next }
      # A nested entry stays with its parent.
      /^[ \t]+- / { line = $0; sub(/^[ \t]+- /, "", line); cur = cur "\n  - " clean(line); next }
      { line = $0; sub(/^[ \t]+/, "", line); cur = (cur == "" ? clean(line) : cur " " clean(line)) }
      END {
        flush()
        footer = (more == "" ? "" : "Full notes: " more)
        reserve = (footer == "" ? 0 : length(footer) + 2)
        # Sections in the order users care about; "" catches notes without a section heading.
        k = split("Security|Fixed|Changed|Added|Removed|Deprecated|", order, "|")
        out = ""; cut = 0
        for (o = 1; o <= k; o++) {
          started = 0
          for (i = 1; i <= n; i++) {
            if (heads[i] != order[o]) continue
            head = (started || order[o] == "" ? "" : (out == "" ? "" : "\n") order[o] ":\n")
            add = head items[i] "\n"
            if (length(out add) + reserve > limit) { cut = 1; continue }
            out = out add; started = 1
          }
        }
        # Entries under any other heading are left out, and announced by the link.
        for (i = 1; i <= n; i++) if (index("|Security|Fixed|Changed|Added|Removed|Deprecated||", "|" heads[i] "|") == 0) cut = 1
        if (cut && footer != "") out = out (out == "" ? "" : "\n") footer "\n"
        printf "%s", out
      }
    ' "$NOTES" >"$TMP/fastlane-changelog.txt"
    [ -s "$TMP/fastlane-changelog.txt" ] || die "could not write the F-Droid changelog for $NEXT"
  fi
fi

# Tag message: title line + the notes. Kept verbatim (git would strip "### Added" as comments).
{
  printf 'Reel Pilot %s\n\n' "$NEXT"
  cat "$NOTES"
} >"$TMP/tag-message.txt"

# ---- plan ---------------------------------------------------------------------------------
step "Plan"
info "release        $TAG ($([ "$PRERELEASE" = 1 ] && echo pre-release || echo stable)), versionCode $NEXT_CODE, dated $RELEASE_DATE"
info "branch         $BRANCH @ $(git rev-parse --short HEAD)"
info "checks         $([ "$CHECKS" = 1 ] && echo './gradlew testDebugUnitTest lintRelease assembleRelease' || echo 'skipped (--skip-checks)')"
info "commit         chore(release): $TAG"
info "tag            $TAG (annotated, message below)"
if [ "$PUSH" = 1 ]; then
  info "push           origin $BRANCH + $TAG ($ORIGIN_URL)"
else
  info "push           no$([ -z "$ORIGIN_URL" ] && echo " (no origin remote)" || echo " (--no-push)")"
fi
if [ "$DRY_RUN" = 1 ]; then
  step "Changes (dry run)"
  for f in version.properties CHANGELOG.md; do
    diff -u -L "a/$f" -L "b/$f" "$f" "$TMP/$f" | sed 's/^/    /' || true
  done
  if [ -n "$FASTLANE_CHANGELOG" ]; then
    info "new file $FASTLANE_CHANGELOG ($(wc -c <"$TMP/fastlane-changelog.txt" | tr -d ' ') bytes, F-Droid's limit is 500):"
    sed 's/^/    /' "$TMP/fastlane-changelog.txt"
  fi
fi
step "Tag message"
sed 's/^/    /' "$TMP/tag-message.txt"

if [ "$DRY_RUN" = 0 ] && [ "$ASSUME_YES" = 0 ]; then
  [ -t 0 ] || die "not running on a terminal; pass --yes to release without confirmation"
  printf '\n'
  read -r -p "Release $TAG? [y/N] " answer
  case "$answer" in
    y | Y | yes | YES) ;;
    *) die "aborted; nothing was changed" ;;
  esac
fi

# ---- checks -------------------------------------------------------------------------------
if [ "$CHECKS" = 1 ]; then
  step "Checks"
  if ! run ./gradlew testDebugUnitTest lintRelease assembleRelease; then
    die "checks failed; nothing was changed. Fix the build (reports under app/build/reports; JDK setup in CONTRIBUTING.md), then re-run"
  fi
fi

# ---- release ------------------------------------------------------------------------------
step "Release"
if [ "$DRY_RUN" = 1 ]; then
  printf '    %s[dry-run]%s update version.properties%s\n' "$DIM" "$RESET" "$([ "$PRERELEASE" = 0 ] && echo ' and CHANGELOG.md')"
else
  STATE=files
  info "+ update version.properties$([ "$PRERELEASE" = 0 ] && echo ' and CHANGELOG.md')"
  cp "$TMP/version.properties" version.properties
  cp "$TMP/CHANGELOG.md" CHANGELOG.md
  if [ -n "$FASTLANE_CHANGELOG" ]; then
    NEW_FILES="$FASTLANE_CHANGELOG"
    mkdir -p "$(dirname "$FASTLANE_CHANGELOG")"
    cp "$TMP/fastlane-changelog.txt" "$FASTLANE_CHANGELOG"
  fi
fi
run git add -- version.properties CHANGELOG.md ${FASTLANE_CHANGELOG:+"$FASTLANE_CHANGELOG"}
run git commit --quiet -m "chore(release): $TAG"
[ "$DRY_RUN" = 1 ] || STATE=committed
run git tag --annotate --cleanup=verbatim --file "$TMP/tag-message.txt" "$TAG"
[ "$DRY_RUN" = 1 ] || STATE=tagged
if [ "$PUSH" = 1 ]; then
  run git push --atomic origin "HEAD:refs/heads/$BRANCH" "refs/tags/$TAG"
fi
STATE=''

# ---- next steps ---------------------------------------------------------------------------
if [ -n "$GITHUB_SLUG" ]; then
  WEB="https://github.com/$GITHUB_SLUG"
else
  WEB=${REPO_URL:-}
fi
if [ "$DRY_RUN" = 1 ]; then
  step "Dry run complete: nothing was changed"
  exit 0
fi
step "${GREEN}Released $TAG${RESET}"
if [ "$PUSH" = 1 ]; then
  info "The tag push starts the Release workflow, which tests, builds and signs the APK,"
  info "and publishes it with checksums as a GitHub Release:"
  [ -z "$WEB" ] || info "  workflow: $WEB/actions/workflows/release.yml"
  [ -z "$WEB" ] || info "  release:  $WEB/releases/tag/$TAG"
elif [ -n "$ORIGIN_URL" ]; then
  info "Nothing was pushed (--no-push). When ready:"
  info "  git push --atomic origin HEAD:refs/heads/$BRANCH refs/tags/$TAG"
  info "To throw the release away instead: git tag -d $TAG && git reset --hard HEAD~1"
else
  info "Nothing was pushed: add an 'origin' remote, then push $BRANCH and $TAG."
fi
