# Builds Habits Pen (new) (com.habitspen.app.next) for the connected phone's
# exact chip ABI and installs it beside today's Flutter app without touching
# today's app or its data.
#
#   cd frontends\android
#   powershell -ExecutionPolicy Bypass -File tool\install_phone_build.ps1 [-Serial RF8WC04AAZY] [-BuildType preview|debug]
#
# The release build has the real app ID, so it takes the place of the Flutter app
# and clears what that kept on the phone (stage-f-release.md, 4). Only Stage F's
# CHECK + FIX does this, after the owner's yes:
#
#   ... -BuildType release -ReplaceFapp (-BackupFile <path> | -SignedInAndSynced)
#   ... -PutFappBack
param(
    [string]$Serial = '',
    [ValidateSet('preview', 'debug', 'release')]
    [string]$BuildType = 'preview',
    [switch]$ReplaceFapp,
    [string]$BackupFile = '',
    [switch]$SignedInAndSynced,
    [switch]$PutFappBack
)
$ErrorActionPreference = 'Stop'

# 0. Refuse what could cost someone's habits before anything else happens.
if ($PutFappBack -and ($ReplaceFapp -or $PSBoundParameters.ContainsKey('BuildType'))) {
    throw '-PutFappBack stands alone: it builds nothing and only brings the saved Flutter app back.'
}
if ($BuildType -eq 'release' -and -not $ReplaceFapp) {
    throw ('The release build would replace the Flutter app on this phone and clear its data. ' +
        'Nothing was built or installed. Only Stage F''s CHECK + FIX does this, after the owner''s yes, with -ReplaceFapp.')
}
if ($BuildType -ne 'release' -and ($ReplaceFapp -or $BackupFile -or $SignedInAndSynced)) {
    throw '-ReplaceFapp, -BackupFile and -SignedInAndSynced belong to -BuildType release.'
}
if ($BackupFile) {
    # Before the folder changes: the path may be relative to where the command was typed.
    if (-not (Test-Path -LiteralPath $BackupFile -PathType Leaf)) {
        throw "The backup file was not found: $BackupFile"
    }
    $BackupFile = (Resolve-Path -LiteralPath $BackupFile).ProviderPath
    # A partial download can still contain the format marker. This preflight supplements
    # the required full restore in Habits Pen (new) before replacing a guest's app.
    try {
        $contents = [IO.File]::ReadAllText($BackupFile) | ConvertFrom-Json -ErrorAction Stop
    } catch {
        throw "This is not a backup file of Habits Pen: unreadable JSON in $BackupFile"
    }
    if ($contents.format -cne 'habits-pen-backup' -or $contents.version -notin 1, 2 -or
        $contents.habits -isnot [array] -or $contents.entries -isnot [array] -or
        $contents.categories -isnot [array]) {
        throw "This is not a backup file of Habits Pen: $BackupFile"
    }
    $contents = $null
    $backupHash = (Get-FileHash -LiteralPath $BackupFile).Hash
}
Set-Location (Split-Path $PSScriptRoot -Parent)

$fapp = 'com.habitspen.app'
$testKey = Join-Path $env:USERPROFILE '.android\habitspen-phone-test.jks'
$testKeyPass = 'phonetest' # a throwaway key for test installs only

# The build tools of the SDK that local.properties names, the newest first.
function Find-BuildTool([string]$name) {
    $line = Select-String -Path 'local.properties' -Pattern '^sdk\.dir=(.+)$' | Select-Object -First 1
    $sdk = $line.Matches[0].Groups[1].Value.Trim().Replace('\:', ':').Replace('\\', '\')
    $tool = Get-ChildItem -Path (Join-Path $sdk 'build-tools') -Directory |
        Sort-Object { [version]($_.Name -replace '[^0-9.].*$', '') } -Descending |
        ForEach-Object { Join-Path $_.FullName $name } |
        Where-Object { Test-Path $_ } | Select-Object -First 1
    if (-not $tool) { throw "Could not find $name in $sdk\build-tools." }
    return $tool
}

# The SHA-256 fingerprint of the certificate in the phone-test key, as apksigner writes it.
function Get-TestKeyFingerprint {
    if (-not (Test-Path $testKey)) {
        throw ("Could not find the phone-test key at $testKey. Copy it from the other laptop " +
            '(two-laptops.md, 8): a new one could not update the apps on the phones.')
    }
    $listed = @(& (Join-Path $env:JAVA_HOME 'bin\keytool.exe') -J'-Duser.language=en' -list -keystore $testKey `
        -storepass $testKeyPass -alias phonetest | ForEach-Object { "$_" }) -join "`n"
    if ($listed -notmatch 'SHA-256\):\s*([0-9A-F:]+)') { throw "Could not read the phone-test key:`n$listed" }
    return $Matches[1].Replace(':', '').ToLowerInvariant()
}

# Stops unless every app file in $folder carries the phone-test key's certificate.
function Assert-TestKeySigned([string]$folder) {
    $wanted = Get-TestKeyFingerprint
    $signer = Find-BuildTool 'apksigner.bat'
    foreach ($file in Get-ChildItem -Path $folder -Filter '*.apk') {
        $printed = @(& $signer verify --print-certs $file.FullName | ForEach-Object { "$_" }) -join "`n"
        if ($LASTEXITCODE -ne 0 -or $printed -notmatch 'certificate SHA-256 digest:\s*([0-9a-f]+)') {
            throw "Could not read who signed $($file.Name):`n$printed"
        }
        if ($Matches[1] -ne $wanted) {
            throw ("$($file.Name) is not signed with the phone-test key, so Android would refuse the update. " +
                'Nothing on the phone was changed.')
        }
    }
}

# '' when the app is not on the phone.
function Get-InstalledVersion([string]$package) {
    $state = @(& adb -s $Serial get-state | ForEach-Object { "$_" }) -join ''
    if ($state -ne 'device') { throw "Phone '$Serial' doesn't answer." }
    $path = @(& adb -s $Serial shell pm path $package | ForEach-Object { "$_" }) -join ''
    if ($path -notlike 'package:*') { return '' }
    $dump = @(& adb -s $Serial shell dumpsys package $package | ForEach-Object { "$_" }) -join "`n"
    if ($LASTEXITCODE -ne 0) { throw "Could not ask phone '$Serial' for $package." }
    if ($dump -match 'versionName=(\S+)') { return $Matches[1] }
    # An app that is there but doesn't say its version must never count as missing.
    throw "Could not read the version of $package on '$Serial'."
}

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
$savedFapp = Join-Path $env:TEMP "habitspen-fapp\$Serial"

if ($PutFappBack) {
    $saved = @(Get-ChildItem -Path $savedFapp -Filter '*.apk' -ErrorAction SilentlyContinue)
    if ($saved.Count -eq 0) {
        throw "There is no saved app file of the Flutter app in $savedFapp. Nothing on the phone was changed."
    }
    Assert-TestKeySigned $savedFapp
    $there = Get-InstalledVersion $fapp
    if ($there -like '4.*') { throw "The Flutter app $there is still on phone '$Serial'. Nothing was changed." }
    if ($there) {
        $removed = @(& adb -s $Serial uninstall $fapp | ForEach-Object { "$_" }) -join "`n"
        if ($removed -notmatch '\bSuccess\b') { throw "Could not remove Habits Pen $there from '$Serial':`n$removed" }
    }
    $files = @($saved | ForEach-Object { $_.FullName })
    $put = @(& adb -s $Serial install-multiple @files | ForEach-Object { "$_" }) -join "`n"
    if ($put -notmatch '\bSuccess\b') { throw "Could not install the saved Flutter app on '$Serial':`n$put" }
    Write-Output "The Flutter app $(Get-InstalledVersion $fapp) is back on $Serial, empty."
    Write-Output (Get-Content -Path (Join-Path $savedFapp 'restore.txt') -Raw).Trim()
    exit 0
}

if ($BuildType -eq 'release') {
    $null = Get-TestKeyFingerprint
    $there = Get-InstalledVersion $fapp
    if ($there -like '4.*') {
        if (-not $BackupFile -and -not $SignedInAndSynced) {
            throw ("The Flutter app $there on '$Serial' would lose its data. Save a backup file in it " +
                '(Settings > Data & sync), pull it to this PC and pass it with -BackupFile <path>. ' +
                'Signed in, with "0 changes waiting" after Sync now: pass -SignedInAndSynced. Nothing was installed.')
        }
        $attempt = [guid]::NewGuid().ToString('N')
        $fresh = "$savedFapp.new-$attempt"
        $null = New-Item -ItemType Directory -Path $fresh -Force
        $paths = @(& adb -s $Serial shell pm path $fapp | ForEach-Object { "$_".Trim() } |
            Where-Object { $_ -like 'package:*' } | ForEach-Object { $_.Substring('package:'.Length) })
        if ($paths.Count -eq 0) { throw "Could not find the app file of the Flutter app on '$Serial'." }
        foreach ($path in $paths) {
            $null = & adb -s $Serial pull $path (Join-Path $fresh ($path -split '/')[-1])
            if ($LASTEXITCODE -ne 0) { throw "Could not save $path from '$Serial'." }
        }
        Assert-TestKeySigned $fresh
        $restore = if ($BackupFile) {
            $copy = Join-Path $fresh 'backup.json'
            Copy-Item -LiteralPath $BackupFile -Destination $copy
            if ((Get-FileHash -LiteralPath $copy).Hash -ne $backupHash) {
                throw 'The saved backup differs from the original. Nothing was installed.'
            }
            "Now restore this backup in it (Settings > Data & sync): $savedFapp\backup.json"
        } else {
            'Now log in again: this phone was signed in and synced.'
        }
        Set-Content -Path (Join-Path $fresh 'restore.txt') -Value $restore -Encoding UTF8
        if (Test-Path -LiteralPath $savedFapp) {
            Rename-Item -LiteralPath $savedFapp -NewName "$Serial.previous-$attempt"
        }
        Rename-Item -LiteralPath $fresh -NewName $Serial
        Write-Output "Saved the app file of the Flutter app $there in $savedFapp."
    }
}
Write-Output "Phone $Serial ($abi) -> building $BuildType APK for $abi."

# 6. Build the single-ABI APK.
$buildArgs = @(":app:assemble$($BuildType.Substring(0, 1).ToUpperInvariant())$($BuildType.Substring(1))", "-Phabitspen.abi=$abi")
if ($BuildType -eq 'release') {
    $buildArgs += "-Pandroid.injected.signing.store.file=$testKey"
    $buildArgs += "-Pandroid.injected.signing.store.password=$testKeyPass"
    $buildArgs += '-Pandroid.injected.signing.key.alias=phonetest'
    $buildArgs += "-Pandroid.injected.signing.key.password=$testKeyPass"
}
& .\gradlew.bat @buildArgs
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

$package = if ($BuildType -eq 'release') { $fapp } else { "$fapp.next" }
$appName = if ($BuildType -eq 'release') { 'Habits Pen' } else { 'Habits Pen (new)' }

# 8. Install com.habitspen.app.next beside today's Flutter app, or the release over it (-r keeps data).
$installOut = @(& adb -s $Serial install -r $apk 2>&1 | ForEach-Object { "$_" })
$installText = $installOut -join "`n"
Write-Output $installText
if ($LASTEXITCODE -ne 0 -or $installText -notmatch '\bSuccess\b') {
    if ($installText -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE') {
        if ($BuildType -eq 'release') {
            throw "Install failed: Habits Pen on '$Serial' is signed with a different key. It and its data are unchanged."
        }
        throw ("Install failed: phone '$Serial' already has $appName signed with a different key. " +
            "Uninstall with: adb -s $Serial uninstall $package, then re-run.")
    }
    if ($installText -match 'INSTALL_FAILED_VERSION_DOWNGRADE') {
        throw ("Install failed: phone '$Serial' already has a newer version of $appName installed. " +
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
Write-Output "Installed $appName $version ($abi $BuildType build) on $Serial."

if ($BuildType -eq 'release') {
    Write-Output 'Not opened: Android tells the app about the update by itself, and it clears the phone then.'
    exit 0
}

# 9. Launch and verify the process stays running without fatal errors.
$null = & adb -s $Serial logcat -c 2>&1
$launchOut = @(& adb -s $Serial shell am start -W -n $package/com.habitspen.app.MainActivity 2>&1 | ForEach-Object { "$_" })
if ($LASTEXITCODE -ne 0) {
    Write-Warning "Installed, but could not auto-launch ${appName}:`n$($launchOut -join "`n")"
    exit 0
}
Start-Sleep -Seconds 2
$pidOut = (& adb -s $Serial shell pidof $package 2>&1 | Out-String).Trim()
$crashLog = @(& adb -s $Serial logcat -d -s AndroidRuntime:E 2>&1 |
    ForEach-Object { "$_" } |
    Where-Object { $_ -match "FATAL EXCEPTION|UnsatisfiedLinkError|$([regex]::Escape($package))" })
if (-not $pidOut -or $crashLog.Count -gt 0) {
    $snippet = ($crashLog | Select-Object -First 20) -join "`n"
    throw "$appName crashed right after launch on '$Serial'. Logcat excerpt:`n$snippet"
}
Write-Output "Launched $appName cleanly on $Serial (PID $pidOut)."
