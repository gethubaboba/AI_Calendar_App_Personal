$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$previousPages = $env:PAGES_BUILD
$previousApi = $env:NEXT_PUBLIC_API_URL
Push-Location (Join-Path $repoRoot 'frontend')
try {
    $env:PAGES_BUILD = '1'
    $env:NEXT_PUBLIC_API_URL = 'https://qa.invalid'
    & npx next build --webpack
    if ($LASTEXITCODE -ne 0) { throw 'QA static build failed' }
    $sitePath = Join-Path $repoRoot 'qa/labs79/site'
    New-Item -ItemType Directory -Force -Path $sitePath | Out-Null
    Copy-Item -Path 'out/*' -Destination $sitePath -Recurse -Force
} finally {
    $env:PAGES_BUILD = $previousPages
    $env:NEXT_PUBLIC_API_URL = $previousApi
    Pop-Location
}
