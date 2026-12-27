# Build and verify the Minecraft 1.20.1 Forge mod using an installed Forge client.
# Example: ./scripts/build-forge.ps1 -ForgeHome 'D:\MC\.minecraft' -ForgeVersion 47.4.28
[CmdletBinding()]
param(
    [string]$ForgeHome = $env:FORGE_HOME,
    [string]$ForgeVersion,
    [string]$BuildRoot,
    [string]$MixinExtras,
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
if (-not $ForgeHome) { throw 'Set FORGE_HOME or pass -ForgeHome pointing to the folder containing libraries.' }
$HomePath = (Resolve-Path -LiteralPath $ForgeHome).ProviderPath
$ForgeDirectory = Join-Path $HomePath 'libraries/net/minecraftforge/forge'
if (-not $ForgeVersion) {
    $Installed = Get-ChildItem -LiteralPath $ForgeDirectory -Directory | Where-Object {
        $_.Name -match '^1\.20\.1-(47\.\d+\.\d+)$' -and [version]$Matches[1] -ge [version]'47.2.0' -and
        (Test-Path -LiteralPath (Join-Path $_.FullName "forge-$($_.Name)-client.jar")) -and
        (Test-Path -LiteralPath (Join-Path $_.FullName "forge-$($_.Name)-universal.jar"))
    } | Sort-Object { [version]($_.Name.Split('-')[1]) } -Descending | Select-Object -First 1
    if (-not $Installed) { throw "No installed Forge 1.20.1 client (47.2.0+) in $ForgeDirectory" }
    $ForgeVersion = $Installed.Name.Split('-')[1]
}
if ($ForgeVersion -notmatch '^47\.\d+\.\d+$' -or [version]$ForgeVersion -lt [version]'47.2.0') {
    throw "Expected a Forge 1.20.1 version between 47.2.0 and 48.0.0 (exclusive upper bound)."
}
$Tasks = @("-PforgeHome=$HomePath", "-PforgeVersion=$ForgeVersion")
if ($BuildRoot) { $Tasks += "-PbuildRoot=$([IO.Path]::GetFullPath($BuildRoot))" }
if ($MixinExtras) { $Tasks += "-PforgeExtras=$((Resolve-Path -LiteralPath $MixinExtras).ProviderPath)" }
if ($Offline) { $Tasks += '--offline' }
$Tasks += ':fabric-1.20.1:forgeCheck'
Write-Output "Checking BetterLitematica against Forge 1.20.1-$ForgeVersion"
& (Join-Path $PSScriptRoot 'build.ps1') -Tasks $Tasks
$OutputPath = if ($BuildRoot) { Join-Path $BuildRoot 'fabric-1.20.1/forge/libs' } else {
    Join-Path (Split-Path -Parent $PSScriptRoot) 'fabric-1.20.1/build/forge/libs'
}
Get-ChildItem -LiteralPath $OutputPath -Filter 'betterlitematica-forge-1.20.1-*.jar' |
    Select-Object -ExpandProperty FullName
