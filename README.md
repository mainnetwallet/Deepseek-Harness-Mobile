# DSH Mobile

Native Android app (Kotlin, Material 3) that starts the **DSH** server inside Termux (Ubuntu by default),
waits for it on `127.0.0.1:3080`, and shows it in a locked-down WebView. Package `com.dshmobile.app`,
minSdk 26, targetSdk 34, Java 17. Dependencies: AndroidX, Material Components, AndroidX DataStore only.

> **Status:** the startup script was executed and tested in a Linux sandbox (start, no-duplicate start, stop,
> unrelated-process safety). The Kotlin/Gradle project had **not been compiled or run on a device** when this
> README was written; the GitHub Actions run is the first real build. Debug APKs are for testing only and are
> not equivalent to a production-signed release.

## Features

- First-launch explanation, permission setup (Termux RUN_COMMAND, notifications)
- Termux `RUN_COMMAND` integration with real result handling (not "intent sent = success")
- Automatic creation of `~/dsh-start.sh` (executable) whenever it is missing or outdated
- Ubuntu mode (default, via `proot-distro`) and Termux mode, switchable in Settings
- Polling of `127.0.0.1:3080`, loading screen with 90 s timeout and Retry
- Secure WebView: JavaScript + DOM storage, file chooser, back navigation,
  navigation and sub-resource blocking for every origin except `http://127.0.0.1:3080`; pull-to-refresh is off
  (scrolling inside DSH never reloads the page); optional **Desktop view** (desktop user agent + 1024 px viewport)
- Material 3 settings bottom sheet, persistent DataStore settings
- `DshKeepAliveService` foreground service (type `specialUse`) with persistent Open / Stop notification,
  bounded partial WakeLock, server check every 15 s, bounded recovery (3 attempts, spaced), no duplicate processes
- Stop kills only the process the script started (pid + start-time match) and disables auto-recovery until you start again
- Samsung One UI battery checklist, Termux permission error handling (copy command, Open Termux), troubleshooting dialog

Android cannot guarantee uninterrupted background execution. The service and checklist reduce the chance of
being stopped; they do not prevent it.

## Architecture

| File | Role |
|---|---|
| `DshConfig.kt` | Host/port, timeouts, paths, **`DSH_LAUNCH_COMMAND`**, exact `allow-external-apps` command |
| `StartupScript.kt` | Builds `dsh-start.sh` and the base64 one-shot command that writes it |
| `TermuxBridge.kt` | RUN_COMMAND intents, mutable PendingIntent result receiver, typed results |
| `MainActivity.kt` | State machine (onboarding, loading, web, errors), WebView, dialogs |
| `DshKeepAliveService.kt` | Foreground service, WakeLock, health checks, recovery |
| `SettingsBottomSheet.kt` | Material 3 settings |
| `Settings.kt` | DataStore-backed settings (mode, onboarded, userStopped, keepAlive, desktopView) |
| `DesktopMode.kt` | Desktop user agent and viewport script for the Desktop view option |
| `UrlPolicy.kt`, `RecoveryPolicy.kt`, `ServerProbe.kt` | Pure, unit-tested helpers |

```
.github/workflows/android-ci.yml
app/src/main/java/com/dshmobile/app/   Kotlin sources
app/src/main/res/                      layouts, strings, icons, network security config
app/src/test/java/com/dshmobile/app/   unit tests
gradle/wrapper/                        Gradle 8.7 wrapper
```

### How DSH is launched

`DshConfig.DSH_LAUNCH_COMMAND` is
`cd ~/deepseek-harness && exec node --import tsx/esm apps/cli/src/bin.ts web --host 127.0.0.1 --port 3080 --no-open`.
If your DSH lives elsewhere, change that one constant (no single quotes in it; keep `exec` before the final program).
It is executed as `bash -lc '<command>'` in Termux or in Ubuntu. `dsh web` protects itself with a token: the app reads the
newest `http://127.0.0.1:3080/?token=...` line from `~/dsh.log` and opens that URL (the token is never shown or logged by the app).
If the launch command exits right after starting, the app reports it immediately instead of waiting for the timeout.

## Setup on the phone

1. Install **Termux from F-Droid** (the Play Store build is outdated and will not work).
2. In Termux set up Ubuntu, Node.js (22.19+ or 24+), npm and DSH:
   ```
   pkg update && pkg install -y proot-distro
   proot-distro install ubuntu
   proot-distro login ubuntu -- bash -lc 'apt update && apt install -y nodejs npm && node -v && npm -v'
   ```
   Then put DeepSeek Harness in `~/deepseek-harness` inside Ubuntu (with its dependencies installed) and verify
   `cd ~/deepseek-harness && node --import tsx/esm apps/cli/src/bin.ts web --help` works there.
3. **One-time** Termux setting (the app cannot grant this itself). Run once in Termux, then fully close and reopen Termux:
   ```
   mkdir -p ~/.termux && touch ~/.termux/termux.properties && { grep -qxF 'allow-external-apps=true' ~/.termux/termux.properties || echo 'allow-external-apps=true' >> ~/.termux/termux.properties; }
   ```
4. Open DSH Mobile, read the intro, tap **Grant permissions** (Run commands in Termux environment, notifications), tap **Continue**.
   The app creates `~/dsh-start.sh` automatically. Do not create it by hand.

## Samsung Galaxy S23 Ultra (One UI) battery settings

1. Settings, Apps, Termux, Battery: **Unrestricted**. Same for DSH Mobile.
2. Settings, Battery, Background usage limits: turn off *Put unused apps to sleep*; remove both apps from *Sleeping apps* / *Deep sleeping apps*; add them to *Never sleeping apps*.
3. Pull down the Termux notification and tap **Acquire wakelock**.
4. Optional, from a computer with ADB (Android 12+ phantom process killer):
   ```
   adb shell "settings put global settings_enable_monitor_phantom_procs false"
   ```
   On some builds you may also need:
   `adb shell device_config set_sync_disabled_for_tests persistent` and
   `adb shell device_config put activity_manager max_phantom_processes 2147483647`.

If Termux keeps being killed: re-check the list above, keep the DSH Mobile notification visible, and avoid force-stopping either app.

## Using the app

- **Switch mode:** Settings (gear button), choose Ubuntu or Termux, tap **Restart DSH**.
- **Stop DSH:** Settings, **Stop DSH**, or the **Stop** action in the notification. DSH will not restart automatically until you tap **Start DSH** or reopen the app.
- **Logs:** in Termux run `tail -n 50 ~/dsh.log`.
- **Script commands** (generated file): `dsh-start.sh` (Termux), `dsh-start.sh ubuntu`, `dsh-start.sh stop`.

## Build and test locally

Requires JDK 17 and the Android SDK (platform 34). On Windows use `gradlew.bat`.

```
java -version
./gradlew --version
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

## GitHub Actions

`.github/workflows/android-ci.yml` runs on pushes and pull requests to `main` and on manual dispatch
(Actions tab, Android CI, Run workflow). It uses `contents: read` only, JDK 17 (Temurin), the Android SDK,
the Gradle wrapper (validated), builds the debug APK, runs unit tests and lint, and uploads:

- a **GitHub Release** per build (tag `build-<run>-<sha>`, APK `DSH-Mobile-debug-<run>-<sha>.apk`), created on every push to `main` or manual run from `main`; older releases are kept
- artifact **`DSH-Mobile-debug-apk`** (`app/build/outputs/apk/debug/app-debug.apk`, 30 days; the step fails if the file is missing)
- artifact `DSH-Mobile-reports` (test and lint reports, always uploaded)

**Stable signing key (needed to update the app in place).** Without it every CI run invents a new debug key and Android
refuses to install a build over the previous one ("App not installed"). The workflow therefore signs with the key stored in
the repository secrets `DSH_DEBUG_KEYSTORE_B64` (base64 keystore, alias `dsh-debug`) and `DSH_DEBUG_KEYSTORE_PASSWORD`.
If they are missing it falls back to a throwaway key and you must uninstall before installing the next build. Each CI build
also gets `versionCode` = run number. Actions are pinned to major versions; pin them to commit SHAs if your policy requires it.

### Download and install

0. Easiest: GitHub repo, **Releases**, open the newest entry (marked Latest) and download its `.apk`.
1. Or: GitHub repo, **Actions**, open the latest successful **Android CI** run.
2. Under **Artifacts** download `DSH-Mobile-debug-apk` (a zip containing `app-debug.apk`) and unzip it.
3. Copy `app-debug.apk` to the Galaxy S23 Ultra, open it, and allow *Install unknown apps* for your file manager/browser when asked.

## Security notes and limitations

- DSH is only reached at `127.0.0.1:3080`. Cleartext HTTP is permitted for that single host by the network security config; everything else is HTTPS-only.
- The WebView blocks navigation and sub-resources to any other origin, disables file/content access and mixed content, and has remote debugging off.
- The app never logs page content, prompts, responses, credentials or tokens, and does not show Termux command output.
- RUN_COMMAND lets this app run commands in Termux once you enable `allow-external-apps`; other apps with that permission could do the same. Only enable it on a phone you control.
- Stop only terminates the process recorded by `dsh-start.sh`. A DSH instance you started by hand is left alone.
- Foreground service type is `specialUse`; Google Play distribution would require a policy declaration. This project targets sideloaded testing.
- Debug builds are debuggable-signed with the debug key and are not a production release.
