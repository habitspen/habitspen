# Creates the Google Play upload key and android/key.properties. Run it ONCE,
# yourself, in a PowerShell terminal:
#
#   powershell -ExecutionPolicy Bypass -File frontends\mobile\tool\make_upload_key.ps1
#
# It asks you to choose a password. Never give that password to anyone,
# including an AI agent. The password is passed to keytool through an
# environment variable of this process only (never on a command line), and
# written to the git-ignored android/key.properties, which Gradle reads when
# it signs release builds. Guide: docs/product/play-store-release.md.

$ErrorActionPreference = 'Stop'

$keytool = 'C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe'
if (-not (Test-Path $keytool)) {
    $found = Get-Command keytool -ErrorAction SilentlyContinue
    if (-not $found) { throw 'keytool not found. Install Android Studio (it ships keytool).' }
    $keytool = $found.Source
}

$keyDir = Join-Path $env:USERPROFILE 'keys'
$keyFile = Join-Path $keyDir 'habits-upload.jks'
$propsFile = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\android\key.properties'))

# Never replace an existing key: once a bundle is uploaded, Google Play only
# accepts bundles signed with that same key.
if (Test-Path $keyFile) {
    throw "$keyFile already exists. Nothing was changed. If it is your upload key, keep it."
}
if (Test-Path $propsFile) {
    throw "$propsFile already exists. Nothing was changed."
}

function Read-Password([string]$prompt) {
    $secure = Read-Host -Prompt $prompt -AsSecureString
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
}

# Java .properties files are read as ISO-8859-1 with backslash escapes, so
# anything outside plain visible ASCII is written as \uXXXX.
function ConvertTo-PropertyValue([string]$text) {
    $out = New-Object System.Text.StringBuilder
    foreach ($ch in $text.ToCharArray()) {
        $code = [int]$ch
        if ($ch -eq '\') { [void]$out.Append('\\') }
        elseif ($code -ge 0x21 -and $code -le 0x7E) { [void]$out.Append($ch) }
        else { [void]$out.Append(('\u{0:X4}' -f $code)) }
    }
    $out.ToString()
}

Write-Host ''
Write-Host 'Choose a password for your Google Play upload key (at least 12 characters).'
Write-Host 'Tip: let your password manager generate one, then paste it here (right-click pastes).'
$password = Read-Password 'Password'
if ($password.Length -lt 12) { throw 'The password must be at least 12 characters. Nothing was created.' }
$again = Read-Password 'Same password again'
if ($password -cne $again) { throw 'The two passwords differ. Nothing was created.' }
$again = $null

New-Item -ItemType Directory -Force $keyDir | Out-Null
$env:HP_UPLOAD_KEY_PASS = $password
try {
    & $keytool -genkeypair -keystore $keyFile -storetype PKCS12 -keyalg RSA -keysize 4096 `
        -validity 10000 -alias upload -dname 'CN=Habits Pen' `
        -storepass:env HP_UPLOAD_KEY_PASS -keypass:env HP_UPLOAD_KEY_PASS
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $keyFile)) { throw 'keytool could not create the key.' }

    $details = & $keytool -list -v -keystore $keyFile -alias upload -storepass:env HP_UPLOAD_KEY_PASS
    if ($LASTEXITCODE -ne 0) { throw 'The new key could not be opened with that password.' }
    $sha256 = ($details | Select-String 'SHA256:' | Select-Object -First 1).Line.Trim()
}
finally {
    Remove-Item Env:HP_UPLOAD_KEY_PASS -ErrorAction SilentlyContinue
}

$escaped = ConvertTo-PropertyValue $password
$password = $null
$lines = @(
    "storeFile=$(ConvertTo-PropertyValue ($keyFile -replace '\\', '/'))"
    "storePassword=$escaped"
    'keyAlias=upload'
    "keyPassword=$escaped"
)
[IO.File]::WriteAllText($propsFile, (($lines -join "`r`n") + "`r`n"), [Text.Encoding]::ASCII)
$escaped = $null

Write-Host ''
Write-Host "Upload key created:  $keyFile"
Write-Host "Build settings:      $propsFile (git-ignored)"
Write-Host "Certificate $sha256"
Write-Host ''
Write-Host 'NOW: save a copy of habits-upload.jks AND the password in your password manager.'
Write-Host 'Without them you cannot publish updates until Google support resets the key.'
