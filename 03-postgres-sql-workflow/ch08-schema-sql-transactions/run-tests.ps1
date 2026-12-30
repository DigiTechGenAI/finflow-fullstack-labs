# Runs every tests/NN_*.sql file in a fresh database and counts PASS / FAIL lines.
# Usage: .\run-tests.ps1            (the solution in sql/)
#        .\run-tests.ps1 -Starter   (the starter in starter/sql/)
param([switch]$Starter)
$lab = if ($Starter) { '/lab/starter/sql' } else { '/lab/sql' }
Set-Location $PSScriptRoot

docker compose up -d --wait 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) { Write-Output 'Could not start PostgreSQL (is Docker running?)'; exit 2 }

function Invoke-LabPsql {
    docker compose exec -T -e "LAB_SQL=$lab" -e PGUSER=finflow -e PGDATABASE=ch08_test postgres psql -X -q @args 2>&1
}

$pass = 0; $fail = 0; $errors = 0
foreach ($test in Get-ChildItem tests -Filter '*.sql' | Where-Object Name -match '^[0-9]' | Sort-Object Name) {
    Invoke-LabPsql -d finflow -c 'drop database if exists ch08_test with (force)' -c 'create database ch08_test' | Out-Null
    $output = @(Invoke-LabPsql -v ON_ERROR_STOP=1 -v "lab=$lab" -f "/lab/tests/$($test.Name)" | ForEach-Object { "$_" })
    $status = $LASTEXITCODE
    $failed = @($output | Where-Object { $_ -match 'FAIL: ' })
    $p = @($output | Where-Object { $_ -match 'PASS: ' }).Count
    $pass += $p; $fail += $failed.Count
    Write-Output ('{0,-40} {1,3} passed, {2} failed' -f $test.Name, $p, $failed.Count)
    $failed | ForEach-Object { '    FAIL: ' + ($_ -replace '^.*FAIL: ', '') }
    if ($status -ne 0) {
        $errors++
        $first = $output | Where-Object { $_ -match 'ERROR:' } | Select-Object -First 1
        Write-Output ('    ERROR (file stopped): ' + ($first -replace '^.*ERROR: *', ''))
    }
}
Write-Output "Checks: $pass passed, $fail failed; files stopped by an error: $errors"
if ($fail -ne 0 -or $errors -ne 0) { exit 1 }
