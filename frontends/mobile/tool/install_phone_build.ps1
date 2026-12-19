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

$store = Join-Path $env:USERPROFILE '.android\habitspen-phone-test.jks'
$pass = 'phonetest' # a throwaway key for test installs only
if (-not (Test-Path $store)) {
    $keytool = 'C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe'
    if (-not (Test-Path $keytool)) { $keytool = 'keytool' }
    & $keytool -genkeypair -keystore $store -storepass $pass -keypass $pass `
        -alias phonetest -keyalg RSA -keysize 2048 -validity 10000 `
        -dname 'CN=Habits Pen phone test build'
    if ($LASTEXITCODE -ne 0) { throw 'Could not make the phone-test key.' }
}

# Build for the phone's own chip: the Galaxy A01 (owner, 18 Dec 2026) is
# 32-bit (armeabi-v7a); the A15 is 64-bit.
$target = @()
if ($Serial) { $target = @('-s', $Serial) }
$abi = (adb @target shell getprop ro.product.cpu.abi | Out-String).Trim()
$platform = if ($abi -eq 'armeabi-v7a') { 'android-arm' } else { 'android-arm64' }
Write-Output "Phone chip: $abi -> building for $platform."

# Android Gradle's injected signing replaces the release signing config, so the
# upload key is never used here.
flutter build apk --release --target-platform $platform `
    -P "android.injected.signing.store.file=$store" `
    -P "android.injected.signing.store.password=$pass" `
    -P "android.injected.signing.key.alias=phonetest" `
    -P "android.injected.signing.key.password=$pass"
if ($LASTEXITCODE -ne 0) { throw 'The build failed.' }

$apk = 'build\app\outputs\flutter-apk\app-release.apk'
# -r keeps the app's data; -d allows a lower version code than an older test copy.
adb @target install -r -d $apk
if ($LASTEXITCODE -ne 0) {
    throw ('Install failed. If the phone has the Play version (or an older ' +
        'build with another key), uninstall it first; that deletes its data.')
}
$version = (Select-String -Path pubspec.yaml -Pattern '^version:\s*(\S+)').Matches[0].Groups[1].Value
Write-Output "Installed Habits Pen $version (release build, phone-test key)."
