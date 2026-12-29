<#
.SYNOPSIS
    Measures StreamFlow frame pacing, memory and cold-start time on a connected Android TV / phone.

.DESCRIPTION
    Uses only adb shell commands (no root). Run against a RELEASE build for representative numbers;
    debug Compose builds are much slower.

.EXAMPLE
    .\scripts\perf-check.ps1 -Scenario scroll
    .\scripts\perf-check.ps1 -Scenario coldstart
    .\scripts\perf-check.ps1 -Scenario all -Interactive
#>
param(
    [ValidateSet("scroll", "sidebar", "details", "back", "coldstart", "all")]
    [string]$Scenario = "all",
    [switch]$Interactive,
    [string]$Package = "com.streamflow.app",
    [string]$Component = "com.streamflow.app/.MainActivity",
    [int]$Steps = 30,
    [int]$StepDelayMs = 120
)

$ErrorActionPreference = "Stop"

function Test-Adb {
    $adb = Get-Command adb -ErrorAction SilentlyContinue
    if (-not $adb) {
        throw "adb was not found on PATH. Install Android platform-tools and connect the device."
    }
    $devices = (& adb devices) | Select-String "device$"
    if (-not $devices) {
        throw "No adb device/emulator is connected. Connect the Hisense A71F over USB or adb-over-network first."
    }
}

function Invoke-Adb {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Args)
    & adb @Args | Out-Null
}

function Start-StreamFlow {
    Invoke-Adb shell am force-stop $Package
    Invoke-Adb shell am start -n $Component
    Start-Sleep -Seconds 3
}

function Reset-FrameStats {
    Invoke-Adb shell dumpsys gfxinfo $Package reset
}

function Send-KeySequence {
    param([string[]]$Keys, [int]$Count, [int]$DelayMs)
    for ($i = 0; $i -lt $Count; $i++) {
        $key = $Keys[$i % $Keys.Length]
        Invoke-Adb shell input keyevent $key
        Start-Sleep -Milliseconds $DelayMs
    }
}

function Wait-ForUser {
    param([string]$Prompt)
    if ($Interactive) {
        Read-Host "$Prompt`nPress Enter when the interaction is finished" | Out-Null
    }
}

function Get-FrameStats {
    $raw = (& adb shell dumpsys gfxinfo $Package) -join "`n"
    if ($raw -notmatch "Total frames rendered") {
        return [pscustomobject]@{
            TotalFrames = 0; JankyFrames = 0; JankyPercent = "n/a"
            P50 = "n/a"; P90 = "n/a"; P95 = "n/a"; P99 = "n/a"
        }
    }
    $total = if ($raw -match "Total frames rendered:\s*(\d+)") { [int]$Matches[1] } else { 0 }
    $janky = if ($raw -match "Janky frames:\s*(\d+)") { [int]$Matches[1] } else { 0 }
    $pct = if ($total -gt 0) { [math]::Round(($janky * 100.0) / $total, 2) } else { "n/a" }
    $percentiles = @{}
    foreach ($name in "50th", "90th", "95th", "99th") {
        if ($raw -match "${name} percentile:\s*(\d+)ms") { $percentiles[$name] = "$($Matches[1])ms" }
        else { $percentiles[$name] = "n/a" }
    }
    return [pscustomobject]@{
        TotalFrames = $total
        JankyFrames = $janky
        JankyPercent = if ($total -gt 0) { "$pct%" } else { "n/a" }
        P50 = $percentiles["50th"]
        P90 = $percentiles["90th"]
        P95 = $percentiles["95th"]
        P99 = $percentiles["99th"]
    }
}

function Get-MemoryPssMb {
    $raw = (& adb shell dumpsys meminfo $Package) -join "`n"
    if ($raw -match "TOTAL PSS:\s*([\d,]+)") { return "$($Matches[1]) KB" }
    if ($raw -match "TOTAL\s+([\d,]+)") { return "$($Matches[1]) KB" }
    return "n/a"
}

function Measure-ColdStart {
    Invoke-Adb shell am force-stop $Package
    Start-Sleep -Seconds 1
    $output = (& adb shell am start -W -n $Component) -join "`n"
    $thisTime = if ($output -match "TotalTime:\s*(\d+)") { "$($Matches[1]) ms" } else { "n/a" }
    $waitTime = if ($output -match "WaitTime:\s*(\d+)") { "$($Matches[1]) ms" } else { "n/a" }
    return [pscustomobject]@{ TotalTime = $thisTime; WaitTime = $waitTime }
}

function Measure-Scenario {
    param([string]$Name, [string[]]$Keys, [int]$Count)
    Reset-FrameStats
    if ($IsWindows -or $PSVersionTable.PSEdition -eq "Desktop") {
        # Windows PowerShell has no $IsWindows; the variable is null there.
    }
    Send-KeySequence -Keys $Keys -Count $Count -DelayMs $StepDelayMs
    Start-Sleep -Milliseconds 500
    $stats = Get-FrameStats
    [pscustomobject]@{
        Scenario = $Name
        Frames = $stats.TotalFrames
        Janky = $stats.JankyFrames
        JankyPercent = $stats.JankyPercent
        P50 = $stats.P50
        P90 = $stats.P90
        P95 = $stats.P95
        P99 = $stats.P99
        Mem = Get-MemoryPssMb
    }
}

Test-Adb

if ($Scenario -eq "coldstart" -or $Scenario -eq "all") {
    $cold = Measure-ColdStart
    Write-Host "Cold start ($Component): TotalTime=$($cold.TotalTime) WaitTime=$($cold.WaitTime)"
    if ($Scenario -eq "coldstart") { return }
}

Start-StreamFlow
$results = @()

if ($Scenario -eq "scroll" -or $Scenario -eq "all") {
    Reset-FrameStats
    if ($Interactive) {
        Wait-ForUser "On Discover: scroll several rails up/down and left/right and focus some posters."
        $stats = Get-FrameStats
        $results += [pscustomobject]@{
            Scenario = "discover-scroll (interactive)"; Frames = $stats.TotalFrames; Janky = $stats.JankyFrames
            JankyPercent = $stats.JankyPercent; P50 = $stats.P50; P90 = $stats.P90; P95 = $stats.P95
            P99 = $stats.P99; Mem = Get-MemoryPssMb
        }
    } else {
        $results += Measure-Scenario -Name "discover-scroll" -Keys @("KEYCODE_DPAD_RIGHT", "KEYCODE_DPAD_RIGHT", "KEYCODE_DPAD_DOWN", "KEYCODE_DPAD_LEFT") -Count $Steps
    }
}

if ($Scenario -eq "sidebar" -or $Scenario -eq "all") {
    if ($Interactive) {
        Reset-FrameStats
        Wait-ForUser "Expand the TV left sidebar, move between tabs and collapse it."
        $stats = Get-FrameStats
        $results += [pscustomobject]@{
            Scenario = "sidebar (interactive)"; Frames = $stats.TotalFrames; Janky = $stats.JankyFrames
            JankyPercent = $stats.JankyPercent; P50 = $stats.P50; P90 = $stats.P90; P95 = $stats.P95
            P99 = $stats.P99; Mem = Get-MemoryPssMb
        }
    } else {
        $results += Measure-Scenario -Name "sidebar-back" -Keys @("KEYCODE_DPAD_LEFT", "KEYCODE_DPAD_RIGHT", "KEYCODE_BACK") -Count $Steps
    }
}

if ($Scenario -eq "details" -or $Scenario -eq "all") {
    if ($Interactive) {
        Reset-FrameStats
        Wait-ForUser "Open a Details screen, open/close the Sources drawer, then go Back."
        $stats = Get-FrameStats
        $results += [pscustomobject]@{
            Scenario = "details-sources (interactive)"; Frames = $stats.TotalFrames; Janky = $stats.JankyFrames
            JankyPercent = $stats.JankyPercent; P50 = $stats.P50; P90 = $stats.P90; P95 = $stats.P95
            P99 = $stats.P99; Mem = Get-MemoryPssMb
        }
    } else {
        Reset-FrameStats
        Send-KeySequence -Keys @("KEYCODE_DPAD_CENTER") -Count 1 -DelayMs 100
        Start-Sleep -Milliseconds 1200
        Send-KeySequence -Keys @("KEYCODE_DPAD_DOWN", "KEYCODE_DPAD_RIGHT", "KEYCODE_DPAD_LEFT") -Count 12 -DelayMs $StepDelayMs
        Send-KeySequence -Keys @("KEYCODE_BACK") -Count 1 -DelayMs 100
        Start-Sleep -Milliseconds 800
        $stats = Get-FrameStats
        $results += [pscustomobject]@{
            Scenario = "details-open-back"; Frames = $stats.TotalFrames; Janky = $stats.JankyFrames
            JankyPercent = $stats.JankyPercent; P50 = $stats.P50; P90 = $stats.P90; P95 = $stats.P95
            P99 = $stats.P99; Mem = Get-MemoryPssMb
        }
    }
}

if ($Scenario -eq "back" -or $Scenario -eq "all") {
    if ($Interactive) {
        Reset-FrameStats
        Wait-ForUser "Open a category, then press Back to restore scroll/focus."
        $stats = Get-FrameStats
        $results += [pscustomobject]@{
            Scenario = "category-back (interactive)"; Frames = $stats.TotalFrames; Janky = $stats.JankyFrames
            JankyPercent = $stats.JankyPercent; P50 = $stats.P50; P90 = $stats.P90; P95 = $stats.P95
            P99 = $stats.P99; Mem = Get-MemoryPssMb
        }
    }
}

Write-Host ""
Write-Host "StreamFlow performance snapshot ($(Get-Date -Format 'yyyy-MM-dd HH:mm:ss'))"
$results | Format-Table -AutoSize | Out-String | Write-Host
Write-Host "Target: JankyPercent as low as possible; >= 90% frames <= 16.6ms (P90 ~16ms or lower), no sustained > 33ms frames."
Write-Host "Memory PSS for $Package`: $(Get-MemoryPssMb)"
