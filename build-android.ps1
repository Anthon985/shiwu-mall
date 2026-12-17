param(
    [string]$Api,
    [ValidateSet('Emulator', 'Device', 'DeviceAmap', 'Public')]
    [string]$Target = 'Emulator'
)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (!$Api) {
    $Api = switch ($Target) {
        'Emulator' { 'http://10.0.2.2:8787/api/' }
        'Public' { throw 'Pass -Api https://your-host.example/api/ for a public build.' }
        default { 'http://127.0.0.1:8787/api/' }
    }
}
$apkName = switch ($Target) {
    'Emulator' { 'shiwu-debug.apk' }
    'Device' { 'shiwu-device.apk' }
    'DeviceAmap' { 'shiwu-device-amap.apk' }
    'Public' { 'shiwu-public.apk' }
}
$amapMode = if ($Target -in 'DeviceAmap','Public') { 'required' } else { 'disabled' }
$publicMode = if ($Target -eq 'Public') { '1' } else { '0' }
$buildArgs = @('--console=plain', "-PshiwuApi=$Api", "-PshiwuAmap=$amapMode", "-PshiwuPublic=$publicMode", ':app:assembleDebug')
$env:ANDROID_USER_HOME = "$PSScriptRoot/.local/android"
if (Test-Path '.local/gradle-8.9/bin/gradle.bat') {
    $env:GRADLE_USER_HOME = "$PSScriptRoot/.local/gradle"
    & ./.local/gradle-8.9/bin/gradle.bat --offline @buildArgs
} else {
    & ./gradlew.bat @buildArgs
}
if ($LASTEXITCODE -ne 0) { throw 'Android build failed' }
New-Item -ItemType Directory -Path release -Force | Out-Null
$apkPath = Join-Path 'release' $apkName
Copy-Item app/build/outputs/apk/debug/app-debug.apk $apkPath -Force
Write-Output (Resolve-Path -LiteralPath $apkPath).Path
