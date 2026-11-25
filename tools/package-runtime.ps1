[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string] $DistPath,

    [string] $OutputPath
)

$ErrorActionPreference = "Stop"

$dist = (Resolve-Path -LiteralPath $DistPath).Path
if (-not (Test-Path -LiteralPath $dist -PathType Container)) {
    throw "DistPath must be a directory: $DistPath"
}

# These are the files required by the Android WebView host and upstream page.
$requiredFiles = @(
    "play.html",
    "play.mjs",
    "boot_web.mjs",
    "boot.mjs",
    "boot.wasm",
    "isaac.segs.bin",
    "instance_index.json",
    "dist.json"
)

$missing = @($requiredFiles | Where-Object {
    -not (Test-Path -LiteralPath (Join-Path $dist $_) -PathType Leaf)
})
if ($missing.Count -gt 0) {
    throw "This is not a complete shipping dist. Missing: $($missing -join ', '). Build it with scripts/recomp/assets/ship.py."
}

$instanceDir = Join-Path $dist "instance"
if (-not (Test-Path -LiteralPath $instanceDir -PathType Container)) {
    throw "The dist has no instance/ game-data directory."
}

# Confirm the lazy-file index points to files that are actually present.
$index = Get-Content -LiteralPath (Join-Path $dist "instance_index.json") -Raw | ConvertFrom-Json
if ($null -eq $index -or @($index).Count -eq 0) {
    throw "instance_index.json is empty or invalid."
}
foreach ($entry in $index) {
    if ([string]::IsNullOrWhiteSpace([string]$entry.p)) {
        throw "instance_index.json contains an entry without a path."
    }
    $relative = ([string]$entry.p).Replace("/", [IO.Path]::DirectorySeparatorChar)
    if ([IO.Path]::IsPathRooted($relative) -or $relative.Contains(":") -or
        $relative.Split([IO.Path]::DirectorySeparatorChar) -contains "..") {
        throw "instance_index.json contains an unsafe path: $($entry.p)"
    }
    $file = Join-Path $instanceDir $relative
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) {
        throw "The instance index references a missing file: instance/$($entry.p)"
    }
}

if ([string]::IsNullOrWhiteSpace($OutputPath)) {
    $parent = Split-Path -Parent $dist
    $OutputPath = Join-Path $parent "isaac-android-runtime.zip"
}
$outputFull = [IO.Path]::GetFullPath($OutputPath)
$outputParent = Split-Path -Parent $outputFull
if (-not (Test-Path -LiteralPath $outputParent -PathType Container)) {
    New-Item -ItemType Directory -Path $outputParent -Force | Out-Null
}

Add-Type -AssemblyName System.IO.Compression.FileSystem
$tempZip = Join-Path $outputParent ([IO.Path]::GetRandomFileName() + ".zip")
try {
    # false means archive the dist contents at ZIP root, not the parent folder.
    [IO.Compression.ZipFile]::CreateFromDirectory(
        $dist,
        $tempZip,
        [IO.Compression.CompressionLevel]::Optimal,
        $false
    )

    if (Test-Path -LiteralPath $outputFull) {
        Remove-Item -LiteralPath $outputFull -Force
    }
    Move-Item -LiteralPath $tempZip -Destination $outputFull
}
finally {
    if (Test-Path -LiteralPath $tempZip) {
        Remove-Item -LiteralPath $tempZip -Force
    }
}

$zipInfo = Get-Item -LiteralPath $outputFull
Write-Host "Android runtime ZIP created:"
Write-Host $zipInfo.FullName
Write-Host ("Size: {0:N2} GiB" -f ($zipInfo.Length / 1GB))
Write-Host "Import this ZIP in Isaac Android. It contains the locally-built game distribution; do not upload or publish it."
