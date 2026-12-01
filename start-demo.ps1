param([switch]$StatusOnly, [switch]$Stop)
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    $files = @('-f', 'docker-compose.yml', '-f', 'compose.public.yml', '-f', 'compose.demo.yml')
    if ($Stop) {
        & docker compose @files stop public-api backend
        if ($LASTEXITCODE -ne 0) { throw 'Could not stop the demo services' }
        return
    }
    if (-not $StatusOnly) {
        if (-not (Test-Path 'backend/.env')) { throw 'Configure backend/.env using backend/.env.example first' }
        & docker compose @files config --quiet
        if ($LASTEXITCODE -ne 0) { throw 'Invalid Docker Compose configuration' }
        & docker compose @files up -d --build --wait --wait-timeout 120 postgres backend public-api
        if ($LASTEXITCODE -ne 0) { throw 'Demo startup failed. Inspect docker compose logs backend public-api' }
    }
    & docker compose @files ps
    $status = & curl.exe --silent --max-time 10 --output NUL --write-out '%{http_code}' 'http://127.0.0.1:8010/api/auth/me'
    if ($status -ne '401') { throw "Public proxy is not ready (HTTP $status)" }
    Write-Host 'Core API and restricted proxy are ready. No model is required for calendar and notes.'
    Write-Host 'For internet access: tailscale funnel --bg 8010'
    Write-Host 'Web: https://gethubaboba.github.io/AI_Calendar_App_Personal/'
    Write-Host 'Android API: https://adm1.tail8308a5.ts.net'
} finally { Pop-Location }
