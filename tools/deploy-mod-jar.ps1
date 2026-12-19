param(
    [switch]$Build,
    [string]$TargetDir = "",
    [switch]$Force
)

# Note: Keep this script pure ASCII (UTF-8 without BOM) so Windows PowerShell 5.1
# never mis-decodes Chinese literals under non-UTF-8 system locales.
Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$ProjectRoot = Split-Path -Parent $PSScriptRoot
$ConfigPath = Join-Path $PSScriptRoot "deploy-mods.local.properties"
$GradlePropsPath = Join-Path $ProjectRoot "gradle.properties"
$Utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Read-SimpleProperty {
    param(
        [string]$FilePath,
        [string]$Key
    )
    if (-not (Test-Path -LiteralPath $FilePath)) {
        return $null
    }
    $content = [System.IO.File]::ReadAllText($FilePath, $Utf8NoBom)
    if ($content.Length -gt 0 -and $content[0] -eq [char]0xFEFF) {
        $content = $content.Substring(1)
    }
    foreach ($rawLine in ($content -split "\r?\n")) {
        $line = $rawLine.Trim()
        if ($line.Length -eq 0 -or $line.StartsWith("#")) {
            continue
        }
        $prefix = "$Key="
        if ($line.StartsWith($prefix)) {
            return $line.Substring($prefix.Length).Trim()
        }
    }
    return $null
}

function Get-FileSha256 {
    param([string]$FilePath)
    $sha = [System.Security.Cryptography.SHA256]::Create()
    try {
        $stream = [System.IO.File]::OpenRead($FilePath)
        try {
            $hashBytes = $sha.ComputeHash($stream)
            return ([System.BitConverter]::ToString($hashBytes)).Replace("-", "").ToLowerInvariant()
        } finally {
            $stream.Dispose()
        }
    } finally {
        $sha.Dispose()
    }
}

if ($Build) {
    Push-Location $ProjectRoot
    try {
        Write-Host "[deploy-mod-jar] Running: .\gradlew.bat build --no-daemon" -ForegroundColor Cyan
        & (Join-Path $ProjectRoot "gradlew.bat") build --no-daemon
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle build failed with exit code $LASTEXITCODE"
        }
    } finally {
        Pop-Location
    }
}

if ([string]::IsNullOrWhiteSpace($TargetDir)) {
    $TargetDir = Read-SimpleProperty -FilePath $ConfigPath -Key "deploy.mods.dir"
}
if ([string]::IsNullOrWhiteSpace($TargetDir)) {
    Write-Warning "[deploy-mod-jar] Target mods directory is not configured. Check: $ConfigPath"
    exit 0
}
if (-not (Test-Path -LiteralPath $TargetDir -PathType Container)) {
    Write-Warning "[deploy-mod-jar] Target mods directory does not exist, skipping copy: $TargetDir"
    exit 0
}

$archiveName = Read-SimpleProperty -FilePath $GradlePropsPath -Key "mod_archive_name"
if ([string]::IsNullOrWhiteSpace($archiveName)) {
    $archiveName = Read-SimpleProperty -FilePath $GradlePropsPath -Key "mod_id"
}
$modVersion = Read-SimpleProperty -FilePath $GradlePropsPath -Key "mod_version"
$libsDir = Join-Path $ProjectRoot "build\libs"

if ([string]::IsNullOrWhiteSpace($archiveName) -or [string]::IsNullOrWhiteSpace($modVersion)) {
    throw "Cannot read mod_archive_name/mod_id or mod_version from $GradlePropsPath"
}

$expectedJarName = "$archiveName-$modVersion.jar"
$sourceJarPath = Join-Path $libsDir $expectedJarName
if (-not (Test-Path -LiteralPath $sourceJarPath -PathType Leaf)) {
    throw "Built jar not found: $sourceJarPath (run with -Build or .\gradlew.bat build first)"
}

$destJarPath = Join-Path $TargetDir $expectedJarName
$srcItem = Get-Item -LiteralPath $sourceJarPath
$srcHash = Get-FileSha256 -FilePath $sourceJarPath

$oldActiveJars = @(Get-ChildItem -LiteralPath $TargetDir -File | Where-Object {
    $_.Name.StartsWith("$archiveName-", [System.StringComparison]::OrdinalIgnoreCase) -and
    $_.Name.EndsWith(".jar", [System.StringComparison]::OrdinalIgnoreCase) -and
    -not $_.Name.EndsWith("-sources.jar", [System.StringComparison]::OrdinalIgnoreCase) -and
    -not $_.Name.EndsWith("-javadoc.jar", [System.StringComparison]::OrdinalIgnoreCase) -and
    -not $_.Name.Equals($expectedJarName, [System.StringComparison]::OrdinalIgnoreCase)
})

$action = "DEPLOYED"
$skipCopy = $false
if (Test-Path -LiteralPath $destJarPath -PathType Leaf) {
    $action = "REPLACED"
    if (-not $Force) {
        $dstItem = Get-Item -LiteralPath $destJarPath
        if ($dstItem.Length -eq $srcItem.Length) {
            $dstHash = Get-FileSha256 -FilePath $destJarPath
            if ($dstHash -eq $srcHash) {
                $skipCopy = $true
                $action = "UP_TO_DATE"
            }
        }
    }
}

if (-not $skipCopy) {
    $tmpPath = "$destJarPath.deploy.tmp"
    try {
        [System.IO.File]::Copy($sourceJarPath, $tmpPath, $true)
        $tmpItem = Get-Item -LiteralPath $tmpPath
        if ($tmpItem.Length -ne $srcItem.Length) {
            throw "Temp copy size mismatch: expected $($srcItem.Length), got $($tmpItem.Length)"
        }
        if (Test-Path -LiteralPath $destJarPath -PathType Leaf) {
            try {
                [System.IO.File]::Replace($tmpPath, $destJarPath, $null, $true)
            } catch {
                [System.IO.File]::Copy($tmpPath, $destJarPath, $true)
                Remove-Item -LiteralPath $tmpPath -Force -ErrorAction SilentlyContinue
            }
        } else {
            [System.IO.File]::Move($tmpPath, $destJarPath)
        }
    } catch {
        if (Test-Path -LiteralPath $tmpPath) {
            Remove-Item -LiteralPath $tmpPath -Force -ErrorAction SilentlyContinue
        }
        throw "Failed to copy jar to mods (Minecraft may be locking the file). Close the game and retry. Error: $($_.Exception.Message)"
    }
}

$removedOld = @()
foreach ($oldJar in $oldActiveJars) {
    try {
        Remove-Item -LiteralPath $oldJar.FullName -Force
        $removedOld += $oldJar.Name
    } catch {
        Write-Warning "[deploy-mod-jar] Failed to remove old active jar '$($oldJar.Name)': $($_.Exception.Message)"
    }
}

Write-Host "[deploy-mod-jar] $action" -ForegroundColor Green
Write-Host "  Source : $sourceJarPath ($($srcItem.Length) bytes, sha256=$($srcHash.Substring(0, 12)))"
Write-Host "  Target : $destJarPath"
if ($removedOld.Count -gt 0) {
    Write-Host "  Removed old jar(s): $($removedOld -join ', ')" -ForegroundColor Yellow
}
