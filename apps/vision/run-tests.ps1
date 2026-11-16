$ErrorActionPreference = 'Stop'
$visionPython = Join-Path $PSScriptRoot '.venv/Scripts/python.exe'
if (-not (Test-Path -LiteralPath $visionPython)) { throw '먼저 python -m venv apps/vision/.venv 및 requirements 설치를 실행하세요.' }
$env:PYTHONPATH = $PSScriptRoot
& $visionPython -m unittest discover -s (Join-Path $PSScriptRoot 'tests') -v
exit $LASTEXITCODE
