$ErrorActionPreference = 'Stop'
$qaRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$loadPath = Join-Path $qaRoot 'load'
$artifactsPath = Join-Path $qaRoot 'artifacts'
New-Item -ItemType Directory -Force -Path $artifactsPath | Out-Null
docker compose -f (Join-Path $qaRoot 'compose.yml') up -d --build --wait --wait-timeout 60 db api
if ($LASTEXITCODE -ne 0) { throw 'Isolated labs79 environment is unavailable' }
docker run --rm --network calendar-labs79_default --user 0 --mount "type=bind,source=$loadPath,target=/scripts,readonly" --mount "type=bind,source=$artifactsPath,target=/artifacts" grafana/k6@sha256:3d8e5c7f1d53ec59408c2ffbd9943602a0985ffcbd4a2430ec00f3ffca89796e run /scripts/events.js
if ($LASTEXITCODE -ne 0) { throw 'Load smoke threshold failed' }
