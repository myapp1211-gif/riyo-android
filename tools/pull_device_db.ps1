# Copies Riyo's database from a USB-connected phone (debug build only: uses run-as).
# Output goes OUTSIDE the repository, to ..\device-data\<timestamp>\. That folder holds real
# notification content (bank alerts, OTPs, messages): never commit it, never share it.
param(
    [string]$OutRoot = (Join-Path (Split-Path -Parent (Split-Path -Parent $PSScriptRoot)) "device-data")
)
$ErrorActionPreference = "Stop"
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { $adb = "adb" }

$devices = & $adb devices | Select-String "\tdevice$"
if (-not $devices) { throw "No authorized device. Plug in the phone, unlock it and allow USB debugging." }

$out = Join-Path $OutRoot (Get-Date -Format "yyyy-MM-dd_HHmm")
New-Item -ItemType Directory -Force $out | Out-Null
foreach ($f in "riyo.db", "riyo.db-wal", "riyo.db-shm") {
    cmd /c "`"$adb`" exec-out run-as com.riyo.app cat databases/$f > `"$out\$f`""
}
Write-Output "Pulled to $out"
Write-Output "Report: py tools\validation_report.py `"$out\riyo.db`""
