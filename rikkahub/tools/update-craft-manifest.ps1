param(
    [string]$ManifestPath = (Join-Path $PSScriptRoot '../app/src/main/assets/craft/manifest.json'),
    [string]$RootManifestPath = (Join-Path $PSScriptRoot '../../craft/manifest.json'),
    [string]$DownloadDir = 'D:\.Luzzy\Temp\craft-manifest',
    [switch]$CheckOnly
)

$ErrorActionPreference = 'Stop'
$manifestPath = (Resolve-Path $ManifestPath).Path
$manifest = Get-Content -Raw -LiteralPath $manifestPath | ConvertFrom-Json
$backup = Join-Path $DownloadDir ('manifest-before-' + [Guid]::NewGuid().ToString('N') + '.json')
New-Item -ItemType Directory -Force -Path $DownloadDir | Out-Null
Copy-Item -LiteralPath $manifestPath -Destination $backup

$headers = @{
    'Accept' = 'application/vnd.github+json'
    'User-Agent' = 'LuzzyRi-Craft-Manifest-Updater'
}

foreach ($app in $manifest.apps) {
    $release = Invoke-RestMethod -Headers $headers -Uri "https://api.github.com/repos/storytold/$($app.id)/releases/latest"
    $version = $release.tag_name -replace '^v', ''
    $asset = $release.assets | Where-Object { $_.name -like '*linux-aarch64.tar.gz' } | Select-Object -First 1
    if ($null -eq $asset) {
        throw "$($app.id) $($release.tag_name) 没有 linux-aarch64.tar.gz 资产"
    }

    $sha256 = $null
    if ($asset.digest -match '^sha256:([0-9a-fA-F]{64})$') {
        $sha256 = $Matches[1].ToLowerInvariant()
    } else {
        $archive = Join-Path $DownloadDir $asset.name
        Invoke-WebRequest -Headers $headers -Uri $asset.browser_download_url -OutFile $archive
        $sha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $archive).Hash.ToLowerInvariant()
        Remove-Item -LiteralPath $archive -Force
    }

    $app.version = $version
    $app.assets.'arm64-v8a'.url = $asset.browser_download_url
    $app.assets.'arm64-v8a'.sha256 = $sha256
    $app.assets.'arm64-v8a'.size = [long]$asset.size
    Write-Host "$($app.id): $($app.version) -> $version ($([math]::Round($asset.size / 1MB, 1)) MB)"
}

$manifest.generatedAt = (Get-Date).ToString('yyyy-MM-dd')
$json = $manifest | ConvertTo-Json -Depth 20
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$candidate = Join-Path $DownloadDir 'manifest-candidate.json'
[System.IO.File]::WriteAllText($candidate, $json + [Environment]::NewLine, $utf8NoBom)
$rootManifestPath = [System.IO.Path]::GetFullPath($RootManifestPath)
if (-not $CheckOnly) {
    [System.IO.File]::WriteAllText($manifestPath, $json + [Environment]::NewLine, $utf8NoBom)
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $rootManifestPath) | Out-Null
    [System.IO.File]::WriteAllText($rootManifestPath, $json + [Environment]::NewLine, $utf8NoBom)
}

Write-Host ''
Write-Host 'Manifest diff:'
$diffOutput = & git diff --no-index -- $backup $candidate 2>&1
$diffOutput | ForEach-Object { Write-Host $_ }
if ($LASTEXITCODE -gt 1) { throw "git diff failed: $LASTEXITCODE" }
if (Test-Path -LiteralPath $rootManifestPath) {
    $rootDiff = & git diff --no-index -- $rootManifestPath $candidate 2>&1
    $rootDiff | ForEach-Object { Write-Host $_ }
    if ($LASTEXITCODE -gt 1) { throw "git diff failed: $LASTEXITCODE" }
}
Write-Host ''
Write-Host "Backup: $backup"
Write-Host "Repository manifest: $rootManifestPath"
if ($CheckOnly) {
    Write-Host 'CheckOnly: manifests were not modified.'
} else {
    Write-Host 'Manifests updated. Review the diff before committing.'
}
