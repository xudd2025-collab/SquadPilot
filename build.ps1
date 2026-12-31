[CmdletBinding()]
param(
    [switch]$Offline,
    [switch]$Clean
)

$ErrorActionPreference = 'Stop'
$oldJava = $env:JAVA_HOME
$oldSdk = $env:ANDROID_HOME
Push-Location -LiteralPath $PSScriptRoot
try {
    # Optional, machine-local paths. A standard JDK/SDK setup uses the wrapper directly.
    $gradle = Join-Path $PSScriptRoot 'gradlew.bat'
    if (Test-Path -LiteralPath '.local\toolchain.json') {
        $localTools = Get-Content -LiteralPath '.local\toolchain.json' -Raw -Encoding UTF8 | ConvertFrom-Json
        if (!$env:JAVA_HOME -and $localTools.javaHome -and (Test-Path -LiteralPath $localTools.javaHome)) {
            $env:JAVA_HOME = $localTools.javaHome
        }
        if (!$env:ANDROID_HOME -and $localTools.sdkHome -and (Test-Path -LiteralPath $localTools.sdkHome)) {
            $env:ANDROID_HOME = $localTools.sdkHome
        }
        if ($localTools.gradle -and (Test-Path -LiteralPath $localTools.gradle)) {
            $gradle = $localTools.gradle
        }
    }
    $tasks = @('--console=plain')
    if ($Offline) { $tasks += '--offline' }
    if ($Clean) { $tasks += ':app:clean' }
    $tasks += ':app:assembleDebug'
    & $gradle @tasks
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed with exit code $LASTEXITCODE." }
    (Get-Item -LiteralPath 'app\build\outputs\apk\debug\app-debug.apk').FullName
}
finally {
    Pop-Location
    $env:JAVA_HOME = $oldJava
    $env:ANDROID_HOME = $oldSdk
}
