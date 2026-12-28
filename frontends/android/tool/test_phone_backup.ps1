# Run in PowerShell. The fake adb stops the installer before it can reach a phone.
$ErrorActionPreference = 'Stop'
function adb { throw 'Reached adb' }
$file = New-TemporaryFile
try {
    $good = '{"format":"habits-pen-backup","version":2,"habits":[],"entries":[],"categories":[]}'
    foreach ($sample in @($good.TrimEnd('}'), $good.Replace(':2', ':3'), $good.Replace('[]','null'), $good)) {
        Set-Content -LiteralPath $file.FullName -Value $sample -Encoding UTF8
        $expected = if ($sample -eq $good) { 'Reached adb' } else { 'not a backup file' }
        Push-Location
        try {
            & "$PSScriptRoot/install_phone_build.ps1" -BuildType release -ReplaceFapp -BackupFile $file.FullName
            throw 'Unexpected install'
        } catch {
            if ($_.Exception.Message -notmatch $expected) { throw }
        } finally {
            Pop-Location
        }
    }
} finally {
    Remove-Item -LiteralPath $file.FullName
}
Write-Output 'Phone backup checks passed.'
