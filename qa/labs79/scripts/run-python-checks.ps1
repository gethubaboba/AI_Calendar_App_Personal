$ErrorActionPreference = 'Stop'
$qaRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$repoRoot = (Resolve-Path (Join-Path $qaRoot '../..')).Path
$artifactsPath = Join-Path $qaRoot 'artifacts'
New-Item -ItemType Directory -Force -Path $artifactsPath | Out-Null
docker compose -f (Join-Path $qaRoot 'compose.yml') up -d --build --wait --wait-timeout 60 db api
if ($LASTEXITCODE -ne 0) { throw 'Isolated labs79 environment is unavailable' }
docker build -t calendar-labs79-python -f (Join-Path $qaRoot 'Dockerfile.python') $repoRoot
if ($LASTEXITCODE -ne 0) { throw 'QA tools image build failed' }
$testDatabase = 'coverage79_' + ([Guid]::NewGuid().ToString('N').Substring(0,8))
if ($testDatabase -notmatch '^coverage79_[a-f0-9]{8}$') { throw 'Invalid temporary database name' }
docker exec calendar-labs79-db-1 createdb -U qa $testDatabase
if ($LASTEXITCODE -ne 0) { throw 'Could not create isolated test database' }
try {
    $testUrl = 'postgresql://qa:disposable-qa-only@db:5432/' + $testDatabase
    docker run --rm --network calendar-labs79_default --mount "type=bind,source=$artifactsPath,target=/artifacts" --mount "type=bind,source=$PSScriptRoot,target=/checks,readonly" -e "DATABASE_URL=$testUrl" -e "MFA_TEST_DATABASE_URL=$testUrl" -e "RESET_TEST_DATABASE_URL=$testUrl" -e "AGENT_TEST_DATABASE_URL=$testUrl" -e SECRET_KEY=isolated-labs79-quality-signing-key-only calendar-labs79-python sh /checks/python-checks.sh
    if ($LASTEXITCODE -ne 0) { throw 'Backend quality checks failed; inspect artifacts/backend-tests.log' }
} finally {
    docker exec calendar-labs79-db-1 dropdb -U qa $testDatabase
}
