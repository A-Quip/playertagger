# Builds one jar per supported Minecraft version and collects them into dist/.
# The target list must match the `targets` table in build.gradle.
$ErrorActionPreference = 'Stop'

$targets = @('1.18.2', '1.19.2', '1.19.4', '1.20.1', '1.20.4', '1.20.6', '1.21.1', '1.21.4', '1.21.5', '1.21.8', '1.21.11')

$dist = Join-Path $PSScriptRoot 'dist'
New-Item -ItemType Directory -Force $dist | Out-Null

foreach ($target in $targets) {
    Write-Host "=== Building for Minecraft $target ===" -ForegroundColor Cyan
    & (Join-Path $PSScriptRoot 'gradlew.bat') build "-Pmc_target=$target"
    if ($LASTEXITCODE -ne 0) {
        Write-Error "Build failed for $target"
        exit 1
    }
    # build/libs accumulates jars across runs; take only the newest for this target.
    Get-ChildItem (Join-Path $PSScriptRoot 'build\libs') -Filter "*mc$target.jar" |
        Where-Object { $_.Name -notlike '*-sources*' } |
        Sort-Object LastWriteTime |
        Select-Object -Last 1 |
        Copy-Item -Destination $dist -Force
}

Write-Host "=== Merging into the single multi-version jar ===" -ForegroundColor Cyan
$props = Get-Content (Join-Path $PSScriptRoot 'gradle.properties')
$modVersion = ($props | Where-Object { $_ -match '^mod_version=' }) -replace '^mod_version=', ''
$minLoader = ($props | Where-Object { $_ -match '^min_loader_version=' }) -replace '^min_loader_version=', ''
$mergedVersion = "$modVersion+multi"
$mergeDir = Join-Path $PSScriptRoot 'build\merged'
if (Test-Path $mergeDir) { Remove-Item -Recurse -Force $mergeDir }
New-Item -ItemType Directory -Force (Join-Path $mergeDir 'META-INF') | Out-Null

# Overlay every per-version jar. Family classes live in disjoint packages; the shared
# classes are identical in each jar, so overwrite order does not matter.
foreach ($target in $targets) {
    $jar = Get-ChildItem $dist -Filter "*mc$target.jar" | Sort-Object LastWriteTime | Select-Object -Last 1
    $extract = Join-Path $mergeDir '..\merged-tmp'
    if (Test-Path $extract) { Remove-Item -Recurse -Force $extract }
    Expand-Archive -Path $jar.FullName -DestinationPath $extract
    Remove-Item (Join-Path $extract 'fabric.mod.json') -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force (Join-Path $extract 'META-INF') -ErrorAction SilentlyContinue
    Copy-Item -Recurse -Force (Join-Path $extract '*') $mergeDir
    Remove-Item -Recurse -Force $extract
}

# One manifest for the merged jar. The loom attributes tell tooling the mixin
# annotations are inline-remapped to intermediary (no refmaps).
$manifest = "Manifest-Version: 1.0`r`nFabric-Jar-Type: classes`r`nFabric-Loom-Mixin-Remap-Type: static`r`nFabric-Mapping-Namespace: intermediary`r`n"
[System.IO.File]::WriteAllText((Join-Path $mergeDir 'META-INF\MANIFEST.MF'), $manifest)

# The merged manifest lists every family's mixin config; the mod's mixin plugin
# activates only the one matching the detected game version at runtime.
$modJson = Get-Content (Join-Path $PSScriptRoot 'merged.fabric.mod.json') -Raw
$modJson = $modJson.Replace('${version}', $mergedVersion).Replace('${min_loader}', $minLoader)
[System.IO.File]::WriteAllText((Join-Path $mergeDir 'fabric.mod.json'), $modJson)

$mergedJar = Join-Path $dist "playertagger-$mergedVersion.jar"
if (Test-Path $mergedJar) { Remove-Item -Force $mergedJar }
Push-Location $mergeDir
& jar cfM $mergedJar .
Pop-Location
if ($LASTEXITCODE -ne 0) {
    Write-Error "Merging failed"
    exit 1
}

Write-Host "Done. Jars collected in $dist" -ForegroundColor Green
Get-ChildItem $dist -Filter '*.jar' | ForEach-Object { Write-Host "  $($_.Name)" }
Write-Host "Single multi-version jar: $mergedJar" -ForegroundColor Green
