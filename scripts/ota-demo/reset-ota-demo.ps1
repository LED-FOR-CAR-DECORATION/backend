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

    Works on any machine with PowerShell (Windows PowerShell 5.1 or pwsh 7 on Windows/macOS/Linux):
    - esptool: "python -m esptool" if installed, otherwise the copy bundled with PlatformIO.
    - -Build compiles the "before" image with PlatformIO first.
    - The PostgreSQL JDBC driver is taken from ~/.m2, or downloaded once with the backend's Maven wrapper.

.EXAMPLE
    .\reset-ota-demo.ps1 -ModelId 42 -Port COM8

.EXAMPLE
    .\reset-ota-demo.ps1 -ModelId 42 -Port COM8 -Build -IoTRepo D:\code\IoT-Device

.EXAMPLE
    .\reset-ota-demo.ps1 -ModelId 42 -DryRun
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][long]$ModelId,
    [string]$BeforeVersion = "1.0.0",
    [string]$Port,
    [string]$IoTRepo,
    [string]$BuildEnv = "esp32dev-ota-demo-before",
    [string]$FirmwareBin,
    [string]$EnvFile,
    [switch]$Build,
    [switch]$WipeNvs,
    [switch]$SkipDatabase,
    [switch]$SkipFlash,
    [switch]$DryRun,
    [switch]$Force
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$OnWindows = ($env:OS -eq "Windows_NT")
$BackendRoot = [System.IO.Path]::GetFullPath([System.IO.Path]::Combine($PSScriptRoot, "..", ".."))
if (-not $IoTRepo) { $IoTRepo = [System.IO.Path]::Combine($BackendRoot, "..", "IoT-Device") }
if (-not $FirmwareBin) { $FirmwareBin = [System.IO.Path]::Combine($IoTRepo, ".pio", "build", $BuildEnv, "firmware.bin") }
if (-not $EnvFile) { $EnvFile = [System.IO.Path]::Combine($BackendRoot, ".env") }
$PioHome = if ($env:PLATFORMIO_CORE_DIR) { $env:PLATFORMIO_CORE_DIR } else { [System.IO.Path]::Combine($HOME, ".platformio") }

function Read-DotEnv([string]$path) {
    if (-not (Test-Path $path)) { throw "Env file not found: $path (copy the backend .env to this machine or pass -EnvFile)." }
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
    $root = [System.IO.Path]::Combine($HOME, ".m2", "repository", "org", "postgresql", "postgresql")
    $find = {
        Get-ChildItem -Path $root -Recurse -Filter "postgresql-*.jar" -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -notmatch "sources|javadoc" } |
            Sort-Object { [version]($_.Directory.Name -replace '[^0-9.].*$', '') } -Descending |
            Select-Object -First 1
    }
    $jar = & $find
    if (-not $jar) {
        Write-Host "PostgreSQL JDBC driver not in ~/.m2; downloading it with the Maven wrapper..."
        $mvnw = if ($OnWindows) { [System.IO.Path]::Combine($BackendRoot, "mvnw.cmd") } else { [System.IO.Path]::Combine($BackendRoot, "mvnw") }
        & $mvnw -q -f ([System.IO.Path]::Combine($BackendRoot, "pom.xml")) dependency:get "-Dartifact=org.postgresql:postgresql:42.7.13"
        if ($LASTEXITCODE -ne 0) { throw "Could not download the PostgreSQL JDBC driver (exit $LASTEXITCODE)." }
        $jar = & $find
        if (-not $jar) { throw "PostgreSQL JDBC driver still not found under $root." }
    }
    return $jar.FullName
}

function Find-Pio {
    $onPath = Get-Command pio -ErrorAction SilentlyContinue
    if ($onPath) { return $onPath.Source }
    $candidates = @(
        [System.IO.Path]::Combine($PioHome, "penv", "Scripts", "pio.exe"),
        [System.IO.Path]::Combine($PioHome, "penv", "bin", "pio")
    )
    foreach ($candidate in $candidates) { if (Test-Path $candidate) { return $candidate } }
    throw "PlatformIO (pio) not found on PATH or in $PioHome. Install PlatformIO or build the image yourself and pass -FirmwareBin."
}

# Returns the command (array) that runs esptool: pip-installed esptool first, then PlatformIO's bundled copy.
function Find-Esptool {
    foreach ($python in @("python", "python3", "py")) {
        if (Get-Command $python -ErrorAction SilentlyContinue) {
            & $python -m esptool version *> $null
            if ($LASTEXITCODE -eq 0) { return , @($python, "-m", "esptool") }
        }
    }
    $pioPython = @(
        [System.IO.Path]::Combine($PioHome, "penv", "Scripts", "python.exe"),
        [System.IO.Path]::Combine($PioHome, "penv", "bin", "python")
    ) | Where-Object { Test-Path $_ } | Select-Object -First 1
    $esptoolPy = [System.IO.Path]::Combine($PioHome, "packages", "tool-esptoolpy", "esptool.py")
    if ($pioPython -and (Test-Path $esptoolPy)) { return , @($pioPython, $esptoolPy) }
    throw "esptool not found. Run 'pip install esptool', or build any ESP32 project once with PlatformIO so it downloads tool-esptoolpy."
}

function Invoke-DatabaseReset {
    $envValues = Read-DotEnv $EnvFile
    foreach ($key in "DEV_DB_URL", "DEV_DB_USERNAME", "DEV_DB_PASSWORD") {
        if (-not $envValues.ContainsKey($key)) { throw "$key is missing from $EnvFile" }
    }
    if (-not (Get-Command java -ErrorAction SilentlyContinue)) { throw "Java (JDK 17 or newer) is required for the database step." }
    $driver = Find-PostgresDriver
    $javaFile = [System.IO.Path]::Combine($PSScriptRoot, "ResetOtaDemoDatabase.java")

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
    if ($Build) {
        $pio = Find-Pio
        if ($DryRun) {
            Write-Host "$pio run -d `"$IoTRepo`" -e $BuildEnv"
        } else {
            Write-Host "> pio run -e $BuildEnv"
            & $pio run -d $IoTRepo -e $BuildEnv
            if ($LASTEXITCODE -ne 0) { throw "PlatformIO build failed (exit $LASTEXITCODE)." }
        }
    }

    $bin = Resolve-Path $FirmwareBin -ErrorAction SilentlyContinue
    if (-not $bin) {
        if ($DryRun -and $Build) {
            $binPath = $FirmwareBin
        } else {
            throw "Firmware not found: $FirmwareBin`nBuild it with -Build (or 'pio run -e $BuildEnv' in the IoT-Device repo), or pass -FirmwareBin."
        }
    } else {
        $binPath = $bin.Path
        $firstByte = [System.IO.File]::ReadAllBytes($binPath)[0]
        if ($firstByte -ne 0xE9) { throw "$binPath is not an ESP32 app image (first byte is not 0xE9)." }
    }

    $steps = @(
        @("write_flash", "0x10000", $binPath),
        @("erase_region", "0xE000", "0x2000")
    )
    if ($WipeNvs) { $steps += , @("erase_region", "0x9000", "0x5000") }

    if ($DryRun) {
        foreach ($step in $steps) { Write-Host "esptool --chip esp32 --port $Port $($step -join ' ')" }
        Write-Host "Dry run: device not flashed."
        return
    }
    if (-not $Port) { throw "Pass -Port (e.g. -Port COM8 or -Port /dev/ttyUSB0) to flash the device, or -SkipFlash." }
    $esptool = Find-Esptool
    $exe = $esptool[0]
    $prefix = @($esptool | Select-Object -Skip 1)

    foreach ($step in $steps) {
        Write-Host "> esptool $($step -join ' ')"
        & $exe @prefix --chip esp32 --port $Port @step
        if ($LASTEXITCODE -ne 0) { throw "esptool $($step[0]) failed (exit $LASTEXITCODE)." }
    }
    Write-Host "Device reset to the 'before' firmware. Reconnect it in the app before the next run." -ForegroundColor Green
    if ($WipeNvs) { Write-Host "NVS was wiped: set up the device's Wi-Fi again from the app." -ForegroundColor Yellow }
}

if (-not $SkipDatabase) { Invoke-DatabaseReset }
if (-not $SkipFlash) { Invoke-DeviceReset }
