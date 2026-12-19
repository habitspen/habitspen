# Builds the app as a release build (the same optimised code as the Play
# version) and installs it over the copy on a connected phone, keeping its
# data. For trying every change on a real phone (owner, 16 Dec 2026).
#
# It signs with a throwaway phone-test key in %USERPROFILE%\.android (made on
# first use), never the upload key in android/key.properties. Because of that,
# Android won't install the Play version over it (or this over the Play
# version): uninstall first when switching, which deletes the app's data on
# the phone.
#
#   cd frontends\mobile
#   powershell -ExecutionPolicy Bypass -File tool\install_phone_build.ps1 [-Serial RF8WC04AAZY | R9PN108PDGJ]
param(
    [string]$Serial = ''
)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)

# 1. Verify required tools exist before doing any work.
foreach ($tool in @('adb', 'flutter')) {
    if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) {
        throw "Could not find '$tool' on PATH. Make sure Android platform-tools and Flutter are installed."
    }
}

# 2. Start the adb daemon first so first-run startup lines never pollute
#    `adb shell getprop` output and misdetect a 32-bit phone as 64-bit.
$startOut = & adb start-server 2>&1
if ($LASTEXITCODE -ne 0) {
    throw "Could not start adb server:`n$($startOut -join "`n")"
}

# 3. Check connected phone(s) upfront before spending minutes compiling.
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

# 4. Read the phone's exact chip ABI strictly (never silently fall back to arm64).
$abiLines = @(& adb -s $Serial shell getprop ro.product.cpu.abi 2>&1 |
    ForEach-Object { "$_".Trim() } |
    Where-Object { $_ -ne '' })
if ($LASTEXITCODE -ne 0 -or $abiLines.Count -eq 0) {
    throw "Could not read the phone's chip type from '$Serial':`n$($abiLines -join "`n")"
}
$abi = $abiLines[-1]
$platform = switch ($abi) {
    'armeabi-v7a' { 'android-arm' }
    'arm64-v8a'   { 'android-arm64' }
    'x86_64'      { 'android-x64' }
    default {
        throw "Unsupported or unreadable phone chip '$abi' on '$Serial'. Expected armeabi-v7a, arm64-v8a, or x86_64."
    }
}
Write-Output "Phone $Serial ($abi) -> building for $platform."

# 5. Ensure the throwaway phone-test keystore exists (never uses upload key).
$store = Join-Path $env:USERPROFILE '.android\habitspen-phone-test.jks'
$pass = 'phonetest' # a throwaway key for test installs only
if (-not (Test-Path $store)) {
    $androidDir = Split-Path $store -Parent
    if (-not (Test-Path $androidDir)) {
        New-Item -ItemType Directory -Path $androidDir -Force | Out-Null
    }
    $keytoolCandidates = @(
        'C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe',
        $(if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\keytool.exe' })
    ) | Where-Object { $_ -and (Test-Path $_) }
    $keytool = if ($keytoolCandidates.Count -gt 0) {
        $keytoolCandidates[0]
    } elseif (Get-Command keytool -ErrorAction SilentlyContinue) {
        'keytool'
    } else {
        throw 'Could not find keytool. Install Android Studio or set JAVA_HOME to create the phone-test key.'
    }
    & $keytool -genkeypair -keystore $store -storepass $pass -keypass $pass `
        -alias phonetest -keyalg RSA -keysize 2048 -validity 10000 `
        -dname 'CN=Habits Pen phone test build'
    if ($LASTEXITCODE -ne 0) { throw 'Could not make the phone-test key.' }
}

# 6. Build the release APK with Gradle injected signing.
& flutter build apk --release --target-platform $platform `
    -P "android.injected.signing.store.file=$store" `
    -P "android.injected.signing.store.password=$pass" `
    -P "android.injected.signing.key.alias=phonetest" `
    -P "android.injected.signing.key.password=$pass"
if ($LASTEXITCODE -ne 0) { throw 'The release APK build failed.' }

$apk = 'build\app\outputs\flutter-apk\app-release.apk'
if (-not (Test-Path $apk)) {
    throw "Expected APK was not found at $apk."
}

# 7. Verify the APK actually bundles the required native libraries for this phone's
#    exact chip (and no stray libraries for other chips that could mask mismatches).
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path $apk))
try {
    $libEntries = @($zip.Entries | Where-Object { $_.FullName -like 'lib/*' } | Select-Object -ExpandProperty FullName)
} finally {
    $zip.Dispose()
}
foreach ($requiredSo in @("lib/$abi/libflutter.so", "lib/$abi/libapp.so", "lib/$abi/libsqlite3.so")) {
    if ($libEntries -notcontains $requiredSo) {
        throw "Built APK is missing '$requiredSo' for phone chip '$abi'. Refusing to install a broken build."
    }
}
$strayAbis = @($libEntries | ForEach-Object { ($_ -split '/')[1] } | Select-Object -Unique | Where-Object { $_ -ne $abi })
if ($strayAbis.Count -gt 0) {
    throw "Built APK contains unexpected libraries for other chip(s): $($strayAbis -join ', '). Expected only '$abi'."
}

# 8. Install over the existing phone-test copy (-r keeps app data).
#    Note: Android rejects -d (downgrade) on non-debuggable release APKs anyway.
$installOut = @(& adb -s $Serial install -r $apk 2>&1 | ForEach-Object { "$_" })
$installText = $installOut -join "`n"
Write-Output $installText
if ($LASTEXITCODE -ne 0 -or $installText -notmatch '\bSuccess\b') {
    if ($installText -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE') {
        throw ("Install failed: phone '$Serial' already has Habits Pen signed with a different key " +
            "(such as the Google Play version or a debug build). Sync or back up your data first, " +
            "uninstall with: adb -s $Serial uninstall com.habitspen.app  (this deletes local data), then re-run.")
    }
    if ($installText -match 'INSTALL_FAILED_VERSION_DOWNGRADE') {
        throw ("Install failed: phone '$Serial' already has a newer release version installed. " +
            "Android does not allow downgrading a release APK. Sync/back up and uninstall first, or bump pubspec.yaml.")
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

$version = (Select-String -Path pubspec.yaml -Pattern '^version:\s*(\S+)').Matches[0].Groups[1].Value
Write-Output "Installed Habits Pen $version ($abi release build, phone-test key) on $Serial."

# 9. Launch the app and verify it stays running (catch instant startup crashes early).
$null = & adb -s $Serial logcat -c 2>&1
$launchOut = @(& adb -s $Serial shell am start -W -n com.habitspen.app/.MainActivity 2>&1 | ForEach-Object { "$_" })
if ($LASTEXITCODE -ne 0) {
    Write-Warning "Installed, but could not auto-launch Habits Pen:`n$($launchOut -join "`n")"
    exit 0
}
Start-Sleep -Seconds 2
$pidOut = (& adb -s $Serial shell pidof com.habitspen.app 2>&1 | Out-String).Trim()
$crashLog = @(& adb -s $Serial logcat -d -s AndroidRuntime:E flutter:E 2>&1 |
    ForEach-Object { "$_" } |
    Where-Object { $_ -match 'FATAL EXCEPTION|UnsatisfiedLinkError|com\.habitspen\.app' })
if (-not $pidOut -or $crashLog.Count -gt 0) {
    $snippet = ($crashLog | Select-Object -First 20) -join "`n"
    throw "Habits Pen crashed right after launch on '$Serial'. Logcat excerpt:`n$snippet"
}
Write-Output "Launched Habits Pen cleanly on $Serial (PID $pidOut)."
