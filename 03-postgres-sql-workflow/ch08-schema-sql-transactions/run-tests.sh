#!/usr/bin/env bash
# Runs every tests/NN_*.sql file in a fresh database and counts PASS / FAIL lines.
# Usage: ./run-tests.sh            (the solution in sql/)
#        ./run-tests.sh --starter  (the starter in starter/sql/)
set -u
export MSYS_NO_PATHCONV=1   # Git Bash on Windows: do not rewrite /lab/... paths
lab=/lab/sql
[ "${1:-}" = "--starter" ] && lab=/lab/starter/sql
cd "$(dirname "$0")"

docker compose up -d --wait >/dev/null 2>&1 || { echo "Could not start PostgreSQL (is Docker running?)"; exit 2; }

psql_in() { docker compose exec -T -e LAB_SQL="$lab" -e PGUSER=finflow -e PGDATABASE=ch08_test postgres psql -X -q "$@"; }

pass=0; fail=0; errors=0
for test in tests/[0-9]*.sql; do
  psql_in -d finflow -c "drop database if exists ch08_test with (force)" -c "create database ch08_test" >/dev/null 2>&1
  output=$(psql_in -v ON_ERROR_STOP=1 -v lab="$lab" -f "/lab/$test" 2>&1)
  status=$?
  p=$(printf '%s\n' "$output" | grep -c 'PASS: ')
  f=$(printf '%s\n' "$output" | grep -c 'FAIL: ')
  pass=$((pass + p)); fail=$((fail + f))
  printf '%-40s %3d passed, %d failed\n' "$(basename "$test")" "$p" "$f"
  printf '%s\n' "$output" | grep 'FAIL: ' | sed 's/^.*FAIL: /    FAIL: /'
  if [ $status -ne 0 ]; then
    errors=$((errors + 1))
    printf '    ERROR (file stopped): %s\n' "$(printf '%s\n' "$output" | grep -m1 'ERROR:' | sed 's/^.*ERROR: *//')"
  fi
done
echo "Checks: $pass passed, $fail failed; files stopped by an error: $errors"
[ $fail -eq 0 ] && [ $errors -eq 0 ]
