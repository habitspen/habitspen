# Makes the connected test phone (Galaxy A15) behave like a much weaker phone,
# without root, so frame drops that only the weakest ~1% of phones would show
# can be measured and fixed (owner, 17 Dec 2026). Every lever is undone by
# `-Mode off`, which puts back the values saved by `-Mode on`.
#
#   cd frontends\mobile
#   powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode on  [-Serial RF8WC04AAZY] [-Load 4] [-PixelScale 1.33] [-Hz 60]
#   powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode status
#   powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode off
#
# Levers (each checked by `status`):
# - Power saving (Samsung: "Limit CPU speed", already on in its options): the
#   two fast cores drop from 2.2 to 1.4 GHz. The battery is reported unplugged
#   so Power saving applies while the USB cable charges the phone.
# - -Load N busy loops pinned to the two fast cores (6 and 7), so the app's
#   threads share them or move to the six slow ones.
# - -PixelScale: renders more pixels with the same layout (wm size + density),
#   i.e. more graphics work per frame, like a weaker graphics chip.
# - -Hz 60: Samsung's Motion smoothness set to Standard (60 Hz), as on most
#   cheap phones. -Hz 0 leaves the refresh rate alone.
# Calibrate with the walk-through's `calibrate` action (cpu_bench_ms): the
# weak profile should be at least 3x slower than the plain phone.
param(
    [ValidateSet('on', 'off', 'status')]
    [string]$Mode = 'status',
    [string]$Serial = 'RF8WC04AAZY',
    [int]$Load = 4,
    [double]$PixelScale = 1.0,
    [int]$Hz = 60
)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$stateFile = 'build\weak_phone_state.json'
$pidFile = '/data/local/tmp/hp_load.pids'

function Invoke-Phone([string]$command) {
    $out = & adb -s $Serial shell $command
    if ($LASTEXITCODE -ne 0) { throw "adb shell failed: $command" }
    return $out
}

function Get-Setting([string]$ns, [string]$key) {
    return ((Invoke-Phone "settings get $ns $key") | Out-String).Trim()
}

function Set-Setting([string]$ns, [string]$key, [string]$value) {
    if ($value -eq 'null' -or $value -eq '') {
        Invoke-Phone "settings delete $ns $key" | Out-Null
    } else {
        Invoke-Phone "settings put $ns $key $value" | Out-Null
    }
}

function Show-Status {
    $clocks = Invoke-Phone 'for c in 0 6; do echo cpu$c max $(cat /sys/devices/system/cpu/cpu$c/cpufreq/scaling_max_freq) now $(cat /sys/devices/system/cpu/cpu$c/cpufreq/scaling_cur_freq); done'
    $rate = Invoke-Phone "dumpsys display | grep mActiveRenderFrameRate | head -1"
    $loops = Invoke-Phone "cat $pidFile 2>/dev/null | wc -l"
    $size = Invoke-Phone 'wm size; wm density'
    $mem = Invoke-Phone "grep -E 'MemTotal|MemAvailable' /proc/meminfo"
    Write-Output "Power saving: $(Get-Setting global low_power)  (Limit CPU speed: $(Get-Setting global restricted_device_performance))"
    Write-Output ($clocks -join "`n")
    Write-Output "Refresh: $(($rate | Out-String).Trim())"
    Write-Output "Busy loops: $(($loops | Out-String).Trim())"
    Write-Output ($size -join "`n")
    Write-Output ($mem -join "`n")
}

if ($Mode -eq 'status') { Show-Status; exit 0 }

if ($Mode -eq 'on') {
    if (Test-Path $stateFile) {
        throw "The weak profile is already on ($stateFile). Run -Mode off first."
    }
    $state = [ordered]@{
        low_power           = Get-Setting global low_power
        refresh_rate_mode   = Get-Setting secure refresh_rate_mode
        screen_off_timeout  = Get-Setting system screen_off_timeout
        stay_on             = Get-Setting global stay_on_while_plugged_in
    }
    New-Item -ItemType Directory -Force build | Out-Null
    $state | ConvertTo-Json | Set-Content -Encoding utf8 $stateFile

    # Keep the screen on for the run (stay-awake needs a charger the phone
    # now believes is unplugged, so lengthen the timeout as well).
    Set-Setting global stay_on_while_plugged_in 3
    Set-Setting system screen_off_timeout 1800000
    Invoke-Phone 'cmd battery unplug' | Out-Null
    Set-Setting global low_power 1
    if ($Hz -eq 60) { Set-Setting secure refresh_rate_mode 0 }
    if ($PixelScale -gt 1.0) {
        $w = [int][math]::Round(1080 * $PixelScale / 2) * 2
        $h = [int][math]::Round(2340 * $PixelScale / 2) * 2
        $d = [int][math]::Round(450 * $PixelScale)
        Invoke-Phone "wm size ${w}x$h" | Out-Null
        Invoke-Phone "wm density $d" | Out-Null
    }
    if ($Load -gt 0) {
        Invoke-Phone ("rm -f $pidFile; for i in `$(seq 1 $Load); do " +
            "nohup taskset c0 sh -c 'while :; do :; done' >/dev/null 2>&1 & " +
            "echo `$! >> $pidFile; done") | Out-Null
    }
    Start-Sleep -Seconds 10 # Samsung applies the CPU limit after a few seconds
    Write-Output 'Weak profile on.'
    Show-Status
    exit 0
}

# off
Invoke-Phone "if [ -f $pidFile ]; then kill `$(cat $pidFile) 2>/dev/null; rm -f $pidFile; fi" | Out-Null
Invoke-Phone 'wm size reset; wm density reset' | Out-Null
Invoke-Phone 'cmd battery reset' | Out-Null
if (Test-Path $stateFile) {
    $state = Get-Content $stateFile -Raw | ConvertFrom-Json
    Set-Setting global low_power $state.low_power
    Set-Setting secure refresh_rate_mode $state.refresh_rate_mode
    Set-Setting system screen_off_timeout $state.screen_off_timeout
    Set-Setting global stay_on_while_plugged_in $state.stay_on
    Remove-Item $stateFile
} else {
    Write-Output "No saved state ($stateFile): set Power saving off, 90 Hz and stay-awake off."
    Set-Setting global low_power 0
    Set-Setting secure refresh_rate_mode 2
    Set-Setting global stay_on_while_plugged_in 0
}
Start-Sleep -Seconds 2
Write-Output 'Weak profile off.'
Show-Status
