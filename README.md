<div align="center">

<img src="docs/assets/banner.svg" alt="Deepseek Harness Mobile" width="100%">

<br>

**Run [DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness) on your own Android phone.**<br>
One tap starts the server in Termux and opens its web UI in a locked-down, native app.

<br>

[![Android CI](https://github.com/mainnetwallet/Deepseek-Harness-Mobile/actions/workflows/android-ci.yml/badge.svg)](https://github.com/mainnetwallet/Deepseek-Harness-Mobile/actions/workflows/android-ci.yml)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9-7F52FF?logo=kotlin&logoColor=white)
![Material 3](https://img.shields.io/badge/UI-Material%203-6750A4?logo=materialdesign&logoColor=white)
![Termux](https://img.shields.io/badge/runs%20on-Termux-000000?logo=termux&logoColor=white)
![Local only](https://img.shields.io/badge/network-127.0.0.1%20only-2ea44f)

[Quick start](#quick-start) ·
[Features](#features) ·
[Installation guide](#installation-guide) ·
[Using the app](#using-the-app) ·
[Troubleshooting](#troubleshooting) ·
[FAQ](#faq)

</div>

<br>

<table>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/01-welcome.jpg" alt="Welcome and setup screen" width="240"><br><sub><b>Guided first run</b></sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/02-starting.jpg" alt="Starting DSH" width="240"><br><sub><b>Live start-up status</b></sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/03-dsh-running.jpg" alt="DeepSeek Harness running on the phone" width="240"><br><sub><b>DSH running on the phone</b></sub></td>
  </tr>
</table>

> [!NOTE]
> This is an independent community project. It is **not affiliated with or endorsed by DeepSeek AI or the Termux
> project**. The app is labelled **DSH Mobile** on the device (package `com.dshmobile.app`).

## Why this exists

DeepSeek Harness (`dsh`) is a Node.js agent harness with a web UI. Running it on a phone normally means juggling
Termux, a Linux container, a start command, a port and a login token. Deepseek Harness Mobile automates all of that:

| Without the app | With the app |
|---|---|
| Open Termux, log in to Ubuntu, `cd`, run the long command | Tap the app icon |
| Copy the `?token=` URL out of the terminal | Signed in automatically |
| Wonder why it died when you switched apps | Health checks and automatic recovery |
| Remember which process to kill | **Stop** ends exactly what the app started |

## Quick start

Already comfortable with Termux? The whole setup in five steps (details in the [installation guide](#installation-guide)):

```sh
# 1. Termux (from F-Droid): Ubuntu container
pkg update && pkg upgrade -y && pkg install -y proot-distro && proot-distro install ubuntu

# 2. Inside Ubuntu: Node.js 22+, pnpm, DeepSeek Harness
proot-distro login ubuntu
apt update && apt install -y curl git ca-certificates build-essential python3
curl -fsSL https://deb.nodesource.com/setup_22.x | bash - && apt install -y nodejs && npm i -g pnpm
git clone https://github.com/deepseek-ai/deepseek-harness.git ~/deepseek-harness
cd ~/deepseek-harness && pnpm install && exit

# 3. Back in Termux: let apps run Termux commands, then fully close and reopen Termux
mkdir -p ~/.termux && touch ~/.termux/termux.properties && { grep -qxF 'allow-external-apps=true' ~/.termux/termux.properties || echo 'allow-external-apps=true' >> ~/.termux/termux.properties; }
```

4. Download the newest APK from **[Releases](../../releases)** and install it.
5. Open the app, tap **Grant permissions**, then **Continue**.

## Features

<table>
<tr>
<td width="50%" valign="top">

**One-tap start**<br>
Creates and maintains `~/dsh-start.sh`, launches DSH, waits for it and opens it. No terminal after setup.

**Ubuntu or Termux mode**<br>
Ubuntu via `proot-distro` by default; switch in Settings.

**Real results, not guesses**<br>
Uses the documented Termux `RUN_COMMAND` intent and reports actual success or failure. If DSH crashes right after
launch, the app tells you within seconds instead of timing out.

**Automatic sign-in**<br>
`dsh web` protects itself with a token. The app reads the token URL from the server log and opens it for you. The
token is never displayed or logged by the app.

</td>
<td width="50%" valign="top">

**Locked-down WebView**<br>
Navigation and sub-resources are limited to `http://127.0.0.1:3080`. File and content access, mixed content and remote
debugging are off.

**Desktop view**<br>
Optional desktop user agent with a 1024 px viewport and pinch-zoom for DSH's desktop layout.

**No accidental reloads**<br>
Pull-to-refresh is disabled, so scrolling inside a chat never refreshes the page.

**Keep-alive and self-healing**<br>
Optional foreground service with Open / Stop notification, a health check every 15 s, bounded recovery (3 attempts),
and a re-check whenever you return to the app.

</td>
</tr>
</table>

## How it works

```mermaid
flowchart LR
    subgraph Phone
        A["Deepseek Harness Mobile<br/>(Kotlin, Material 3)"] -- "RUN_COMMAND intent" --> T["Termux"]
        T --> S["~/dsh-start.sh"]
        S -- "Ubuntu mode" --> U["proot-distro Ubuntu"]
        S -- "Termux mode" --> X["Termux shell"]
        U --> D["DSH web server<br/>127.0.0.1:3080"]
        X --> D
        A -- "health checks +<br/>token URL" --> D
        A --> W["Locked-down WebView"]
        W --> D
    end
```

<details>
<summary><b>Start-up sequence</b></summary>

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
    Note over S,T: the script stays running while DSH runs, so Termux stays a foreground app
    S-->>App: only if it fails early (exit code); otherwise it keeps running
    loop every 2 s, up to 90 s
        App->>D: GET http://127.0.0.1:3080/
    end
    App->>T: read newest token URL from ~/dsh.log
    App->>App: load the token URL in the WebView
```

</details>

| Component | Responsibility |
|---|---|
| `MainActivity` | State machine (onboarding, loading, web, errors), WebView, dialogs |
| `TermuxBridge` | `RUN_COMMAND` intents and the result receiver |
| `StartupScript` | Generates `dsh-start.sh`: start, duplicate protection, process-tree stop, crash detection |
| `DshKeepAliveService` | Foreground service, bounded wake lock, health checks, recovery |
| `ServerProbe`, `RecoveryPolicy`, `UrlPolicy`, `DesktopMode` | Small, unit-tested helpers |
| `Settings`, `SettingsBottomSheet` | DataStore settings and the Material 3 settings sheet |

## Requirements

| | Needed |
|---|---|
| **Phone** | Android 8.0 (API 26) or newer, about 3 GB free storage for Ubuntu and DSH |
| **Termux** | From [F-Droid](https://f-droid.org/packages/com.termux/) or [GitHub](https://github.com/termux/termux-app/releases). **Not** the Google Play build |
| **Node.js** | 22.19 or newer, or 24+ (required by DeepSeek Harness) |
| **DeepSeek Harness** | A checkout of [deepseek-ai/deepseek-harness](https://github.com/deepseek-ai/deepseek-harness) in `~/deepseek-harness`, dependencies installed |

## Installation guide

### 1. Install Termux

> [!WARNING]
> Do not use the Google Play build of Termux. It is outdated and does not work reliably with this app.

1. Install **Termux** from [F-Droid](https://f-droid.org/packages/com.termux/) or the
   [Termux GitHub releases](https://github.com/termux/termux-app/releases).
2. Open Termux and update it:
   ```sh
   pkg update && pkg upgrade -y
   ```

### 2. Set up Ubuntu, Node.js and DSH

In Termux:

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

Verify that the web command works (press <kbd>Ctrl</kbd>+<kbd>C</kbd> after it prints a URL), then leave Ubuntu:

```sh
node --import tsx/esm apps/cli/src/bin.ts web --host 127.0.0.1 --port 3080 --no-open
exit
```

### 3. Allow other apps to run Termux commands

A one-time Termux setting that an app cannot change for you. Run it in **Termux** (not inside Ubuntu):

```sh
mkdir -p ~/.termux && touch ~/.termux/termux.properties && { grep -qxF 'allow-external-apps=true' ~/.termux/termux.properties || echo 'allow-external-apps=true' >> ~/.termux/termux.properties; }
```

Then **fully close Termux** (pull down its notification and tap **Exit**, or swipe it away from Recents) and open it
again so the setting is loaded. The app shows this exact command and has a **Copy setup command** button.

### 4. Install and open the app

1. On the phone, open **[Releases](../../releases)** and download the newest `DSH-Mobile-debug-<build>-<commit>.apk`.
2. Open the file and allow **Install unknown apps** for your browser or file manager when Android asks.
3. Open the app, read the intro, tap **Grant permissions** and allow **Run commands in Termux environment** and notifications.
4. Tap **Continue**. The first start can take up to a minute while Ubuntu boots. When DSH answers, its UI opens automatically.

> [!TIP]
> **Updating:** later builds install over the old one. If Android says *App not installed*, you are replacing a build
> made before build #12 (those used throwaway signing keys). Uninstall the app once and install again. Termux and your
> DSH data are not affected.

<details>
<summary><b>Termux-only mode (no Ubuntu)</b></summary>

<br>

Install Node.js directly in Termux (`pkg install nodejs git`), put the checkout in Termux's own `~/deepseek-harness`,
run `pnpm install`, then choose **Termux** under Settings, **Run DSH in**, and tap **Restart DSH**. Make sure the Node.js
version meets the requirement above.

</details>

## Using the app

Tap the small gear button on the left edge to open Settings.

| Setting | What it does |
|---|---|
| **Run DSH in** Ubuntu / Termux | Where the server runs. Takes effect after **Restart DSH**. |
| **Keep-alive service** | Foreground service that watches the server and restarts it if it dies. |
| **Desktop view** | Desktop user agent, 1024 px viewport, pinch-to-zoom. Reloads the page when toggled. |
| **Restart DSH** / **Stop DSH** | Restart, or stop and stay stopped until you tap **Start DSH**. |
| **Battery checklist** | Samsung One UI steps that reduce background kills. |
| **Troubleshooting** | In-app checklist. |

The notification offers **Open** and **Stop**. Stop also disables automatic recovery.

The generated script is also usable from a Termux shell:

```sh
~/dsh-start.sh            # start in Termux
~/dsh-start.sh ubuntu     # start inside Ubuntu
~/dsh-start.sh stop       # stop the process tree this script started
tail -n 50 ~/dsh.log      # server log
```

## Keeping it alive

Android cannot guarantee uninterrupted background execution. These steps reduce the chance of Termux being killed.

How DSH Mobile helps: `~/dsh-start.sh` keeps running for as long as the DSH server does, and takes the Termux wake
lock (`termux-wake-lock`) while it runs. Termux stops its own foreground service as soon as it has no task, session
or wake lock, and Android then kills the leftover server, so a start script that exits straight after launching DSH
makes DSH vanish after a while in the background. After updating the app, tap **Restart DSH** once so the server is
started by the new script.

1. Settings, Apps, **Termux**, Battery: **Unrestricted**. Do the same for **DSH Mobile**.
2. Settings, Battery, Background usage limits: turn off *Put unused apps to sleep*, remove both apps from
   *Sleeping apps* and *Deep sleeping apps*, and add them to *Never sleeping apps*.
3. Pull down the Termux notification and tap **Acquire wakelock**.
4. Keep the DSH Mobile notification visible and avoid force-stopping either app.

<details>
<summary><b>Optional: disable the Android 12+ phantom process killer (needs ADB)</b></summary>

<br>

```sh
adb shell "settings put global settings_enable_monitor_phantom_procs false"
```

Some builds also need:

```sh
adb shell device_config set_sync_disabled_for_tests persistent
adb shell device_config put activity_manager max_phantom_processes 2147483647
```

</details>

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
| Server keeps dying | Termux was killed by Android. Follow [Keeping it alive](#keeping-it-alive). |
| Port 3080 already in use | Run `~/dsh-start.sh stop` in Termux, then Retry. A server started by hand is not stopped by the app; end it yourself. |

## FAQ

<details>
<summary><b>Does anything leave my phone?</b></summary>

<br>

The app itself talks only to `127.0.0.1:3080`, and its WebView refuses every other origin. DeepSeek Harness, running
inside Termux, makes whatever network calls you configure in it (for example to a model provider). That is DSH's
behaviour, not this app's.

</details>

<details>
<summary><b>Why Ubuntu instead of plain Termux?</b></summary>

<br>

DeepSeek Harness needs a recent Node.js and a Linux-like environment with a normal toolchain. A `proot-distro` Ubuntu
gives that without root. Termux-only mode exists for setups where Node.js already works in Termux directly.

</details>

<details>
<summary><b>Why not the Play Store version of Termux?</b></summary>

<br>

That build is outdated and does not work reliably with the `RUN_COMMAND` integration this app relies on. Use F-Droid or the GitHub releases.

</details>

<details>
<summary><b>Can I change the port or the DSH location?</b></summary>

<br>

Yes, see [Configuration](#configuration). Host and port are constants in `DshConfig.kt`; changing them also changes the
only origin the WebView is allowed to open.

</details>

<details>
<summary><b>Does it keep running with the screen off?</b></summary>

<br>

With the keep-alive service enabled, the battery settings applied and the Termux wake lock acquired, usually yes.
Android and some manufacturers can still stop background apps, so it is not guaranteed.

</details>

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
`bash -lc '...'`), keep `exec` before the final program, and keep `--no-open` so DSH does not try to open a browser.
Changing the script template or the command bumps `StartupScript.MARKER` so phones regenerate `~/dsh-start.sh`.

## Project structure

```
.
├── .github/workflows/android-ci.yml      build, test, lint, release
├── app/src/main/java/com/dshmobile/app/  Kotlin sources
├── app/src/main/res/                     layouts, strings, icons, network security config
├── app/src/test/java/com/dshmobile/app/  unit tests
└── docs/                                 banner and screenshots used by this README
```

Stack: Kotlin 1.9, AndroidX, Material Components 1.12, DataStore, `minSdk 26`, `targetSdk 34`, Java 17.

## Development

Requires JDK 17 and the Android SDK (platform 34). On Windows use `gradlew.bat`.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest
./gradlew lintDebug
```

## CI and releases

[`android-ci.yml`](.github/workflows/android-ci.yml) runs on every push and pull request to `main` and on manual
dispatch (Actions, Android CI, Run workflow). It validates the Gradle wrapper, builds the debug APK, runs unit tests and
lint, and uploads the APK and the reports as artifacts.

Every successful run from `main` publishes a **GitHub Release** (tag `build-<run>-<commit>`, asset
`DSH-Mobile-debug-<run>-<commit>.apk`). The newest is marked **Latest**; older builds stay available. Each build gets a
`versionCode` equal to the run number.

<details>
<summary><b>Stable signing key</b></summary>

<br>

To let builds update each other, CI signs with a fixed debug key taken from the repository secrets
`DSH_DEBUG_KEYSTORE_B64` (base64 of the keystore, alias `dsh-debug`) and `DSH_DEBUG_KEYSTORE_PASSWORD`. Without them
Gradle generates a throwaway key and every build must be installed after uninstalling the previous one. These are debug
builds for testing; they are not production-signed.

</details>

## Security

| Area | Behaviour |
|---|---|
| **Network** | DSH is reached only at `127.0.0.1:3080`. Cleartext HTTP is allowed for that single host; everything else is HTTPS-only. |
| **WebView** | Blocks navigation and sub-resources to every other origin; file and content access and mixed content are disabled; remote debugging is off. |
| **Privacy** | The app never logs page content, prompts, responses or credentials, and does not display Termux command output. |
| **Token** | `dsh web` writes its token to `~/dsh.log` inside Termux's private storage. The app reads it from there and never shows it. |
| **Termux access** | `allow-external-apps=true` lets apps holding the Termux `RUN_COMMAND` permission run commands in Termux. Enable it only on a phone you control and grant that permission only to apps you trust. |
| **Process control** | Stop terminates only the process tree recorded by `dsh-start.sh`; a server you started by hand is left alone. |

## Limitations

- Android may still stop Termux or the app in the background despite the keep-alive service and battery settings.
- The foreground service uses type `specialUse`; publishing on Google Play would need a policy declaration. This project targets sideloading.
- The launch command and the `~/deepseek-harness` location are conventions of this project; adjust `DshConfig.kt` if yours differ.
- Releases are debug-signed test builds, not production releases.

## Acknowledgements

- [DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness) by DeepSeek AI (MIT licensed), the software this app launches.
- [Termux](https://termux.dev) and [proot-distro](https://github.com/termux/proot-distro), which make a Linux environment on Android possible.

## License

No license has been chosen for this repository yet. Until one is added, all rights are reserved by the author.
DeepSeek Harness and Termux are separate projects under their own licenses.
