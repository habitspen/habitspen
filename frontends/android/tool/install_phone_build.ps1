# Builds Habits Pen (new) (com.habitspen.app.next) for the connected phone's
# exact chip ABI and installs it beside today's Flutter app without touching
# today's app or its data.
#
#   cd frontends\android
#   powershell -ExecutionPolicy Bypass -File tool\install_phone_build.ps1 [-Serial RF8WC04AAZY] [-BuildType preview|debug]
param(
    [string]$Serial = '',
    [ValidateSet('preview', 'debug')]
    [string]$BuildType = 'preview'
)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)

# 1. Resolve Java for this run only (JAVA_HOME -> Android Studio JBR -> Gradle JDK 21).
$javaHome = $null
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    $javaHome = $env:JAVA_HOME
} elseif (Test-Path 'C:\Program Files\Android\Android Studio\jbr\bin\java.exe') {
    $javaHome = 'C:\Program Files\Android\Android Studio\jbr'
} else {
    $jdk21 = Get-ChildItem -Path (Join-Path $env:USERPROFILE '.gradle\jdks') -Directory -Filter '*21*' -ErrorAction SilentlyContinue |
        Where-Object { Test-Path (Join-Path $_.FullName 'bin\java.exe') } |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
    if ($jdk21) {
        $javaHome = $jdk21.FullName
    }
}
if (-not $javaHome) {
    throw ('Could not find Java. Set JAVA_HOME, install Android Studio (JBR), ' +
        'or install Eclipse Temurin JDK 21 under %USERPROFILE%\.gradle\jdks.')
}
$env:JAVA_HOME = $javaHome

# 2. Ensure local.properties points to the Android SDK when missing.
if (-not (Test-Path 'local.properties')) {
    $sdkDir = if ($env:ANDROID_HOME -and (Test-Path $env:ANDROID_HOME)) {
        $env:ANDROID_HOME
    } elseif (Test-Path (Join-Path $env:LOCALAPPDATA 'Android\Sdk')) {
        Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    } else {
        throw 'Could not find Android SDK. Set ANDROID_HOME or install the SDK at %LOCALAPPDATA%\Android\Sdk.'
    }
    $escapedSdk = $sdkDir.Replace('\', '\\').Replace(':', '\:')
    Set-Content -Path 'local.properties' -Value "sdk.dir=$escapedSdk" -Encoding ASCII
}

# 3. Verify adb and start the daemon first so startup lines never pollute getprop.
if (-not (Get-Command 'adb' -ErrorAction SilentlyContinue)) {
    throw "Could not find 'adb' on PATH. Make sure Android platform-tools are installed."
}
$startOut = & adb start-server 2>&1
if ($LASTEXITCODE -ne 0) {
    throw "Could not start adb server:`n$($startOut -join "`n")"
}

# 4. Check connected phone(s) upfront before compiling.
$deviceLines = @(& adb devices -l 2>&1 | ForEach-Object { "$_".Trim() })
if ($LASTEXITCODE -ne 0) {
    throw "Could not list connected phones via adb:`n$($deviceLines -join "`n")"
}
$connected = @()
foreach ($line in $deviceLines) {
    if ($line -match '^(\S+)\s+(device|unauthorized|offline|authorizing)\b(.*)$') {
        $connected += [PSCustomObject]@{
            Serial = $Matches[1]
            State  = $Matches[2]
            Detail = $Matches[3].Trim()
        }
    }
}

if ($connected.Count -eq 0) {
    throw ('No Android phone detected by adb. Plug in the phone via USB, ' +
        'enable USB debugging in Developer options, and unlock the screen.')
}

$chosen = $null
if ($Serial) {
    $chosen = $connected | Where-Object { $_.Serial -eq $Serial } | Select-Object -First 1
    if (-not $chosen) {
        $avail = ($connected | ForEach-Object { "  $($_.Serial) [$($_.State)] $($_.Detail)" }) -join "`n"
        throw "Phone '$Serial' is not connected. Connected devices:`n$avail"
    }
} elseif ($connected.Count -gt 1) {
    $avail = ($connected | ForEach-Object { "  $($_.Serial) [$($_.State)] $($_.Detail)" }) -join "`n"
    throw "Multiple phones are connected. Re-run with -Serial <id>:`n$avail"
} else {
    $chosen = $connected[0]
    $Serial = $chosen.Serial
}

if ($chosen.State -eq 'unauthorized' -or $chosen.State -eq 'authorizing') {
    throw "Phone '$Serial' is unauthorized. Unlock the phone and tap 'Allow USB debugging'."
}
if ($chosen.State -ne 'device') {
    throw "Phone '$Serial' is $($chosen.State). Unplug and reconnect the USB cable, then try again."
}

# 5. Read the phone's exact chip ABI strictly (never guess or fall back to arm64).
$abiLines = @(& adb -s $Serial shell getprop ro.product.cpu.abi 2>&1 |
    ForEach-Object { "$_".Trim() } |
    Where-Object { $_ -ne '' })
if ($LASTEXITCODE -ne 0 -or $abiLines.Count -eq 0) {
    throw "Could not read the phone's chip type from '$Serial':`n$($abiLines -join "`n")"
}
$abi = $abiLines[-1]
if ($abi -notin @('arm64-v8a', 'armeabi-v7a', 'x86_64')) {
    throw "Unsupported or unreadable phone chip '$abi' on '$Serial'. Expected armeabi-v7a, arm64-v8a, or x86_64."
}
Write-Output "Phone $Serial ($abi) -> building $BuildType APK for $abi."

# 6. Build the single-ABI APK.
$taskName = if ($BuildType -eq 'preview') { ':app:assemblePreview' } else { ':app:assembleDebug' }
& .\gradlew.bat $taskName "-Phabitspen.abi=$abi"
if ($LASTEXITCODE -ne 0) {
    throw "The $BuildType APK build failed."
}

$apk = "app\build\outputs\apk\$BuildType\app-$BuildType.apk"
if (-not (Test-Path $apk)) {
    throw "Expected APK was not found at $apk."
}

# 7. Inspect the APK: verify only this phone's ABI is bundled (plus SQLite JNI once :core:database exists).
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path $apk))
try {
    $libEntries = @($zip.Entries | Where-Object { $_.FullName -like 'lib/*' } | Select-Object -ExpandProperty FullName)
} finally {
    $zip.Dispose()
}

$requiredLibs = @("lib/$abi/libandroidx.graphics.path.so")
if (Test-Path 'core\database') {
    $requiredLibs += "lib/$abi/libsqliteJni.so"
}
foreach ($requiredSo in $requiredLibs) {
    if ($libEntries -notcontains $requiredSo) {
        throw "Built APK is missing '$requiredSo' for phone chip '$abi'. Refusing to install a broken build."
    }
}
$strayAbis = @($libEntries | ForEach-Object { ($_ -split '/')[1] } | Select-Object -Unique | Where-Object { $_ -ne $abi })
if ($strayAbis.Count -gt 0) {
    throw "Built APK contains unexpected libraries for other chip(s): $($strayAbis -join ', '). Expected only '$abi'."
}

# 8. Install com.habitspen.app.next beside today's Flutter app (-r keeps data).
$installOut = @(& adb -s $Serial install -r $apk 2>&1 | ForEach-Object { "$_" })
$installText = $installOut -join "`n"
Write-Output $installText
if ($LASTEXITCODE -ne 0 -or $installText -notmatch '\bSuccess\b') {
    if ($installText -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE') {
        throw ("Install failed: phone '$Serial' already has Habits Pen (new) signed with a different key. " +
            "Uninstall with: adb -s $Serial uninstall com.habitspen.app.next, then re-run.")
    }
    if ($installText -match 'INSTALL_FAILED_VERSION_DOWNGRADE') {
        throw ("Install failed: phone '$Serial' already has a newer version of Habits Pen (new) installed. " +
            "Uninstall first or raise habitspen.versionName in gradle.properties.")
    }
    if ($installText -match 'INSTALL_FAILED_USER_RESTRICTED|SecurityException') {
        throw ("Install blocked by the phone. On Samsung phones, turn off Auto Blocker " +
            "(Settings > Security and privacy > Auto Blocker) or allow USB installs in Developer options.")
    }
    if ($installText -match 'INSTALL_FAILED_INSUFFICIENT_STORAGE') {
        throw "Install failed: phone '$Serial' is low on storage. Free up space and try again."
    }
    throw "Install failed on '$Serial'."
}

$version = (Select-String -Path 'gradle.properties' -Pattern '^habitspen\.versionName\s*=\s*(\S+)').Matches[0].Groups[1].Value
Write-Output "Installed Habits Pen (new) $version ($abi $BuildType build) on $Serial."

# 9. Launch and verify the process stays running without fatal errors.
$null = & adb -s $Serial logcat -c 2>&1
$launchOut = @(& adb -s $Serial shell am start -W -n com.habitspen.app.next/com.habitspen.app.MainActivity 2>&1 | ForEach-Object { "$_" })
if ($LASTEXITCODE -ne 0) {
    Write-Warning "Installed, but could not auto-launch Habits Pen (new):`n$($launchOut -join "`n")"
    exit 0
}
Start-Sleep -Seconds 2
$pidOut = (& adb -s $Serial shell pidof com.habitspen.app.next 2>&1 | Out-String).Trim()
$crashLog = @(& adb -s $Serial logcat -d -s AndroidRuntime:E 2>&1 |
    ForEach-Object { "$_" } |
    Where-Object { $_ -match 'FATAL EXCEPTION|UnsatisfiedLinkError|com\.habitspen\.app\.next' })
if (-not $pidOut -or $crashLog.Count -gt 0) {
    $snippet = ($crashLog | Select-Object -First 20) -join "`n"
    throw "Habits Pen (new) crashed right after launch on '$Serial'. Logcat excerpt:`n$snippet"
}
Write-Output "Launched Habits Pen (new) cleanly on $Serial (PID $pidOut)."
