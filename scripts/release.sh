#!/usr/bin/env bash
# Make a new version: scripts/release.sh patch|minor|major
#   patch  1.2.3 -> 1.2.4   fixes only
#   minor  1.2.3 -> 1.3.0   new features
#   major  1.2.3 -> 2.0.0   big changes that alter how the app is used
# Moves the "Unreleased" notes in CHANGELOG.md under the new version, runs the tests,
# then commits and tags. Nothing is uploaded.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
fail() { echo "$*" >&2; exit 1; }

IFS=. read -r major minor patch < version.txt
case ${1:-} in
  major) new=$((major + 1)).0.0 ;;
  minor) new=$major.$((minor + 1)).0 ;;
  patch) new=$major.$minor.$((patch + 1)) ;;
  *) fail "Usage: $0 patch|minor|major (now $major.$minor.$patch)" ;;
esac
[[ $(git branch --show-current) == main ]] || fail "Switch to the main branch first."
[[ -z $(git status --porcelain) ]] || fail "Commit your changes first."
! git rev-parse -q --verify "refs/tags/v$new" >/dev/null || fail "Tag v$new already exists."
notes=$(awk '/^## /{on = ($0 == "## Unreleased"); next} on && NF' CHANGELOG.md)
[[ -n $notes ]] || fail "Describe the changes under '## Unreleased' in CHANGELOG.md and commit them first."

# The tree was clean, so this only undoes this script's own edits.
trap 'git checkout -q HEAD -- version.txt CHANGELOG.md; echo "Release stopped; nothing was changed." >&2' EXIT
echo "$new" > version.txt
sed -i "s/^## Unreleased\$/## Unreleased\n\n## $new - $(date +%F)/" CHANGELOG.md
if [[ -z ${JAVA_HOME:-} && -d $HOME/dev/jdk17 ]]; then export JAVA_HOME=$HOME/dev/jdk17; fi
./gradlew --console=plain testDebugUnitTest assembleRelease
git commit -q -m "Release $new" -- version.txt CHANGELOG.md
trap - EXIT
git tag -a "v$new" -m "Anews $new"
echo "Released $new. To upload it: git push --follow-tags"
