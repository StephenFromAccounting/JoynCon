# JoynCon no-root: download fresh, clean build, reinstall on the Galaxy S22 Ultra (SM-S908*).
# Run with:  irm https://raw.githubusercontent.com/StephenFromAccounting/JoynCon/no-root/tools/build_install_s22.ps1 | iex
# Continue, not Stop: Windows PowerShell 5.1 turns any stderr text from adb/git/gradle into a fatal
# error under Stop. Every step checks its own result and throws on failure instead.
$ErrorActionPreference = "Continue"
function Step($m) { Write-Host "`n=== $m ===" -ForegroundColor Cyan }

try {
    Step "Tools"
    $jdk = Get-ChildItem "C:\Program Files\Microsoft\jdk-21*" -Directory -EA SilentlyContinue | Select-Object -First 1
    if (!$jdk) { throw "JDK 21 not found in C:\Program Files\Microsoft" }
    $env:JAVA_HOME = $jdk.FullName; $env:ANDROID_HOME = "C:\Android"; $env:ANDROID_SDK_ROOT = "C:\Android"
    $env:Path = "$env:JAVA_HOME\bin;C:\Program Files\Git\cmd;$env:Path"
    $adb = "$HOME\Documents\scrcpy-win64-v4.1\adb.exe"
    if (!(Test-Path $adb)) { throw "adb not found at $adb" }

    Step "Download a fresh copy of the no-root branch (zip, no git needed)"
    $src = "$HOME\Documents\JoynCon-noroot"
    $zip = "$HOME\Documents\JoynCon-no-root.zip"
    Set-Location $HOME
    if (Test-Path $src) { Remove-Item $src -Recurse -Force -ErrorAction Stop }
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $got = $false
    foreach ($try in 1..3) {
        try {
            Invoke-WebRequest -UseBasicParsing -Uri "https://github.com/StephenFromAccounting/JoynCon/archive/refs/heads/no-root.zip" -OutFile $zip -ErrorAction Stop
            $got = $true; break
        } catch { Write-Host "Download attempt $try failed: $($_.Exception.Message)" -ForegroundColor Yellow; Start-Sleep 3 }
    }
    if (!$got) { throw "Could not download the code from GitHub. If NordVPN is on, turn it off and run again." }
    Expand-Archive $zip "$HOME\Documents\_jc_tmp" -Force -ErrorAction Stop
    Move-Item "$HOME\Documents\_jc_tmp\JoynCon-no-root" $src -ErrorAction Stop
    Remove-Item "$HOME\Documents\_jc_tmp", $zip -Recurse -Force -ErrorAction SilentlyContinue
    Set-Location $src
    "sdk.dir=C:\\Android" | Set-Content local.properties
    Write-Host "Code downloaded to $src"

    Step "Clean build (a few minutes)"
    $exp = "$HOME\Documents\JoynCon\export"; New-Item -ItemType Directory -Force $exp -ErrorAction Stop | Out-Null
    $log = "$exp\build-noroot.log"
    & .\gradlew.bat clean assembleDebug --no-daemon 2>&1 | Tee-Object -FilePath $log
    $ok = ($LASTEXITCODE -eq 0)
    if (!$ok) {
        Write-Host "`nBUILD ERRORS:" -ForegroundColor Red
        Select-String -Path $log -Pattern '^e: |error:|What went wrong' -Context 0,3 | Select-Object -First 10 | ForEach-Object { $_.Line; $_.Context.PostContext }
        throw "Build failed - paste the lines above to Claude. Full log: $log"
    }
    $apk = "$exp\JoynCon-0.2.0-noroot.apk"
    Copy-Item .\app\build\outputs\apk\debug\app-debug.apk $apk -Force -ErrorAction Stop

    Step "Find the S22 Ultra"
    & $adb start-server | Out-Null
    $s22 = $null
    foreach ($line in (& $adb devices) | Select-Object -Skip 1) {
        if ($line -match "^(\S+)\s+device$") {
            $serial = $matches[1]
            $model = (& $adb -s $serial shell getprop ro.product.model).Trim()
            Write-Host "Found $serial = $model"
            if ($model -like "SM-S908*") { $s22 = $serial }
        }
    }
    if (!$s22) { throw "S22 Ultra not found - plug it in / allow USB debugging, then run again" }

    Step "Reinstall"
    & $adb -s $s22 shell am force-stop com.eastonseidel.joyncon 2>$null | Out-Null
    & $adb -s $s22 uninstall com.eastonseidel.joyncon 2>&1 | Out-Null
    $out = (& $adb -s $s22 install $apk 2>&1 | Out-String)
    if ($out -notmatch "Success") { throw "Install failed: $out" }
    & $adb -s $s22 shell monkey -p com.eastonseidel.joyncon -c android.intent.category.LAUNCHER 1 2>&1 | Out-Null
    $v = ((& $adb -s $s22 shell dumpsys package com.eastonseidel.joyncon) -match "versionName" | Select-Object -First 1)
    Write-Host "`nINSTALLED on S22 Ultra ($s22) - $("$v".Trim())" -ForegroundColor Green
}
catch {
    Write-Host "`nSTOPPED: $($_.Exception.Message)" -ForegroundColor Red
}
