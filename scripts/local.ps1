param(
    [ValidateSet('up','status','down','restart-apps','credentials')][string]$Action = 'up',
    [Alias('Site')][ValidateSet('all','shop','ad-platform','news','short-video')][string]$Only = 'all',
    [ValidateSet('all','frontend','backend')][string]$Part = 'all'
)
$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$workspace = Split-Path -Parent $project
$runtime = Join-Path $project '.runtime'
$bin = Join-Path $workspace '.tools/postgresql-17.11/bin'
$state = Join-Path $runtime 'local.json'
$sites = @(
    @{ id='shop'; port=8101; api=8201; pg=55481; db='shop_db'; jar='shop.jar'; frontend='web' },
    @{ id='ad-platform'; port=8102; api=8202; pg=55482; db='ad_platform_db'; jar='ad-platform.jar'; frontend='frontend' },
    @{ id='news'; port=8103; api=8203; pg=55483; db='news_db'; jar='ad-news.jar'; frontend='web' },
    @{ id='short-video'; port=8104; api=8204; pg=55484; db='video_db'; jar='short-video.jar'; frontend='web' }
)
if ($Only -ne 'all') { $sites = @($sites | Where-Object id -eq $Only) }
$previewScript = Join-Path $PSScriptRoot 'preview.mjs'

function Site-Status {
    foreach ($site in $sites) {
        $url = "http://127.0.0.1:$($site.port)"
        $frontend = try { if ((Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 "$url/").Headers['X-Adlab-Frontend']) {'UP'} else {'OFFLINE'} } catch {'OFFLINE'}
        $backend = try { (Invoke-RestMethod -TimeoutSec 2 "http://127.0.0.1:$($site.api)/api/health").status } catch {'OFFLINE'}
        [pscustomobject]@{ Site=$site.id; URL=$url; Frontend=$frontend; Backend=$backend }
    }
}

if ($Action -eq 'status') { Site-Status; return }

function Stop-SiteProcess($pidPath, [string[]]$expectedPaths, [string]$argument = '') {
    if (-not (Test-Path -LiteralPath $pidPath)) { return }
    $identity = @(Get-Content -LiteralPath $pidPath)
    $process = Get-Process -Id ([int]$identity[0]) -ErrorAction SilentlyContinue
    if (-not $process) { return }
    if ($identity.Count -ge 2) {
        if ($process.StartTime.ToUniversalTime().Ticks -ne [long]$identity[1]) { return }
    } else {
        $legacy = Get-CimInstance Win32_Process -Filter "ProcessId=$($process.Id)" -ErrorAction SilentlyContinue
        if (-not ($legacy -and $legacy.CommandLine)) { return }
        $line = $legacy.CommandLine.Replace('/','\')
        $matchesPath = $expectedPaths | Where-Object { $line.Contains($_.Replace('/','\')) }
        if (-not $matchesPath -or -not $line.Contains($argument.Replace('/','\'))) { return }
    }
    Stop-Process -InputObject $process
    Wait-Process -InputObject $process -Timeout 10 -ErrorAction SilentlyContinue
}

function Save-SiteProcess($pidPath, $process) {
    $identity = @($process.Id)
    if (-not $process.HasExited) { $identity += $process.StartTime.ToUniversalTime().Ticks }
    Set-Content -LiteralPath $pidPath -Value $identity
}

if ($Action -in 'down','restart-apps') {
    foreach ($site in $sites) {
        if ($Part -ne 'backend') {
            $front = Join-Path $project "$($site.id)/$($site.frontend)"
            Stop-SiteProcess (Join-Path $runtime "$($site.id)-frontend.pid") @($previewScript) $front
        }
        if ($Part -ne 'frontend') {
            $jar = Join-Path $project "$($site.id)/target/$($site.jar)"
            $image = Join-Path $runtime "$($site.id)-running.jar"
            Stop-SiteProcess (Join-Path $runtime "$($site.id)-app.pid") @($jar, $image)
        }
        $data = Join-Path $runtime "$($site.id)-pg"
        if ($Action -eq 'down' -and $Part -eq 'all' -and (Test-Path -LiteralPath (Join-Path $data 'postmaster.pid'))) {
            Push-Location -LiteralPath $data
            try { & (Join-Path $bin 'pg_ctl.exe') stop -D . -m fast -w -t 15 } finally { Pop-Location }
        }
    }
    if ($Action -eq 'down') { return }
}

New-Item -ItemType Directory -Force -Path $runtime | Out-Null

if ($Part -ne 'backend' -and $Action -ne 'credentials') {
    $node = (Get-Command node.exe).Source
    foreach ($site in $sites) {
        $url="http://127.0.0.1:$($site.port)/"
        try { if ((Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 $url).Headers['X-Adlab-Frontend']) { continue } } catch {}
        $front = Join-Path $project "$($site.id)/$($site.frontend)"
        if (-not (Test-Path -LiteralPath (Join-Path $front 'dist/index.html'))) { throw "Build $front first using npm ci and npm run build." }
        $p=Start-Process -FilePath $node -ArgumentList @('"'+$previewScript+'"', '"'+$front+'"', $site.port, $site.api) -WorkingDirectory $front -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runtime "$($site.id)-frontend.out") -RedirectStandardError (Join-Path $runtime "$($site.id)-frontend.err")
        Save-SiteProcess (Join-Path $runtime "$($site.id)-frontend.pid") $p
        $ready=$false
        for ($try=0; $try -lt 15; $try++) {
            try { if ((Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 $url).Headers['X-Adlab-Frontend']) { $ready=$true; break } } catch {}
            Start-Sleep -Milliseconds 500
        }
        if (-not $ready) { throw "Frontend failed to start: $($site.id). Check .runtime/$($site.id)-frontend.err" }
    }
}
if ($Part -eq 'frontend' -and $Action -ne 'credentials') { Site-Status; return }

if (-not (Test-Path -LiteralPath $state)) {
    $config = [ordered]@{ uiPassword=[guid]::NewGuid().ToString('N') }
    foreach ($key in 'shop','ad-platform','news','short-video') { $config[$key]=[guid]::NewGuid().ToString('N') }
    foreach ($key in 'shopToken','newsToken','videoToken') { $config[$key]=[guid]::NewGuid().ToString('N') }
    $config | ConvertTo-Json | Set-Content -LiteralPath $state -Encoding utf8
}
$config = Get-Content -Raw -LiteralPath $state | ConvertFrom-Json
if ($Action -eq 'credentials') {
    [pscustomobject]@{
        Anonymous='Shop, news and short-video pages'; Platform='admin, advertiser, news-publisher, video-publisher'
        SiteEditors='merchant, news-editor, video-editor'; Password=$config.uiPassword
    }
    return
}

$java = (Get-Command java.exe).Source
$driver = Join-Path $workspace 'backend/.mvn/repository/org/postgresql/postgresql/42.7.10/postgresql-42.7.10.jar'
$bootstrap = Join-Path $runtime 'pg-bootstrap.txt'
if (-not (Test-Path -LiteralPath $bootstrap)) {
    $scratch = Join-Path $env:TEMP ('adlab-pg-' + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Force -Path $scratch | Out-Null
    foreach ($part in 'bin','lib','share') { Copy-Item -LiteralPath (Join-Path (Split-Path -Parent $bin) $part) -Destination $scratch -Recurse }
    $passwordFile = Join-Path $scratch 'password.txt'
    Set-Content -LiteralPath $passwordFile -Value ([guid]::NewGuid().ToString('N')) -Encoding ascii -NoNewline
    Push-Location -LiteralPath $scratch
    try {
        & '.\bin\initdb.exe' -D cluster -U postgres -A scram-sha-256 "--pwfile=$passwordFile" --encoding=UTF8 --locale=C
        if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL initialization failed' }
        foreach ($key in 'shop','ad-platform','news','short-video') {
            $data = Join-Path $runtime "$key-pg"
            if (-not (Test-Path -LiteralPath $data)) { Copy-Item -LiteralPath (Join-Path $scratch 'cluster') -Destination $data -Recurse }
        }
        Copy-Item -LiteralPath $passwordFile -Destination $bootstrap
    } finally { Pop-Location }
}

function With-Environment($variables, [scriptblock]$task) {
    $saved=@{}
    try {
        foreach ($key in $variables.Keys) {
            $saved[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
            [Environment]::SetEnvironmentVariable($key, [string]$variables[$key], 'Process')
        }
        & $task
    } finally {
        foreach ($key in $saved.Keys) { [Environment]::SetEnvironmentVariable($key, $saved[$key], 'Process') }
    }
}

foreach ($site in $sites) {
    $data = Join-Path $runtime "$($site.id)-pg"
    $postgresPidFile = Join-Path $data 'postmaster.pid'
    $dbProcess = $null
    if (Test-Path -LiteralPath $postgresPidFile) {
        $dbPid = [int](Get-Content -LiteralPath $postgresPidFile -TotalCount 1)
        $dbProcess = Get-Process -Id $dbPid -ErrorAction SilentlyContinue | Where-Object ProcessName -eq 'postgres'
    }
    if (-not $dbProcess) {
        Start-Process -FilePath (Join-Path $bin 'postgres.exe') -ArgumentList @('-D','.','-h','127.0.0.1','-p', $site.pg, '-c','max_connections=30') -WorkingDirectory $data -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runtime "$($site.id)-pg.out") -RedirectStandardError (Join-Path $runtime "$($site.id)-pg.err")
    }
}

foreach ($site in $sites) {
    $variables = @{ ADLAB_LOCAL_DB_ADMIN=(Get-Content -Raw -LiteralPath $bootstrap); ADLAB_LOCAL_DB_PASSWORD=$config.($site.id) }
    With-Environment $variables {
        & $java -cp $driver (Join-Path $PSScriptRoot 'LocalDatabase.java') $site.pg $site.db
        if ($LASTEXITCODE -ne 0) { throw "Cannot prepare $($site.db). Check its PostgreSQL log in .runtime." }
    }
}

foreach ($site in $sites) {
    try { $null = Invoke-RestMethod -TimeoutSec 2 "http://127.0.0.1:$($site.api)/api/health"; continue } catch {}
    $jar = Join-Path $project "$($site.id)/target/$($site.jar)"
    if (-not (Test-Path -LiteralPath $jar)) { throw "Build $($site.id) first. Missing $jar" }
    $runnable = Join-Path $runtime "$($site.id)-running.jar"
    Copy-Item -LiteralPath $jar -Destination $runnable -Force
    $environment = @{
        APP_PORT=$site.api; SERVER_ADDRESS='127.0.0.1'; SPRING_FLYWAY_ENABLED='false'; ADS_FLYWAY_ENABLED='false'
        SPRING_SQL_INIT_MODE='always'; SPRING_SQL_INIT_SCHEMA_LOCATIONS='classpath:db/migration/V1__schema.sql'
        SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:$($site.pg)/$($site.db)"
        SPRING_DATASOURCE_USERNAME='site_app'; SPRING_DATASOURCE_PASSWORD=$config.($site.id)
        PARTNER_BASE_URL='http://127.0.0.1:8202'
    }
    switch ($site.id) {
        'shop' { $environment.PARTNER_TOKEN=$config.shopToken; $environment.SHOP_MERCHANT_USERNAME='merchant'; $environment.SHOP_MERCHANT_PASSWORD=$config.uiPassword }
        'ad-platform' {
            $environment.SPRING_SQL_INIT_SCHEMA_LOCATIONS='classpath:db/migration/V1__schema.sql,classpath:db/migration/V2__ad_arrival.sql'
            $environment.ADS_SHOP_PUBLIC_ORIGIN='http://127.0.0.1:8101'
            $environment.ADS_SHOP_TOKEN=$config.shopToken; $environment.ADS_NEWS_TOKEN=$config.newsToken; $environment.ADS_VIDEO_TOKEN=$config.videoToken
            $environment.SERVER_SERVLET_SESSION_COOKIE_NAME='ADLAB_PLATFORM'
            $environment.ADS_ADMIN_USERNAME='admin'; $environment.ADS_ADVERTISER_USERNAME='advertiser'
            $environment.ADS_NEWS_USERNAME='news-publisher'; $environment.ADS_VIDEO_USERNAME='video-publisher'
            foreach ($actor in 'ADMIN','ADVERTISER','NEWS','VIDEO') { $environment["ADS_${actor}_PASSWORD"]=$config.uiPassword }
        }
        'news' { $environment.PARTNER_TOKEN=$config.newsToken; $environment.NEWS_ADMIN_USERNAME='news-editor'; $environment.NEWS_ADMIN_PASSWORD=$config.uiPassword }
        'short-video' {
            $environment.PARTNER_TOKEN=$config.videoToken; $environment.VIDEO_PUBLISHER_USERNAME='video-editor'; $environment.VIDEO_PUBLISHER_PASSWORD=$config.uiPassword
            $environment.SPRING_SQL_INIT_SCHEMA_LOCATIONS='classpath:db/migration/V1__create_video_site.sql,classpath:db/migration/V2__video_landing.sql'
        }
    }
    With-Environment $environment {
        $p=Start-Process -FilePath $java -ArgumentList @('-jar', ('"'+$runnable+'"')) -WorkingDirectory $project -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runtime "$($site.id)-app.out") -RedirectStandardError (Join-Path $runtime "$($site.id)-app.err")
        Save-SiteProcess (Join-Path $runtime "$($site.id)-app.pid") $p
    }
}

$unavailable = @()
foreach ($site in $sites) {
    $ready=$false
    for ($try=0; $try -lt 24; $try++) {
        try { $null=Invoke-RestMethod -TimeoutSec 2 "http://127.0.0.1:$($site.api)/api/health"; $ready=$true; break }
        catch { Start-Sleep -Milliseconds 900 }
    }
    if (-not $ready) { $unavailable += $site.id }
}
Site-Status
if ($unavailable.Count) { throw "Site(s) not ready: $($unavailable -join ', '). Check the app logs under .runtime." }
