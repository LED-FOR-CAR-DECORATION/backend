# OTA demo reset

Puts the firmware OTA demo back to its starting point so it can be run again:
**"before" (1.0.0) ACTIVE in the database and flashed on the device.**

## The demo
1. Flash `esp32dev-ota-demo-before` (1.0.0) over USB.
2. Upload "before" through DEV-12 as `1.0.0` (on 64x32 the seeded 1.0.0 has no file yet and takes this one), then "after" (`esp32dev-ota-demo-after`) as `1.1.0`.
3. OTA the device to 1.1.0.
4. Deprecate 1.1.0 (DEV-13): 1.0.0 becomes ACTIVE again.
5. OTA the device back to 1.0.0 (rollback).

DEV-12 only accepts versions higher than every existing one, so 1.1.0 cannot be uploaded again
until its row is gone. That is what this script fixes.

## Usage (PowerShell)
```powershell
.\reset-ota-demo.ps1 -ModelId 2 -DryRun          # show what would change, touch nothing
.\reset-ota-demo.ps1 -ModelId 2 -Port COM8       # reset database (asks first) and reflash the device
.\reset-ota-demo.ps1 -ModelId 2 -Port COM8 -Build # build "before" with PlatformIO first, then flash
```

| Option | Meaning |
|---|---|
| `-ModelId` | LED model used for the demo (required). Use a dedicated demo model. |
| `-BeforeVersion` | Release to keep, default `1.0.0`. |
| `-Port` | Serial port of the device, e.g. `COM8` or `/dev/ttyUSB0`. |
| `-IoTRepo` | IoT-Device checkout, default: next to the backend repo (`..\IoT-Device`). |
| `-BuildEnv` | PlatformIO environment of the "before" image, default `esp32dev-ota-demo-before`. |
| `-Build` | Build that environment with PlatformIO before flashing. |
| `-FirmwareBin` | Image to flash, default `<IoTRepo>/.pio/build/<BuildEnv>/firmware.bin`. |
| `-EnvFile` | Backend `.env` with the `DEV_DB_*` keys, default the backend repo's `.env`. |
| `-WipeNvs` | Also erase NVS: saved Wi-Fi, OTA state and the CAN demo flag (Wi-Fi must be set up again). |
| `-SkipDatabase` / `-SkipFlash` | Run only one half. |
| `-DryRun` | Print the database plan and the esptool commands, change nothing. |
| `-Force` | Do not ask before changing the database. |

## What it changes
**Database (DEV only)**: credentials come from `DEV_DB_*` in the backend `.env`; production keys are never read. In one transaction it:
- keeps only `BeforeVersion` for the model and sets it back to `ACTIVE`, clearing its deprecation;
- deletes the model's other releases and its OTA sessions;
- moves devices recorded on a deleted release to `BeforeVersion`. Other units of the model are untouched.

Stored binaries stay in the bucket; uploading the same version again overwrites them.

**Device (USB)**: writes the image to app0 (`0x10000`) and erases the OTA boot record (`otadata`, `0xE000`) so the board boots it even if the last OTA left it on app1. Offsets assume `min_spiffs.csv`.

## Requirements
Runs on Windows PowerShell 5.1 or PowerShell 7 (Windows, macOS, Linux).

| Step | Needs |
|---|---|
| Database | Java 17+; the backend `.env` with `DEV_DB_*` (gitignored, so copy it to a new machine or pass `-EnvFile`). The PostgreSQL JDBC driver comes from `~/.m2`, or is downloaded once with the backend's Maven wrapper. |
| Device | esptool: `pip install esptool`, or the copy PlatformIO already downloaded (`~/.platformio/packages/tool-esptoolpy`). |
| Device with `-Build` | PlatformIO (`pio` on PATH or in `~/.platformio/penv`). |

## Using another machine
On the machine with PlatformIO and the board plugged in, clone the backend next to IoT-Device, copy the backend `.env`, and run:
```powershell
.\reset-ota-demo.ps1 -ModelId 2 -Port COM8 -Build
```
Or split the work: run `-SkipFlash` on any machine with the `.env`, and `-SkipDatabase -Build -Port COM8` on the PlatformIO machine (no `.env` or Java needed there).
