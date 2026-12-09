$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$root = Split-Path -Parent $project
$runtime = Join-Path $project '.runtime'
$config = Get-Content -Raw -LiteralPath (Join-Path $runtime 'local.json') | ConvertFrom-Json
$driver = Join-Path $root 'backend/.mvn/repository/org/postgresql/postgresql/42.7.10/postgresql-42.7.10.jar'
$sites = @('shop','ad-platform','news','short-video')
for ($i=0; $i -lt $sites.Count; $i++) {
    [Environment]::SetEnvironmentVariable("ADLAB_CHECK_DB_$i", $config.($sites[$i]), 'Process')
}
try {
    & java.exe -cp $driver (Join-Path $PSScriptRoot 'CheckDatabaseIsolation.java')
    if ($LASTEXITCODE -ne 0) { throw 'Database isolation verification failed' }
} finally {
    for ($i=0; $i -lt $sites.Count; $i++) {
        [Environment]::SetEnvironmentVariable("ADLAB_CHECK_DB_$i", $null, 'Process')
    }
}

$ordinarySites = @(
    'http://127.0.0.1:8101/api/products/backpack',
    'http://127.0.0.1:8103/api/articles/backpack-guide',
    'http://127.0.0.1:8104/api/videos'
)
$adEndpoints = @('http://127.0.0.1:8103/api/articles/backpack-guide/ad','http://127.0.0.1:8104/api/videos/backpack-trail/ad')
$shop = 'http://127.0.0.1:8101'
$null = Invoke-RestMethod "$shop/api/csrf" -SessionVariable merchantSession -TimeoutSec 5
function Invoke-MerchantChange($path, $method, $body, $contentType) {
    $csrf = Invoke-RestMethod "$shop/api/csrf" -WebSession $merchantSession -TimeoutSec 5
    $headers = @{}
    $headers[$csrf.headerName] = $csrf.token
    Invoke-RestMethod "$shop$path" -Method $method -WebSession $merchantSession -Headers $headers `
        -Body $body -ContentType $contentType -TimeoutSec 8
}
$null = Invoke-MerchantChange '/api/merchant/login' Post `
    @{ username = 'merchant'; password = $config.uiPassword } 'application/x-www-form-urlencoded'
$draftPayload = @{
    productId = 'trekking-pole'; title = "Outage test $([Guid]::NewGuid())"; creativeType = 'IMAGE';
    assetUrl = "$shop/media/trekking-pole.webp"; landingUrl = "$shop/products/trekking-pole"; budgetCents = 100;
    startsAt = [DateTime]::UtcNow.AddMinutes(-1).ToString('o'); endsAt = [DateTime]::UtcNow.AddHours(1).ToString('o')
} | ConvertTo-Json -Compress
$draft = Invoke-MerchantChange '/api/merchant/campaigns' Post $draftPayload 'application/json'
$draftPath = "/api/merchant/campaigns/$($draft.submissionId)"
try {
    & (Join-Path $PSScriptRoot 'local.ps1') -Action down -Site ad-platform -Part backend
    $platformPage = Invoke-WebRequest -UseBasicParsing -TimeoutSec 5 'http://127.0.0.1:8102/'
    if ($platformPage.StatusCode -ne 200 -or -not $platformPage.Headers['X-Adlab-Frontend']) { throw 'Platform frontend unavailable' }
    foreach ($url in $ordinarySites) {
        if ((Invoke-WebRequest -TimeoutSec 5 $url).StatusCode -ne 200) { throw "Content unavailable: $url" }
    }
    foreach ($url in $adEndpoints) {
        if ((Invoke-WebRequest -TimeoutSec 6 $url).StatusCode -ne 204) { throw "Expected no advertisement at $url" }
    }
    Write-Output 'PASS ad-platform backend offline; all frontends and other site APIs stay available'
    try {
        $null = Invoke-MerchantChange "$draftPath/submit" Post '{}' 'application/json'
        throw 'Submission succeeded while the platform backend was stopped'
    } catch {
        if ($null -eq $_.Exception.Response -or [int]$_.Exception.Response.StatusCode -ne 502) { throw }
    }
    $drafts = Invoke-RestMethod "$shop/api/merchant/campaigns" -WebSession $merchantSession -TimeoutSec 5
    $pending = $drafts | Where-Object { $_.submissionId -eq $draft.submissionId }
    if ($pending.status -ne 'SUBMITTING' -or $pending.campaignId) { throw 'Timed out draft is not retryable' }
} finally {
    & (Join-Path $PSScriptRoot 'local.ps1') -Action up -Site ad-platform -Part backend
}
if ((Invoke-WebRequest -TimeoutSec 7 $adEndpoints[0]).StatusCode -ne 200) { throw 'Ad service did not recover' }
Write-Output 'PASS ad delivery resumed after platform restored'
$submission = Invoke-MerchantChange "$draftPath/submit" Post '{}' 'application/json'
$retry = Invoke-MerchantChange "$draftPath/submit" Post '{}' 'application/json'
if ($submission.status -ne 'PENDING' -or -not $submission.campaignId -or $submission.campaignId -ne $retry.campaignId) {
    throw 'Submission retry did not reuse the original campaign'
}
Write-Output 'PASS interrupted merchant submission can be retried without creating a second campaign'

try {
    & (Join-Path $PSScriptRoot 'local.ps1') -Action down -Site short-video -Part frontend
    $backend = Invoke-RestMethod -TimeoutSec 5 'http://127.0.0.1:8204/api/health'
    if ($backend.status -ne 'UP') { throw 'Video backend went down with its frontend' }
    $frontDown = $false
    try { $null = Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 'http://127.0.0.1:8104/' } catch { $frontDown = $true }
    if (-not $frontDown) { throw 'Video frontend did not stop' }
    Write-Output 'PASS stopping the short-video frontend leaves its backend and database available'
} finally {
    & (Join-Path $PSScriptRoot 'local.ps1') -Action up -Site short-video -Part frontend
}
