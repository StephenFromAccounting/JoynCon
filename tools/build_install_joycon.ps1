# JoynCon Joy-Con edition (branch joycon-only): download fresh, clean build, install on every connected phone
# (Galaxy S22 Ultra over Shizuku, rooted A51, or both).
# Build only, no install:  $env:JC_NOINSTALL=1; irm https://raw.githubusercontent.com/StephenFromAccounting/JoynCon/joycon-only/tools/build_install_joycon.ps1 | iex
# Build + install, run with:  irm https://raw.githubusercontent.com/StephenFromAccounting/JoynCon/joycon-only/tools/build_install_joycon.ps1 | iex
# Continue, not Stop: Windows PowerShell 5.1 turns any stderr text from adb/gradle into a fatal error
# under Stop. Every step checks its own result and throws on failure instead.
$ErrorActionPreference = "Continue"
# The progress bar makes Invoke-WebRequest in PowerShell 5.1 many times slower; hide it.
$ProgressPreference = "SilentlyContinue"
function Step($m) { Write-Host "`n=== $m ===" -ForegroundColor Cyan }
$branch = "joycon-only"
$pkg = "com.joyncon.ts_jconly"

try {
    Step "Tools"
    $jdk = Get-ChildItem "C:\Program Files\Microsoft\jdk-21*" -Directory -EA SilentlyContinue | Select-Object -First 1
    if (!$jdk) { throw "JDK 21 not found in C:\Program Files\Microsoft" }
    $env:JAVA_HOME = $jdk.FullName; $env:ANDROID_HOME = "C:\Android"; $env:ANDROID_SDK_ROOT = "C:\Android"
    $env:Path = "$env:JAVA_HOME\bin;$env:Path"
    $adb = "$HOME\Documents\scrcpy-win64-v4.1\adb.exe"
    if (!(Test-Path $adb)) { throw "adb not found at $adb" }

    Step "Download a fresh copy of the $branch branch"
    $src = "$HOME\Documents\joyncon_test_jconly"
    $zip = "$HOME\Documents\JoynCon-$branch.zip"
    Set-Location $HOME
    if (Test-Path $src) { Remove-Item $src -Recurse -Force -ErrorAction Stop }
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $got = $false
    foreach ($try in 1..3) {
        try {
            Invoke-WebRequest -UseBasicParsing -Uri "https://github.com/StephenFromAccounting/JoynCon/archive/refs/heads/$branch.zip" -OutFile $zip -TimeoutSec 180 -ErrorAction Stop
            $got = $true; break
        } catch { Write-Host "Download attempt $try failed: $($_.Exception.Message)" -ForegroundColor Yellow; Start-Sleep 3 }
    }
    if (!$got) { throw "Could not download the code from GitHub. If NordVPN is on, turn it off and run again." }
    Expand-Archive $zip "$HOME\Documents\_jc_tmp" -Force -ErrorAction Stop
    Move-Item "$HOME\Documents\_jc_tmp\JoynCon-$branch" $src -ErrorAction Stop
    Remove-Item "$HOME\Documents\_jc_tmp", $zip -Recurse -Force -ErrorAction SilentlyContinue
    Set-Location $src
    "sdk.dir=C:\\Android" | Set-Content local.properties
    Write-Host "Code downloaded to $src"

    Step "Clean build (a few minutes)"
    $exp = "$HOME\Documents\JoynCon\export"; New-Item -ItemType Directory -Force $exp -ErrorAction Stop | Out-Null
    $log = "$exp\build-joycon.log"
    & .\gradlew.bat clean assembleDebug --no-daemon 2>&1 | Tee-Object -FilePath $log
    if ($LASTEXITCODE -ne 0) {
        Write-Host "`nBUILD ERRORS:" -ForegroundColor Red
        Select-String -Path $log -Pattern '^e: |error:|What went wrong' -Context 0,3 | Select-Object -First 12 | ForEach-Object { $_.Line; $_.Context.PostContext }
        throw "Build failed. Full log: $log"
    }
    $apk = "$exp\JoynCon-joycon.apk"
    Copy-Item .\app\build\outputs\apk\debug\app-debug.apk $apk -Force -ErrorAction Stop
    Write-Host "APK: $apk" -ForegroundColor Green

    if ($env:JC_NOINSTALL -eq "1") { Write-Host "`nBuild only (JC_NOINSTALL=1): nothing installed. APK: $apk" -ForegroundColor Green; return }

    Step "Install on every connected phone"
    & $adb start-server | Out-Null
    $phones = @()
    foreach ($line in (& $adb devices) | Select-Object -Skip 1) {
        if ($line -match "^(\S+)\s+device$") { $phones += $matches[1] }
    }
    if ($phones.Count -eq 0) { throw "No phone found - plug it in / allow USB debugging, then run again (the APK is built: $apk)" }
    foreach ($serial in $phones) {
        $model = (& $adb -s $serial shell getprop ro.product.model | Out-String).Trim()
        Write-Host "`n$serial = $model"
        & $adb -s $serial shell am force-stop $pkg 2>&1 | Out-Null
        # The older JoynCon (com.eastonseidel.joyncon) would fight over the Joy-Cons: stop it (not uninstalled).
        & $adb -s $serial shell am force-stop com.eastonseidel.joyncon 2>&1 | Out-Null
        # -r keeps your mappings and settings. Only if the old copy was signed by another PC, uninstall first.
        $out = (& $adb -s $serial install -r $apk 2>&1 | Out-String)
        if ($out -match "INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match") {
            Write-Host "Different signing key on the phone: uninstalling the old copy first" -ForegroundColor Yellow
            & $adb -s $serial uninstall $pkg 2>&1 | Out-Null
            $out = (& $adb -s $serial install $apk 2>&1 | Out-String)
        }
        if ($out -notmatch "Success") { Write-Host "Install failed on ${model}: $out" -ForegroundColor Red; continue }
        # Rooted phone (Magisk): grant JoynCon root up front so the root engine works on the first Connect.
        $rootId = (& $adb -s $serial shell "su -c id" 2>&1 | Out-String)
        if ($rootId -match "uid=0") {
            $uidLine = (& $adb -s $serial shell pm list packages -U $pkg | Out-String)
            if ($uidLine -match "uid:(\d+)") {
                $uid = $matches[1]
                # Sent through su's stdin: PowerShell 5.1 mangles nested quotes in native-command arguments.
                $sql = "magisk --sqlite 'REPLACE INTO policies (uid,policy,until,logging,notification) VALUES($uid,2,0,1,1)'`nmagisk --sqlite 'SELECT uid,policy FROM policies WHERE uid=$uid'`nexit`n"
                $chk = ($sql | & $adb -s $serial shell su 2>&1 | Out-String).Trim()
                Write-Host "Root (Magisk) grant for uid ${uid}: $chk" -ForegroundColor Green
                Write-Host "  (if that line is empty, open Magisk > Superuser and switch JoynCon on, or allow the prompt on first Connect)"
            }
        } else {
            Write-Host "No adb root on $model (fine for Shizuku phones)."
        }
        & $adb -s $serial shell monkey -p $pkg -c android.intent.category.LAUNCHER 1 2>&1 | Out-Null
        $v = ((& $adb -s $serial shell dumpsys package $pkg) -match "versionName" | Select-Object -First 1)
        Write-Host "INSTALLED on $model ($serial) - $("$v".Trim())" -ForegroundColor Green
    }
}
catch {
    Write-Host "`nSTOPPED: $($_.Exception.Message)" -ForegroundColor Red
}
