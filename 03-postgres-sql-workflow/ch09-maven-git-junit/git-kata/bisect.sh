#!/usr/bin/env bash
# Git kata 2: find the commit that broke Money with git bisect. Creates a PRACTICE repository with
# 20 commits after the starting point; one of them quietly changes how Money handles extra decimals.
#   ./git-kata/bisect.sh [new-folder]
set -euo pipefail
lab="$(cd "$(dirname "$0")/.." && pwd)"
target="${1:-$(mktemp -d)/finflow-bisect-kata}"
if [ -e "$target" ]; then echo "$target already exists: choose a new folder" >&2; exit 1; fi
mkdir -p "$target"
(cd "$lab" && tar cf - --exclude=./target --exclude=./git-kata --exclude=./starter --exclude=./.git .) | (cd "$target" && tar xf -)
cd "$target"

git init -q -b main
git config user.name "FinFlow Kata"
git config user.email "kata@example.invalid"
git config core.safecrlf false                 # no line-ending warning per file on Windows
mkdir -p docs
echo "# Changelog" > docs/changelog.md
git add -A
git commit -q -m "Start from the Chapter 9 lab"
git tag known-good

money=src/main/java/com/digitechgenai/finflow/shared/money/Money.java
for i in $(seq 1 20); do
    echo "- Release note $i" >> docs/changelog.md
    message="Update changelog ($i)"
    if [ "$i" -eq 13 ]; then
        # The regression: drop the scale check and round instead, so Money.of("0.001", "USD") becomes 0.00.
        perl -0pi -e 's/\n        if \(amount\.stripTrailingZeros\(\)\.scale\(\) > minorUnits\) \{.*?\n        \}//s; s/RoundingMode\.UNNECESSARY/RoundingMode.HALF_UP/' "$money"
        message="Simplify Money construction"
    fi
    git commit -q -am "$message"
done

cat <<MSG
Practice repository ready: $target  (21 commits; the first is tagged known-good)

  cd "$target"
  ./mvnw -q test -Dtest=MoneyTest            # fails on main: something broke Money
  git bisect start HEAD known-good
  git bisect run ./mvnw -q -B test -Dtest=MoneyTest
  git bisect reset

Which commit did git bisect name, and how many builds did it need for 20 commits?
MSG
