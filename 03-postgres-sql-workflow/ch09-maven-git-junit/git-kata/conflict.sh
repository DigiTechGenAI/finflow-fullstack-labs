#!/usr/bin/env bash
# Git kata 1: a merge conflict. Creates a PRACTICE repository in a new folder (default: a fresh temporary
# folder) from a copy of this lab. It never changes the lab itself.
#   ./git-kata/conflict.sh [new-folder]
set -euo pipefail
lab="$(cd "$(dirname "$0")/.." && pwd)"
target="${1:-$(mktemp -d)/finflow-conflict-kata}"
if [ -e "$target" ]; then echo "$target already exists: choose a new folder" >&2; exit 1; fi
mkdir -p "$target"
(cd "$lab" && tar cf - --exclude=./target --exclude=./git-kata --exclude=./starter --exclude=./.git .) | (cd "$target" && tar xf -)
cd "$target"

git init -q -b main
git config user.name "FinFlow Kata"           # local to this practice repository only
git config user.email "kata@example.invalid"
git config core.safecrlf false                 # no line-ending warning per file on Windows
git add -A
git commit -q -m "Start from the Chapter 9 lab"

demo=src/main/java/com/digitechgenai/finflow/demo/TransferDemo.java
jar_test=src/test/java/com/digitechgenai/finflow/demo/TransferDemoJarIT.java
old='Usage: TransferDemo <opening-balances.csv> <transfers.txt>'

# Branch 1 names the jar in the usage message, and updates the test that checks it.
git switch -q -c feature/usage-names-the-jar
perl -pi -e "s/\Q$old\E/Usage: java -jar finflow.jar <opening-balances.csv> <transfers.txt>/" "$demo" "$jar_test"
git commit -q -am "Name the jar in the usage message"

# Branch 2, merged first, shortens the same message, and its test too.
git switch -q main
git switch -q -c feature/shorter-usage
perl -pi -e "s/\Q$old\E/Usage: TransferDemo <balances.csv> <transfers.txt>/" "$demo" "$jar_test"
git commit -q -am "Shorten the usage message"
git switch -q main
git merge -q --no-ff feature/shorter-usage -m "Merge branch 'feature/shorter-usage'"

cat <<MSG
Practice repository ready: $target

  cd "$target"
  git merge feature/usage-names-the-jar      # conflicts in TransferDemo.java and TransferDemoJarIT.java
  git status                                  # see what conflicts
  # edit both files: keep ONE usage message, the same in code and test, and remove the markers
  ./mvnw verify                               # prove the result builds and its tests pass
  git add -A && git commit                    # conclude the merge

Then check your work:  "$lab/git-kata/check-conflict.sh" "$target"
MSG
