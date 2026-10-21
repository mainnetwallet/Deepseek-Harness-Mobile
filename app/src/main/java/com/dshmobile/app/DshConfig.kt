package com.dshmobile.app

/** Central constants. DSH is only ever reached on the loopback interface. */
object DshConfig {
    const val HOST = "127.0.0.1"
    const val PORT = 3080
    const val URL = "http://127.0.0.1:3080/"

    const val LOAD_TIMEOUT_MS = 90_000L
    const val POLL_INTERVAL_MS = 2_000L
    const val SERVICE_CHECK_INTERVAL_MS = 15_000L
    const val TERMUX_RESULT_TIMEOUT_MS = 15_000L

    const val TERMUX_PACKAGE = "com.termux"
    const val TERMUX_HOME = "/data/data/com.termux/files/home"
    const val TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash"
    const val SCRIPT_PATH = "$TERMUX_HOME/dsh-start.sh"
    const val LOG_FILE = "~/dsh.log"

    /**
     * Command that launches the DSH server (inside Termux or Ubuntu).
     * DSH runs from ~/deepseek-harness (no global `dsh` binary); --no-open stops it opening a browser.
     * The command itself must contain `exec` before the final program (it is not added by the script).
     * Change this single line if your DSH start command differs. It must not contain
     * single quotes (the generated script wraps it in bash -lc '...').
     */
    const val DSH_LAUNCH_COMMAND =
        "cd ~/deepseek-harness && exec node --import tsx/esm apps/cli/src/bin.ts web --host 127.0.0.1 --port 3080 --no-open"

    /** Exact, safe one-time setup command shown to the user (never run by the app). */
    const val EXTERNAL_APPS_COMMAND =
        "mkdir -p ~/.termux && touch ~/.termux/termux.properties && " +
            "{ grep -qxF 'allow-external-apps=true' ~/.termux/termux.properties || " +
            "echo 'allow-external-apps=true' >> ~/.termux/termux.properties; }"
}
