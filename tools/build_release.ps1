param([string]$AndroidSdk = $env:ANDROID_HOME)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (-not $AndroidSdk) { $AndroidSdk = $env:ANDROID_SDK_ROOT }
if (-not $AndroidSdk) { $AndroidSdk = Join-Path $env:LOCALAPPDATA 'Android/Sdk' }
if (-not (Test-Path -LiteralPath (Join-Path $AndroidSdk 'platforms/android-36/android.jar'))) {
    throw 'Install Android SDK Platform 36 in Android Studio, then pass -AndroidSdk with the SDK directory.'
}
$apkSigner = Join-Path $AndroidSdk 'build-tools/36.0.0/apksigner.bat'
if (-not (Test-Path -LiteralPath $apkSigner)) { throw 'Install Android SDK Build-Tools 36.0.0.' }
if (-not (Test-Path -LiteralPath (Join-Path $projectRoot 'android/key.properties'))) {
    throw 'Restore android/key.properties and your original release keystore before building.'
}
$env:ANDROID_HOME = $AndroidSdk
$env:ANDROID_SDK_ROOT = $AndroidSdk
if (-not $env:JAVA_HOME) {
    $studioJava = Join-Path $env:ProgramFiles 'Android/Android Studio/jbr'
    if (Test-Path -LiteralPath (Join-Path $studioJava 'bin/java.exe')) { $env:JAVA_HOME = $studioJava }
}
$flutterCommand = (Get-Command flutter -ErrorAction Stop).Source
function Invoke-FlutterCheck([string[]]$Arguments) {
    & $flutterCommand @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Flutter command failed: $Arguments" }
}

Push-Location -LiteralPath $projectRoot
try {
    Invoke-FlutterCheck -Arguments @('pub', 'get')
    Invoke-FlutterCheck -Arguments @('analyze', '--no-pub')
    Invoke-FlutterCheck -Arguments @('test', '--no-pub')
    Push-Location -LiteralPath (Join-Path $projectRoot 'android')
    try {
        & './gradlew.bat' testDebugUnitTest
        if ($LASTEXITCODE -ne 0) { throw 'Android unit tests failed.' }
    } finally { Pop-Location }
    Invoke-FlutterCheck -Arguments @('build', 'apk', '--release', '--no-pub')
    $releaseApk = Join-Path $projectRoot 'build/app/outputs/flutter-apk/app-release.apk'
    & $apkSigner verify --verbose --print-certs $releaseApk
    if ($LASTEXITCODE -ne 0) { throw 'Release APK signature verification failed.' }
    Get-FileHash -LiteralPath $releaseApk -Algorithm SHA256
    Write-Output "Verified release APK: $releaseApk"
} finally { Pop-Location }
