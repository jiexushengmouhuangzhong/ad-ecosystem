$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$configFile = Join-Path $project '.runtime/local.json'
if (-not (Test-Path -LiteralPath $configFile)) { throw 'Run local.ps1 -Action up before loading the demo.' }
$jdbc = Join-Path (Split-Path -Parent $project) 'backend/.mvn/repository/org/postgresql/postgresql/42.7.10/postgresql-42.7.10.jar'
$config = Get-Content -Raw -LiteralPath $configFile | ConvertFrom-Json
$priorPassword = $env:ADLAB_DEMO_DB_PASSWORD
try {
    $env:ADLAB_DEMO_DB_PASSWORD = $config.'ad-platform'
    & java -cp $jdbc (Join-Path $PSScriptRoot 'SeedDemo.java') (Join-Path $PSScriptRoot 'seed-demo.sql')
    if ($LASTEXITCODE -ne 0) { throw 'Demo load did not complete. Check that the updated local platform is running.' }
} finally {
    $env:ADLAB_DEMO_DB_PASSWORD = $priorPassword
}
