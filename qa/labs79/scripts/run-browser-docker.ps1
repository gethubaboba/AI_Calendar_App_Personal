$ErrorActionPreference = 'Stop'
$qaRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Push-Location $qaRoot
try {
    docker compose -f compose.yml up -d --build --wait --wait-timeout 120
    if ($LASTEXITCODE -ne 0) { throw 'QA API is unavailable' }
    docker compose -f compose.yml -f compose.browser.yml build browsers
    if ($LASTEXITCODE -ne 0) { throw 'Browser image build failed' }
    docker compose -f compose.yml -f compose.browser.yml run --rm browsers
    if ($LASTEXITCODE -ne 0) { throw 'Browser tests failed; inspect artifacts/docker/html/index.html' }
} finally {
    Pop-Location
}
