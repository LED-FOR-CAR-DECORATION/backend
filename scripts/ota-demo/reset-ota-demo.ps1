<#
.SYNOPSIS
    Resets the firmware OTA demo (upload -> OTA download -> deprecate/rollback) so it can be run again.

.DESCRIPTION
    1. Database (DEV only, read from the backend .env): for the demo LED model, keeps only the "before"
       release, sets it back to ACTIVE (clearing its deprecation), deletes every other release of the model
       and the model's OTA sessions, and moves devices recorded on a deleted release (the demo device) back
       to the "before" release. Other units of the model are not touched. Stored binaries are left in the
       bucket; uploading the same version again overwrites them.
    2. Device (USB): writes the "before" firmware to app0 (0x10000) and erases the OTA boot record
       (otadata, 0xE000) so the board boots it even if the last OTA left it on app1. -WipeNvs also erases
       NVS (0x9000): saved Wi-Fi, OTA state and the CAN demo flag.

    The database step always prints its plan first and asks before changing anything (-Force skips the
    question, -DryRun stops after the plan). Partition offsets assume min_spiffs.csv (esp32dev).

.EXAMPLE
    .\reset-ota-demo.ps1 -ModelId 42 -Port COM8

.EXAMPLE
    .\reset-ota-demo.ps1 -ModelId 42 -DryRun
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][long]$ModelId,
    [string]$BeforeVersion = "1.0.0",
    [string]$Port,
    [string]$FirmwareBin = (Join-Path $PSScriptRoot "..\..\..\IoT-Device\.pio\build\esp32dev-ota-demo-before\firmware.bin"),
    [string]$EnvFile = (Join-Path $PSScriptRoot "..\..\.env"),
    [switch]$WipeNvs,
    [switch]$SkipDatabase,
    [switch]$SkipFlash,
    [switch]$DryRun,
    [switch]$Force
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

function Read-DotEnv([string]$path) {
    if (-not (Test-Path $path)) { throw "Env file not found: $path" }
    $values = @{}
    foreach ($line in Get-Content $path) {
        $trimmed = $line.Trim()
        if ($trimmed -eq "" -or $trimmed.StartsWith("#") -or -not $trimmed.Contains("=")) { continue }
        $key, $value = $trimmed.Split("=", 2)
        $values[$key.Trim()] = $value.Trim().Trim('"').Trim("'")   # last uncommented entry wins
    }
    return $values
}

function Find-PostgresDriver {
    $root = Join-Path $HOME ".m2\repository\org\postgresql\postgresql"
    $jar = Get-ChildItem -Path $root -Recurse -Filter "postgresql-*.jar" -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notmatch "sources|javadoc" } |
        Sort-Object { [version]($_.Directory.Name -replace '[^0-9.].*$', '') } -Descending |
        Select-Object -First 1
    if (-not $jar) { throw "PostgreSQL JDBC driver not found under $root. Build the backend once (mvnw package) to download it." }
    return $jar.FullName
}

function Invoke-DatabaseReset {
    $envValues = Read-DotEnv $EnvFile
    foreach ($key in "DEV_DB_URL", "DEV_DB_USERNAME", "DEV_DB_PASSWORD") {
        if (-not $envValues.ContainsKey($key)) { throw "$key is missing from $EnvFile" }
    }
    $driver = Find-PostgresDriver
    $javaFile = Join-Path $PSScriptRoot "ResetOtaDemoDatabase.java"

    $env:DEMO_DB_URL = $envValues["DEV_DB_URL"]
    $env:DEMO_DB_USERNAME = $envValues["DEV_DB_USERNAME"]
    $env:DEMO_DB_PASSWORD = $envValues["DEV_DB_PASSWORD"]
    try {
        Write-Host "`n== Database (DEV) ==" -ForegroundColor Cyan
        & java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" -cp $driver $javaFile $ModelId $BeforeVersion
        if ($LASTEXITCODE -ne 0) { throw "Database plan failed (exit $LASTEXITCODE)." }
        if ($DryRun) { return }
        if (-not $Force) {
            $answer = Read-Host "Apply these database changes? (y/N)"
            if ($answer -notmatch '^(y|yes)$') { Write-Host "Database left unchanged."; return }
        }
        & java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" -cp $driver $javaFile $ModelId $BeforeVersion --apply
        if ($LASTEXITCODE -ne 0) { throw "Database reset failed (exit $LASTEXITCODE); the transaction was rolled back." }
    }
    finally {
        Remove-Item Env:DEMO_DB_URL, Env:DEMO_DB_USERNAME, Env:DEMO_DB_PASSWORD -ErrorAction SilentlyContinue
    }
}

function Invoke-DeviceReset {
    Write-Host "`n== Device (USB) ==" -ForegroundColor Cyan
    $bin = Resolve-Path $FirmwareBin -ErrorAction SilentlyContinue
    if (-not $bin) {
        throw "Firmware not found: $FirmwareBin`nBuild it in the IoT-Device repo with: pio run -e esp32dev-ota-demo-before (or pass -FirmwareBin)."
    }
    $firstByte = [System.IO.File]::ReadAllBytes($bin.Path)[0]
    if ($firstByte -ne 0xE9) { throw "$($bin.Path) is not an ESP32 app image (first byte is not 0xE9)." }

    $steps = @(
        @("write_flash", "0x10000", $bin.Path),
        @("erase_region", "0xE000", "0x2000")
    )
    if ($WipeNvs) { $steps += , @("erase_region", "0x9000", "0x5000") }

    if ($DryRun) {
        foreach ($step in $steps) { Write-Host "python -m esptool --chip esp32 --port $Port $($step -join ' ')" }
        Write-Host "Dry run: device not flashed."
        return
    }
    if (-not $Port) { throw "Pass -Port (e.g. -Port COM8) to flash the device, or -SkipFlash." }
    & python -m esptool version *> $null
    if ($LASTEXITCODE -ne 0) { throw "esptool is not installed. Run: pip install esptool" }

    foreach ($step in $steps) {
        Write-Host "> esptool $($step -join ' ')"
        & python -m esptool --chip esp32 --port $Port @step
        if ($LASTEXITCODE -ne 0) { throw "esptool $($step[0]) failed (exit $LASTEXITCODE)." }
    }
    Write-Host "Device reset to the 'before' firmware. Reconnect it in the app before the next run." -ForegroundColor Green
    if ($WipeNvs) { Write-Host "NVS was wiped: set up the device's Wi-Fi again from the app." -ForegroundColor Yellow }
}

if (-not $SkipDatabase) { Invoke-DatabaseReset }
if (-not $SkipFlash) { Invoke-DeviceReset }
