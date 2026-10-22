# Deepseek Harness Mobile

[![Android CI](https://github.com/mainnetwallet/Deepseek-Harness-Mobile/actions/workflows/android-ci.yml/badge.svg)](https://github.com/mainnetwallet/Deepseek-Harness-Mobile/actions/workflows/android-ci.yml)
![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9-7F52FF)
![Material 3](https://img.shields.io/badge/UI-Material%203-6750A4)

Run **DeepSeek Harness (DSH)** on your own phone. Deepseek Harness Mobile is a native Android app that starts the DSH
web server inside [Termux](https://termux.dev) (in an Ubuntu container by default), waits until it answers, and shows
the DSH web UI in a locked-down WebView. Nothing leaves the device: the server only listens on `127.0.0.1:3080`.

> The app itself is labelled **DSH Mobile** on the phone. Package: `com.dshmobile.app`.

## Contents

- [Features](#features)
- [How it works](#how-it-works)
- [Requirements](#requirements)
- [Installation guide](#installation-guide)
- [Using the app](#using-the-app)
- [Keeping it alive (battery settings)](#keeping-it-alive-battery-settings)
- [Troubleshooting](#troubleshooting)
- [Configuration](#configuration)
- [Development](#development)
- [CI and releases](#ci-and-releases)
- [Security](#security)
- [Limitations](#limitations)

## Features

- **One-tap start.** Creates `~/dsh-start.sh` in Termux, launches DSH, waits for it and opens it. No terminal needed after setup.
- **Ubuntu or Termux mode.** Ubuntu (via `proot-distro`) is the default; switch in Settings.
- **Real results, not guesses.** Talks to Termux through the documented `RUN_COMMAND` intent and reports actual
  success or failure. If DSH crashes right after launch, the app says so within seconds instead of timing out.
- **Automatic sign-in.** `dsh web` protects itself with a token; the app reads the token URL from the server log and
  opens it for you. The token is never displayed or logged by the app.
- **Locked-down WebView.** Navigation and sub-resources are limited to `http://127.0.0.1:3080`; file and content
  access, mixed content and remote debugging are disabled. File chooser and back navigation are supported.
- **Desktop view.** Optional desktop user agent with a 1024 px viewport and pinch-zoom for DSH's desktop layout.
- **No accidental reloads.** Pull-to-refresh is disabled, so scrolling inside chats never refreshes the page.
- **Keep-alive service.** Optional foreground service with a persistent notification (Open / Stop), a bounded
  wake lock, a health check every 15 s and bounded automatic recovery (3 attempts).
- **Self-healing on return.** When you come back to the app it restarts a dead server, or reloads the page if the
  server was restarted with a new token.
- **Clean stop.** Stop terminates only the process tree this app started, and disables auto-recovery until you start again.

## How it works

```mermaid
sequenceDiagram
    participant App as Deepseek Harness Mobile
    participant T as Termux (RUN_COMMAND)
    participant S as ~/dsh-start.sh
    participant D as DSH web server
    App->>T: ensure ~/dsh-start.sh exists and is current
    App->>T: dsh-start.sh ubuntu
    T->>S: run
    S->>D: nohup proot-distro login ubuntu -- bash -lc "cd ~/deepseek-harness && exec node ... web"
    S-->>App: "started" (or an error code)
    loop every 2 s, up to 90 s
        App->>D: GET http://127.0.0.1:3080/
    end
    App->>T: read newest token URL from ~/dsh.log
    App->>App: load the token URL in the WebView
```

| Component | Responsibility |
|---|---|
| `MainActivity` | State machine (onboarding, loading, web, errors), WebView, dialogs |
| `TermuxBridge` | `RUN_COMMAND` intents and result receiver |
| `StartupScript` | Generates `dsh-start.sh` (start, duplicate protection, stop, crash detection) |
| `DshKeepAliveService` | Foreground service, wake lock, health checks, recovery |
| `ServerProbe`, `RecoveryPolicy`, `UrlPolicy`, `DesktopMode` | Small, unit-tested helpers |
| `Settings`, `SettingsBottomSheet` | DataStore settings and the Material 3 settings sheet |

## Requirements

| | |
|---|---|
| Phone | Android 8.0 (API 26) or newer, about 3 GB free storage for Ubuntu and DSH |
| Termux | **From F-Droid or GitHub**, not the Google Play build |
| Node.js | 22.19 or newer, or 24+ (required by DeepSeek Harness) |
| DeepSeek Harness | A checkout of [deepseek-ai/deepseek-harness](https://github.com/deepseek-ai/deepseek-harness) in `~/deepseek-harness` with dependencies installed |

## Installation guide

### 1. Install Termux

1. Install **Termux** from [F-Droid](https://f-droid.org/packages/com.termux/) or the
   [Termux GitHub releases](https://github.com/termux/termux-app/releases). The Google Play build is outdated and will not work.
2. Open Termux and update it:
   ```sh
   pkg update && pkg upgrade -y
   ```

### 2. Set up Ubuntu, Node.js and DSH

Run the following in Termux.

```sh
pkg install -y proot-distro
proot-distro install ubuntu
proot-distro login ubuntu
```

You are now inside Ubuntu (the prompt changes to `root@localhost`). Install the tooling:

```sh
apt update && apt upgrade -y
apt install -y curl git ca-certificates build-essential python3

# Node.js 22 LTS (Ubuntu's own nodejs package is too old for DeepSeek Harness)
curl -fsSL https://deb.nodesource.com/setup_22.x | bash -
apt install -y nodejs
node -v          # must print v22.19 or newer (or v24+)

npm install -g pnpm
```

Put DeepSeek Harness in `~/deepseek-harness` and install its dependencies:

```sh
cd ~
git clone https://github.com/deepseek-ai/deepseek-harness.git deepseek-harness
cd deepseek-harness
pnpm install
```

Verify that the web command works (press Ctrl+C after it prints a URL):

```sh
node --import tsx/esm apps/cli/src/bin.ts web --host 127.0.0.1 --port 3080 --no-open
```

Then leave Ubuntu:

```sh
exit
```

### 3. Allow other apps to run Termux commands

This is a one-time Termux setting that an app cannot change for you. Run it in **Termux** (not inside Ubuntu):

```sh
mkdir -p ~/.termux && touch ~/.termux/termux.properties && { grep -qxF 'allow-external-apps=true' ~/.termux/termux.properties || echo 'allow-external-apps=true' >> ~/.termux/termux.properties; }
```

Then **fully close Termux** (pull down its notification and tap **Exit**, or swipe it away from Recents) and open it
again so the setting is loaded. The app also shows this exact command and has a **Copy setup command** button.

### 4. Install and open the app

1. On the phone, open the repository's **Releases** page and download the newest `DSH-Mobile-debug-<build>-<commit>.apk`.
2. Open the file and allow **Install unknown apps** for your browser or file manager when Android asks.
3. Open the app, read the intro, tap **Grant permissions** and allow **Run commands in Termux environment** and notifications.
4. Tap **Continue**. The first start can take up to a minute while Ubuntu boots. When DSH answers, its UI opens automatically.

> **Updating:** later builds install over the old one. If Android says *App not installed*, you are replacing a build
> made before build #12 (those used throwaway signing keys). Uninstall the app once and install again. Termux and
> your DSH data are not affected.

### Termux-only mode (no Ubuntu)

If you prefer to run DSH directly in Termux, install Node.js there (`pkg install nodejs git`), put the checkout in
Termux's `~/deepseek-harness`, run `pnpm install`, and choose **Termux** under Settings, **Run DSH in**, then **Restart DSH**.
Make sure the Node.js version meets the requirement above.

## Using the app

Tap the small gear button on the left edge to open Settings.

| Setting | What it does |
|---|---|
| **Run DSH in** Ubuntu / Termux | Where the server runs. Takes effect after **Restart DSH**. |
| **Keep-alive service** | Foreground service that watches the server and restarts it if it dies. |
| **Desktop view** | Desktop user agent, 1024 px viewport, pinch-to-zoom. Reloads the page when toggled. |
| **Restart DSH** / **Stop DSH** | Restart, or stop and keep it stopped until you tap **Start DSH**. |
| **Battery checklist** | Samsung One UI steps to reduce background kills. |
| **Troubleshooting** | In-app checklist. |

The notification has **Open** and **Stop** actions. Stop also disables automatic recovery.

The generated script can also be used from a Termux shell:

```sh
~/dsh-start.sh            # start in Termux
~/dsh-start.sh ubuntu     # start inside Ubuntu
~/dsh-start.sh stop       # stop the process tree this script started
tail -n 50 ~/dsh.log      # server log
```

## Keeping it alive (battery settings)

Android cannot guarantee uninterrupted background execution; these steps reduce the chance of Termux being killed.

1. Settings, Apps, **Termux**, Battery: **Unrestricted**. Do the same for **DSH Mobile**.
2. Settings, Battery, Background usage limits: turn off *Put unused apps to sleep*, remove both apps from
   *Sleeping apps* and *Deep sleeping apps*, and add them to *Never sleeping apps*.
3. Pull down the Termux notification and tap **Acquire wakelock**.
4. Keep the DSH Mobile notification visible and avoid force-stopping either app.
5. Optional, from a computer with ADB (Android 12+ phantom process killer):
   ```sh
   adb shell "settings put global settings_enable_monitor_phantom_procs false"
   ```
   Some builds also need `adb shell device_config set_sync_disabled_for_tests persistent` and
   `adb shell device_config put activity_manager max_phantom_processes 2147483647`.

## Troubleshooting

Start with the log in Termux: `tail -n 50 ~/dsh.log`

| Symptom | Likely cause and fix |
|---|---|
| **Termux needs one-time setup** | `allow-external-apps` is not active. Run the [setup command](#3-allow-other-apps-to-run-termux-commands), fully close and reopen Termux, grant the permission in the app, tap Retry. |
| **DSH stopped right after it was launched** | The launch command failed immediately. Read `~/dsh.log`. Usual causes: Node.js older than 22.19, `pnpm install` not run, wrong checkout path. |
| **DSH did not start in time** | Ubuntu is slow to boot or the server failed to start. Check the log, run `proot-distro list` (Ubuntu must be installed), then tap Retry. |
| **Ubuntu mode needs proot-distro** | Run `pkg install proot-distro && proot-distro install ubuntu`, or switch to Termux mode. |
| **`dsh web authentication required`** | The page was opened without the server's token. Settings, **Restart DSH**. Do not start a second server by hand; the app reads the token from the log of the server it started. |
| **App not installed** when updating | Signature mismatch with a pre-#12 build. Uninstall once, then install the new APK. |
| Server keeps dying | Termux was killed by Android. Follow the [battery settings](#keeping-it-alive-battery-settings). |
| Port 3080 already in use | Run `~/dsh-start.sh stop` in Termux, then Retry. A server started by hand is not stopped by the app; end it yourself. |

## Configuration

| Item | Where |
|---|---|
| Launch command | `DshConfig.DSH_LAUNCH_COMMAND` in `app/src/main/java/com/dshmobile/app/DshConfig.kt` |
| Host, port, timeouts | `DshConfig.kt` (`127.0.0.1`, `3080`, 90 s start timeout, 15 s health check) |

The default launch command is:

```sh
cd ~/deepseek-harness && exec node --import tsx/esm apps/cli/src/bin.ts web --host 127.0.0.1 --port 3080 --no-open
```

If your checkout lives elsewhere, change that one constant. Rules: no single quotes (the script wraps it in
`bash -lc '...'`), keep `exec` before the final program, keep `--no-open` so DSH does not try to open a browser.
Changing the script template or the command bumps `StartupScript.MARKER` so phones regenerate `~/dsh-start.sh`.

## Development

Requires JDK 17 and the Android SDK (platform 34). On Windows use `gradlew.bat`.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest
./gradlew lintDebug
```

```
.github/workflows/android-ci.yml      build, test, lint, release
app/src/main/java/com/dshmobile/app/  Kotlin sources
app/src/main/res/                     layouts, strings, icons, network security config
app/src/test/java/com/dshmobile/app/  unit tests
```

Stack: Kotlin 1.9, AndroidX, Material Components 1.12, DataStore, `minSdk 26`, `targetSdk 34`, Java 17.

## CI and releases

`.github/workflows/android-ci.yml` runs on every push and pull request to `main` and on manual dispatch
(Actions, Android CI, Run workflow). It validates the Gradle wrapper, builds the debug APK, runs unit tests and lint, and
uploads the APK and the reports as artifacts.

Every successful run from `main` publishes a **GitHub Release** (tag `build-<run>-<commit>`, asset
`DSH-Mobile-debug-<run>-<commit>.apk`). The newest one is marked **Latest**; older builds stay available. Each build gets
`versionCode` equal to the run number.

**Stable signing key.** To let builds update each other, CI signs with a fixed debug key taken from the repository
secrets `DSH_DEBUG_KEYSTORE_B64` (base64 of the keystore, alias `dsh-debug`) and `DSH_DEBUG_KEYSTORE_PASSWORD`.
Without them Gradle generates a throwaway key and every build must be installed after uninstalling the previous one.
These are debug builds for testing; they are not production-signed.

## Security

- DSH is reached only at `127.0.0.1:3080`. Cleartext HTTP is allowed for that single host; everything else is HTTPS-only.
- The WebView blocks navigation and sub-resources to every other origin, disables file and content access and mixed
  content, and has remote debugging off.
- The app never logs page content, prompts, responses or credentials, and does not display Termux command output.
- The server token is written to `~/dsh.log` by `dsh web`, inside Termux's private storage. The app reads it from there.
- `allow-external-apps=true` lets apps holding the Termux `RUN_COMMAND` permission run commands in Termux. Enable it only
  on a phone you control and only grant that permission to apps you trust.
- Stop terminates only the process tree recorded by `dsh-start.sh`; a server you started by hand is left alone.

## Limitations

- Android may still stop Termux or the app in the background despite the keep-alive service and battery settings.
- The foreground service uses type `specialUse`; publishing on Google Play would need a policy declaration. This project targets sideloading.
- The launch command and the `~/deepseek-harness` location are conventions of this project; adjust `DshConfig.kt` if yours differ.
- There is no license file in this repository yet.
