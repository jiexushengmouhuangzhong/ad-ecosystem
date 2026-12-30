$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$root = Split-Path -Parent $project
$runtime = Join-Path $project '.runtime'
$driver = Join-Path $root 'backend/.mvn/repository/org/postgresql/postgresql/42.7.10/postgresql-42.7.10.jar'
$db = 'check_' + [guid]::NewGuid().ToString('N').Substring(0,12)
$env:ADLAB_FLYWAY_TEST_ADMIN = Get-Content -Raw -LiteralPath (Join-Path $runtime 'pg-bootstrap.txt')
$env:ADLAB_FLYWAY_TEST_PASSWORD = [guid]::NewGuid().ToString('N')
$sites = @(
    @{ id='shop'; pg=55481; app=18121; jar='shop.jar'; version=1 },
    @{ id='ad-platform'; pg=55482; app=18122; jar='ad-platform.jar'; version=2 },
    @{ id='news'; pg=55483; app=18123; jar='ad-news.jar'; version=1 },
    @{ id='short-video'; pg=55484; app=18124; jar='short-video.jar'; version=2 }
)
$started = @()
$attempted = @()
$java = (Get-Command java.exe).Source

function Db-Step($operation, $site) {
    & $java -cp $driver (Join-Path $PSScriptRoot 'CheckFlywayDatabase.java') $operation $site.pg $db $site.version
    if ($LASTEXITCODE -ne 0) { throw "Database check step $operation failed for $($site.id)" }
}

try {
    foreach ($site in $sites) {
        $attempted += $site
        Db-Step create $site
        $env:APP_PORT = $site.app
        $env:SERVER_ADDRESS = '127.0.0.1'
        $env:SPRING_DATASOURCE_URL = "jdbc:postgresql://127.0.0.1:$($site.pg)/$db"
        $env:SPRING_DATASOURCE_USERNAME = "${db}_app"
        $env:SPRING_DATASOURCE_PASSWORD = $env:ADLAB_FLYWAY_TEST_PASSWORD
        $env:SPRING_FLYWAY_URL = $env:SPRING_DATASOURCE_URL
        $env:SPRING_FLYWAY_USER = "${db}_migrate"
        $env:SPRING_FLYWAY_PASSWORD = $env:ADLAB_FLYWAY_TEST_PASSWORD
        $env:SPRING_SQL_INIT_MODE = 'never'
        $env:SPRING_FLYWAY_ENABLED = 'true'
        $env:ADS_FLYWAY_ENABLED = 'true'
        $jar = Join-Path $project "$($site.id)/target/$($site.jar)"
        $process = Start-Process -FilePath $java -WorkingDirectory $project -ArgumentList @('-jar',('"'+$jar+'"')) -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runtime "$($site.id)-flyway.out") -RedirectStandardError (Join-Path $runtime "$($site.id)-flyway.err")
        $started += $process
    }
    foreach ($site in $sites) {
        $ready = $false
        for ($i=0; $i -lt 25; $i++) {
            try { $ready = (Invoke-RestMethod -TimeoutSec 2 "http://127.0.0.1:$($site.app)/api/health").status -eq 'UP' } catch {}
            if ($ready) { break }
            Start-Sleep -Seconds 1
        }
        if (-not $ready) { throw "Flyway startup failed for $($site.id). Check its .runtime log." }
        Db-Step check $site
        Write-Output "PASS $($site.id): Flyway through V$($site.version), separate migration user, restricted application user"
    }
} finally {
    foreach ($process in $started) {
        Stop-Process -Id $process.Id -ErrorAction SilentlyContinue
        Wait-Process -Id $process.Id -Timeout 10 -ErrorAction SilentlyContinue
    }
    foreach ($site in $attempted) { Db-Step cleanup $site }
}
