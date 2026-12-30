#!/usr/bin/env bash
# Checks the conflict kata: merge concluded, both branches merged, no markers left, clean tree, build green.
#   ./git-kata/check-conflict.sh <practice-folder>
set -uo pipefail
cd "${1:?usage: check-conflict.sh <practice-folder>}" || exit 2
failed=0
check() { if eval "$2"; then echo "PASS: $1"; else echo "FAIL: $1"; failed=1; fi; }

check "the merge is concluded (no MERGE_HEAD)"         '! git rev-parse -q --verify MERGE_HEAD >/dev/null'
check "HEAD is a merge commit (two parents)"            '[ "$(git rev-list --parents -n 1 HEAD | wc -w)" -eq 3 ]'
check "both feature branches are part of main"          'git merge-base --is-ancestor feature/usage-names-the-jar HEAD && git merge-base --is-ancestor feature/shorter-usage HEAD'
check "no conflict markers in tracked files"            '! git grep -n -E "^(<<<<<<<|=======|>>>>>>>)( |$)" >/dev/null'
check "nothing uncommitted"                             '[ -z "$(git status --porcelain)" ]'
check "./mvnw verify passes"                            './mvnw -q -B verify >/dev/null 2>&1'
exit $failed
