#Requires -Version 7.0
<#
.SYNOPSIS
    English Android 项目的 PowerShell 7 构建脚本。

.DESCRIPTION
    提供环境检查、Debug/Release 编译、单元测试、lint、设备安装、
    启动应用、日志查看和 APK 信息检查。

.EXAMPLE
    pwsh ./build7.ps1 -Action Doctor

.EXAMPLE
    pwsh ./build7.ps1 -Action Debug

.EXAMPLE
    pwsh ./build7.ps1 -Action Release

.EXAMPLE
    pwsh ./build7.ps1 -Action Test -Connected

.EXAMPLE
    pwsh ./build7.ps1 -Action All

.EXAMPLE
    pwsh ./build7.ps1 -Action ApkInfo
#>

[CmdletBinding()]
param(
    [ValidateSet(
        "Menu",
        "Doctor",
        "Debug",
        "Release",
        "Test",
        "Lint",
        "All",
        "InstallDebug",
        "Run",
        "Logcat",
        "Devices",
        "ApkInfo",
        "Clean"
    )]
    [string]$Action = "Menu",

    [string]$Device = "",

    [switch]$NoInstall,

    [switch]$Connected,

    [switch]$CleanFirst
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {
    # 非交互式终端可能不允许修改控制台编码，忽略即可。
}

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$gradle = if ($IsWindows) { Join-Path $root "gradlew.bat" } else { Join-Path $root "gradlew" }
$debugApk = Join-Path $root "app/build/outputs/apk/debug/app-debug.apk"
$releaseApk = Join-Path $root "app/build/outputs/apk/release/app-release.apk"

function Write-Step([string]$Message) {
    Write-Host ""
    Write-Host "==> $Message" -ForegroundColor Cyan
}

function Write-Ok([string]$Message) {
    Write-Host "OK  $Message" -ForegroundColor Green
}

function Write-Warn([string]$Message) {
    Write-Host "WARN $Message" -ForegroundColor Yellow
}

function Write-Fail([string]$Message) {
    Write-Host "FAIL $Message" -ForegroundColor Red
}

function Invoke-Gradle([string[]]$Tasks) {
    if (-not (Test-Path $gradle)) {
        throw "找不到 Gradle Wrapper：$gradle"
    }
    Write-Host "gradle $($Tasks -join ' ')" -ForegroundColor DarkGray
    & $gradle @Tasks
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle 执行失败：$($Tasks -join ' ')"
    }
}

function Get-GradleValue([string]$Pattern) {
    $file = Join-Path $root "app/build.gradle.kts"
    if (-not (Test-Path $file)) { return "" }
    $text = Get-Content $file -Raw -Encoding UTF8
    $match = [regex]::Match($text, $Pattern)
    if ($match.Success -and $match.Groups.Count -gt 1) {
        return $match.Groups[1].Value.Trim('"')
    }
    return ""
}

function Get-AppVersionInfo {
    [PSCustomObject]@{
        VersionName = Get-GradleValue 'versionName\s*=\s*"([^"]+)"'
        VersionCode = Get-GradleValue 'versionCode\s*=\s*(\d+)'
    }
}

function Get-AndroidSdk {
    $candidates = @()

    if ($env:ANDROID_SDK_ROOT) { $candidates += $env:ANDROID_SDK_ROOT }
    if ($env:ANDROID_HOME) { $candidates += $env:ANDROID_HOME }

    $localProps = Join-Path $root "local.properties"
    if (Test-Path $localProps) {
        $line = Get-Content $localProps -Encoding UTF8 |
            Where-Object { $_ -match '^\s*sdk\.dir\s*=' } |
            Select-Object -First 1
        if ($line) {
            $value = ($line -split '=', 2)[1].Trim()
            $value = $value.Replace('\:', ':').Replace('\\', '\')
            if ($value) { $candidates += $value }
        }
    }

    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path $candidate)) {
            return (Resolve-Path $candidate).Path
        }
    }
    return $null
}

function Get-BuildTools {
    $sdk = Get-AndroidSdk
    if (-not $sdk) { return $null }
    $base = Join-Path $sdk "build-tools"
    if (-not (Test-Path $base)) { return $null }
    return Get-ChildItem $base -Directory |
        Sort-Object { [version]$_.Name } -Descending |
        Select-Object -First 1
}

function Select-Device {
    if ($Device) {
        $env:ANDROID_SERIAL = $Device
        Write-Ok "使用指定设备：$Device"
        return $Device
    }

    $lines = @(adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\sdevice$' })
    if ($lines.Count -eq 0) {
        throw "没有已授权的 Android 设备。请连接设备或传入 -Device。"
    }
    if ($lines.Count -gt 1) {
        Write-Warn "检测到多台设备："
        $lines | ForEach-Object { Write-Host "  $_" }
        throw "请用 -Device 指定设备，例如：-Device 127.0.0.1:16384"
    }

    $serial = (($lines[0] -split '\s+')[0])
    $env:ANDROID_SERIAL = $serial
    Write-Ok "使用设备：$serial"
    return $serial
}

function Get-ApkInfo([string]$Path) {
    if (-not (Test-Path $Path)) {
        Write-Warn "产物不存在：$Path"
        return
    }

    $apk = Get-Item $Path
    $tools = Get-BuildTools
    Write-Host ""
    Write-Host "产物：$($apk.FullName)" -ForegroundColor White
    Write-Host "大小：$($apk.Length) 字节"
    Write-Host "时间：$($apk.LastWriteTime.ToString('yyyy-MM-dd HH:mm:ss'))"
    Write-Host "SHA-256：$((Get-FileHash $apk.FullName -Algorithm SHA256).Hash.ToLowerInvariant())"

    if (-not $tools) {
        Write-Warn "找不到 Android build-tools，跳过版本和 ABI 检查。"
        return
    }

    $aapt2 = Join-Path $tools.FullName "aapt2.exe"
    if ($IsWindows -and (Test-Path $aapt2)) {
        Write-Step "APK 信息"
        & $aapt2 dump badging $apk.FullName |
            Select-String -Pattern 'package:|native-code:' |
            Select-Object -First 4
    }

    $apksigner = Join-Path $tools.FullName $(if ($IsWindows) { "apksigner.bat" } else { "apksigner" })
    if (Test-Path $apksigner) {
        Write-Step "签名信息"
        & $apksigner verify --print-certs $apk.FullName 2>&1 | Select-Object -First 3
    }
}

function Invoke-Doctor {
    Write-Step "环境检查"
    $version = Get-AppVersionInfo
    Write-Host "项目版本：$($version.VersionName) ($($version.VersionCode))"

    if (Get-Command java -ErrorAction SilentlyContinue) {
        Write-Ok "Java 可用"
    } else {
        Write-Warn "找不到 java"
    }

    if (Get-Command adb -ErrorAction SilentlyContinue) {
        Write-Ok "adb 可用"
    } else {
        Write-Warn "找不到 adb"
    }

    if (Test-Path $gradle) {
        Write-Ok "Gradle Wrapper 存在"
    } else {
        Write-Warn "Gradle Wrapper 缺失"
    }

    $sdk = Get-AndroidSdk
    if ($sdk) {
        Write-Ok "Android SDK：$sdk"
    } else {
        Write-Warn "无法定位 Android SDK"
    }

    $tools = Get-BuildTools
    if ($tools) {
        Write-Ok "build-tools：$($tools.Name)"
    }

    $keystore = Join-Path $root "keystore.properties"
    if (Test-Path $keystore) {
        Write-Ok "release 签名配置存在"
    } else {
        Write-Warn "缺少 keystore.properties，Release 可能未签名"
    }

    Write-Step "设备"
    adb devices -l
}

function Invoke-Debug {
    if ($CleanFirst) { Invoke-Gradle @("clean") }
    Invoke-Gradle @("assembleDebug")
    Get-ApkInfo $debugApk

    if ($NoInstall) { return }

    $selected = Select-Device
    Write-Step "安装 Debug 包"
    adb install -r -d $debugApk
    if ($LASTEXITCODE -ne 0) { throw "Debug APK 安装失败" }
    Write-Ok "安装完成：$selected"
}

function Invoke-Release {
    if ($CleanFirst) { Invoke-Gradle @("clean") }
    Invoke-Gradle @("assembleRelease")
    Get-ApkInfo $releaseApk
}

function Invoke-Test {
    Invoke-Gradle @("testDebugUnitTest")
    if ($Connected) {
        Write-Step "运行设备仪器测试"
        Select-Device | Out-Null
        Invoke-Gradle @("connectedDebugAndroidTest")
    }
}

function Invoke-Lint {
    Invoke-Gradle @("lintDebug")
    $report = Join-Path $root "app/build/reports/lint-results-debug.html"
    if (Test-Path $report) {
        Write-Ok "lint 报告：$report"
    }
}

function Invoke-All {
    if ($CleanFirst) { Invoke-Gradle @("clean") }
    Invoke-Gradle @("assembleDebug", "assembleRelease", "testDebugUnitTest", "lintDebug")
    Get-ApkInfo $debugApk
    Get-ApkInfo $releaseApk
}

function Invoke-InstallDebug {
    if (-not (Test-Path $debugApk)) {
        Invoke-Gradle @("assembleDebug")
    }
    Select-Device | Out-Null
    Write-Step "安装 Debug 包"
    adb install -r -d $debugApk
    if ($LASTEXITCODE -ne 0) { throw "Debug APK 安装失败" }
    Write-Ok "安装完成"
}

function Invoke-RunApp {
    Invoke-InstallDebug
    Write-Step "启动应用"
    adb shell monkey -p com.ssjq.english -c android.intent.category.LAUNCHER 1 | Out-Null
    Write-Ok "应用已启动"
}

function Invoke-Logcat {
    Select-Device | Out-Null
    Write-Step "实时日志"
    Write-Host "按 Ctrl+C 停止。" -ForegroundColor DarkGray
    $pidValue = adb shell pidof com.ssjq.english
    if ($pidValue) {
        adb logcat --pid=$pidValue
    } else {
        adb logcat
    }
}

function Show-Menu {
    Clear-Host
    Write-Host "English Android 构建脚本" -ForegroundColor Cyan
    Write-Host ""
    Write-Host "[1] 环境检查"
    Write-Host "[2] 编译 Debug 并安装"
    Write-Host "[3] 编译 Release"
    Write-Host "[4] 单元测试"
    Write-Host "[5] lint"
    Write-Host "[6] 编译 Debug + Release，并跑测试与 lint"
    Write-Host "[7] 安装 Debug 包"
    Write-Host "[8] 启动应用"
    Write-Host "[9] 查看日志"
    Write-Host "[10] 查看设备"
    Write-Host "[11] 查看 APK 信息"
    Write-Host "[12] 清理项目"
    Write-Host "[0] 退出"

    $choice = Read-Host "选择操作"
    switch ($choice) {
        "1" { Invoke-Doctor }
        "2" { Invoke-Debug }
        "3" { Invoke-Release }
        "4" { Invoke-Test }
        "5" { Invoke-Lint }
        "6" { Invoke-All }
        "7" { Invoke-InstallDebug }
        "8" { Invoke-RunApp }
        "9" { Invoke-Logcat }
        "10" { adb devices -l }
        "11" { Get-ApkInfo $debugApk; Get-ApkInfo $releaseApk }
        "12" { Invoke-Gradle @("clean") }
        "0" { return }
        default { throw "未知选项：$choice" }
    }
}

switch ($Action) {
    "Menu" { Show-Menu }
    "Doctor" { Invoke-Doctor }
    "Debug" { Invoke-Debug }
    "Release" { Invoke-Release }
    "Test" { Invoke-Test }
    "Lint" { Invoke-Lint }
    "All" { Invoke-All }
    "InstallDebug" { Invoke-InstallDebug }
    "Run" { Invoke-RunApp }
    "Logcat" { Invoke-Logcat }
    "Devices" { adb devices -l }
    "ApkInfo" { Get-ApkInfo $debugApk; Get-ApkInfo $releaseApk }
    "Clean" { Invoke-Gradle @("clean") }
}
