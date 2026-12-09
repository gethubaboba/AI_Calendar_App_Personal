$ErrorActionPreference = 'Stop'
Push-Location (Resolve-Path (Join-Path $PSScriptRoot '..'))
try {
    New-Item -ItemType Directory -Force -Path artifacts | Out-Null
    $java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java' }
    & $java -jar node_modules/vnu-jar/build/dist/vnu.jar --skip-non-html --format json --stdout site 1> artifacts/html-validation.json 2> artifacts/html-validation.log
    $validationExit = $LASTEXITCODE
    $result = Get-Content artifacts/html-validation.json -Raw | ConvertFrom-Json
    $errorCount = @($result.messages | Where-Object type -eq 'error').Count
    Write-Output "Nu Html Checker errors: $errorCount"
    if ($validationExit -ne 0 -or $errorCount -ne 0) { throw 'HTML validation failed' }
} finally { Pop-Location }
