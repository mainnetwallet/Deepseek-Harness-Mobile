package com.dshmobile.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class StartupScriptTest {
    private val script = StartupScript.script()

    @Test fun scriptHasShebangAndMarker() {
        assertTrue(script.startsWith("#!/data/data/com.termux/files/usr/bin/bash\n"))
        assertTrue(script.contains(StartupScript.MARKER))
    }

    @Test fun scriptUsesLfAndNoPlaceholders() {
        assertFalse(script.contains("\r"))
        assertFalse(script.contains("§"))
    }

    @Test fun scriptChecksEndpointBeforeLaunching() {
        val check = script.indexOf("if is_up; then")
        val launch = script.indexOf("nohup")
        assertTrue(check in 0 until launch)
    }

    @Test fun scriptSupportsUbuntuAndTermuxModes() {
        assertTrue(script.contains("proot-distro login ubuntu"))
        assertTrue(script.contains("termux|ubuntu"))
        assertTrue(script.contains("MODE=\"\$" + "{1:-termux}\""))
    }

    @Test fun scriptTreatsZombiesAsDeadAndStaleLockDoesNotBlockRetry() {
        // A killed server can linger as a zombie; it must not count as "our process is alive".
        assertTrue(script.contains("!= \"Z\""))
        // A leftover lock only blocks a start while the pid file is missing or our process is alive.
        assertTrue(script.contains("[ ! -r \"\$PIDFILE\" ] && [ \"\$age\" -lt 10 ]"))
    }

    @Test fun scriptOnlyStopsItsOwnProcess() {
        assertTrue(script.contains("pid_is_ours"))
        assertFalse(script.contains("killall"))
        assertFalse(script.contains("pkill -f"))
    }

    @Test fun scriptListensOnlyOnLoopback() {
        assertTrue(script.contains("HOST=\"127.0.0.1\""))
        assertFalse(script.contains("0.0.0.0"))
    }

    @Test fun stopKillsTheWholeProcessTree() {
        assertTrue(script.contains("kill_tree()"))
        assertTrue(script.contains("pgrep -P"))
    }

    @Test fun crashedStartDoesNotBlockRetry() {
        // A lock only blocks while the process we started is alive (or is under 10 s old).
        assertTrue(script.contains("pid_is_ours; }; then"))
        assertTrue(script.contains("exit 4"))
        assertTrue(script.contains("kill -0 \"\$DPID\""))
    }

    @Test fun logIsBoundedAndAuthUrlReadFromWholeLog() {
        assertTrue(script.contains("5242880"))
        assertFalse(StartupScript.readAuthUrlCommand().contains("tail -c"))
        assertTrue(StartupScript.readAuthUrlCommand().contains("dsh.log"))
    }

    @Test fun launchCommandRunsFromTheHarnessWithoutOpeningABrowser() {
        assertTrue(DshConfig.DSH_LAUNCH_COMMAND.contains("--no-open"))
        assertTrue(DshConfig.DSH_LAUNCH_COMMAND.contains("exec "))
        assertTrue(DshConfig.DSH_LAUNCH_COMMAND.contains("--host ${DshConfig.HOST} --port ${DshConfig.PORT}"))
    }

    @Test fun launchCommandHasNoSingleQuote() {
        assertFalse(DshConfig.DSH_LAUNCH_COMMAND.contains('\''))
    }

    @Test fun ensureCommandRoundTripsScriptThroughBase64() {
        val cmd = StartupScript.ensureCommand()
        val start = cmd.indexOf("printf %s '") + "printf %s '".length
        val end = cmd.indexOf("'", start)
        val decoded = String(Base64.getDecoder().decode(cmd.substring(start, end)), Charsets.UTF_8)
        assertEquals(script, decoded)
        assertTrue(cmd.contains("chmod 700"))
        assertTrue(cmd.contains("echo present"))
        assertTrue(cmd.contains("echo created"))
    }

    @Test fun startArgsMatchMode() {
        assertEquals(listOf(DshConfig.SCRIPT_PATH, "ubuntu"), StartupScript.startArgs(DshMode.UBUNTU))
        assertEquals(listOf(DshConfig.SCRIPT_PATH), StartupScript.startArgs(DshMode.TERMUX))
        assertEquals(listOf(DshConfig.SCRIPT_PATH, "stop"), StartupScript.stopArgs())
    }
}
