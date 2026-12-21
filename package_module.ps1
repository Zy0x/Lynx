param(
    [string]$Version = "",
    [switch]$BuildApk,
    [switch]$SkipRust,
    [switch]$NoPrune,
    [switch]$NoSyncUpdateJson
)

# Unified wrapper: delegates directly to canonical tools\pack_module.ps1
$script = Join-Path $PSScriptRoot "tools\pack_module.ps1"
$forward = @{}
if (-not [string]::IsNullOrWhiteSpace($Version)) { $forward["Version"] = $Version }
if ($BuildApk) { $forward["BuildApk"] = $true }
if ($SkipRust) { $forward["SkipRust"] = $true }
if ($NoPrune) { $forward["NoPrune"] = $true }
if ($NoSyncUpdateJson) { $forward["NoSyncUpdateJson"] = $true }
& $script @forward
