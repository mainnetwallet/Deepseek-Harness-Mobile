package com.dshmobile.app

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.Manifest
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.dshmobile.app.databinding.ActivityMainBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

class MainActivity : AppCompatActivity(), SettingsBottomSheet.Host {
    private lateinit var binding: ActivityMainBinding
    private lateinit var repo: SettingsRepository
    private lateinit var bridge: TermuxBridge
    private var startJob: Job? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            // Once Run-commands is granted, carry on by itself instead of waiting for a manual Retry.
            if (grants[TermuxBridge.PERMISSION_RUN_COMMAND] == true) {
                lifecycleScope.launch { if (repo.current().onboarded) beginStart() }
            }
        }

    private val fileChooser =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
            fileCallback = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        repo = SettingsRepository(applicationContext)
        bridge = TermuxBridge(applicationContext)

        setupWebView()
        setupButtons()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.swipe.visibility == View.VISIBLE && binding.webView.canGoBack()) {
                    binding.webView.goBack()
                } else {
                    finish()
                }
            }
        })

        binding.onboardingCommand.text = DshConfig.EXTERNAL_APPS_COMMAND
        lifecycleScope.launch {
            if (repo.current().onboarded) beginStart() else showOnboarding()
        }
    }

    // ---------------------------------------------------------------- UI setup

    private fun setupButtons() {
        binding.grantButton.setOnClickListener {
            val perms = mutableListOf(TermuxBridge.PERMISSION_RUN_COMMAND)
            if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
            permissionLauncher.launch(perms.toTypedArray())
        }
        binding.onboardingCopyButton.setOnClickListener { copySetupCommand() }
        binding.continueButton.setOnClickListener {
            lifecycleScope.launch {
                repo.setOnboarded(true)
                beginStart()
            }
        }
        binding.retryButton.setOnClickListener { beginStart() }
        binding.copyCommandButton.setOnClickListener { copySetupCommand() }
        binding.openTermuxButton.setOnClickListener { openTermux() }
        binding.helpButton.setOnClickListener { onShowHelp() }
        binding.settingsFab.setOnClickListener {
            SettingsBottomSheet().show(supportFragmentManager, "settings")
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val web = binding.webView
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            setGeolocationEnabled(false)
        }
        WebView.setWebContentsDebuggingEnabled(false)

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val allowed = UrlPolicy.isAllowedNavigation(request.url.toString())
                if (!allowed) {
                    Toast.makeText(this@MainActivity, R.string.blocked_external, Toast.LENGTH_SHORT).show()
                }
                return !allowed
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (UrlPolicy.isAllowedResource(request.url.toString())) return null
                return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }

            override fun onPageFinished(view: WebView, url: String?) {
                binding.swipe.isRefreshing = false
                if (desktopView) view.evaluateJavascript(DesktopMode.FORCE_VIEWPORT_JS, null)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    binding.swipe.isRefreshing = false
                    render(
                        title = getString(R.string.state_lost_title),
                        detail = getString(R.string.state_lost_detail),
                        retryLabel = getString(R.string.action_retry),
                        showHelp = true,
                    )
                }
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams,
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = filePathCallback
                return try {
                    fileChooser.launch(fileChooserParams.createIntent())
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback?.onReceiveValue(null)
                    fileCallback = null
                    false
                }
            }
        }

        // Pull-to-refresh is off: scrolling inside DSH (chat, panels) must never reload the page.
        binding.swipe.isEnabled = false
    }

    // ---------------------------------------------------------------- states

    private fun showOnboarding() {
        binding.onboardingGroup.visibility = View.VISIBLE
        binding.loadingGroup.visibility = View.GONE
        binding.swipe.visibility = View.GONE
        binding.settingsFab.visibility = View.GONE
    }

    private fun showWeb() {
        binding.onboardingGroup.visibility = View.GONE
        binding.loadingGroup.visibility = View.GONE
        binding.swipe.visibility = View.VISIBLE
        binding.settingsFab.visibility = View.VISIBLE
    }

    private fun render(
        title: String,
        detail: String?,
        progress: Boolean = false,
        retryLabel: String? = null,
        command: String? = null,
        termuxButtons: Boolean = false,
        showHelp: Boolean = false,
    ) {
        binding.onboardingGroup.visibility = View.GONE
        binding.swipe.visibility = View.GONE
        binding.loadingGroup.visibility = View.VISIBLE
        binding.settingsFab.visibility = View.VISIBLE
        binding.loadingProgress.visibility = if (progress) View.VISIBLE else View.GONE
        binding.loadingTitle.text = title
        binding.loadingDetail.text = detail.orEmpty()
        binding.loadingDetail.visibility = if (detail.isNullOrEmpty()) View.GONE else View.VISIBLE
        binding.retryButton.visibility = if (retryLabel != null) View.VISIBLE else View.GONE
        binding.retryButton.text = retryLabel.orEmpty()
        binding.loadingCommand.visibility = if (command != null) View.VISIBLE else View.GONE
        binding.loadingCommand.text = command.orEmpty()
        binding.copyCommandButton.visibility = if (termuxButtons) View.VISIBLE else View.GONE
        binding.openTermuxButton.visibility = if (termuxButtons) View.VISIBLE else View.GONE
        binding.helpButton.visibility = if (showHelp || termuxButtons) View.VISIBLE else View.GONE
    }

    // ---------------------------------------------------------------- start flow

    private fun beginStart() {
        startJob?.cancel()
        startJob = lifecycleScope.launch {
            repo.setUserStopped(false)
            render(getString(R.string.state_checking_title), getString(R.string.state_checking_detail), progress = true)

            if (ServerProbe.isUpAsync()) {
                onServerReady()
                return@launch
            }
            if (!bridge.isInstalled()) {
                render(getString(R.string.state_no_termux_title), getString(R.string.state_no_termux_detail),
                    retryLabel = getString(R.string.action_retry), showHelp = true)
                return@launch
            }
            if (!bridge.hasRunCommandPermission()) {
                showTermuxFailure(TermuxResult.Reason.PERMISSION_DENIED)
                return@launch
            }

            render(getString(R.string.state_script_title), getString(R.string.state_script_detail), progress = true)
            val ensure = bridge.ensureScript()
            if (ensure is TermuxResult.Failed) {
                showTermuxFailure(ensure.reason)
                return@launch
            }
            if (ensure is TermuxResult.Finished && ensure.exitCode != 0) {
                showCommandError(getString(R.string.err_script_creation))
                return@launch
            }

            val mode = repo.current().mode
            // The start script keeps running while the server does, so it is launched and then watched, not awaited.
            var launchResult: TermuxResult? = null
            bridge.launchDsh(mode) { launchResult = it }

            val deadline = SystemClock.elapsedRealtime() + DshConfig.LOAD_TIMEOUT_MS
            while (isActive && SystemClock.elapsedRealtime() < deadline) {
                if (ServerProbe.isUpAsync()) {
                    onServerReady()
                    return@launch
                }
                val ended = launchResult
                if (ended is TermuxResult.Failed) {
                    showTermuxFailure(ended.reason)
                    return@launch
                }
                if (ended is TermuxResult.Finished && ended.exitCode != 0) {
                    showCommandError(
                        when (ended.exitCode) {
                            3 -> getString(R.string.err_no_proot)
                            4 -> getString(R.string.err_dsh_exited)
                            else -> getString(R.string.err_start_failed, ended.exitCode)
                        },
                    )
                    return@launch
                }
                val left = ((deadline - SystemClock.elapsedRealtime()) / 1000).coerceAtLeast(0)
                render(
                    getString(R.string.state_waiting_title),
                    getString(R.string.state_waiting_detail, mode.id, left),
                    progress = true,
                )
                delay(DshConfig.POLL_INTERVAL_MS)
            }
            if (isActive) {
                render(getString(R.string.state_timeout_title), getString(R.string.state_timeout_detail),
                    retryLabel = getString(R.string.action_retry), showHelp = true)
            }
        }
    }

    private var desktopView = false
    private var lastAuthUrl: String? = null
    private var lastRevalidate = 0L
    private var defaultUserAgent: String? = null

    /** Switches the WebView between mobile and desktop rendering. Reload separately when needed. */
    private fun applyDesktopView(enabled: Boolean) {
        val s = binding.webView.settings
        val base = defaultUserAgent ?: s.userAgentString.also { defaultUserAgent = it }
        desktopView = enabled
        s.userAgentString = if (enabled) DesktopMode.userAgent(base) else base
        s.useWideViewPort = enabled
        s.loadWithOverviewMode = enabled
        s.setSupportZoom(enabled)
        s.builtInZoomControls = enabled
        s.displayZoomControls = false
    }

    override fun onDesktopViewChanged(enabled: Boolean) {
        applyDesktopView(enabled)
        if (binding.swipe.visibility == View.VISIBLE) binding.webView.reload()
    }

    private suspend fun onServerReady() {
        applyDesktopView(repo.current().desktopView)
        val current = binding.webView.url
        // DSH web needs the token from the URL it printed; fall back to the plain URL if none is found.
        val authUrl = if (bridge.isInstalled() && bridge.hasRunCommandPermission()) bridge.readAuthUrl() else null
        if (authUrl != null) {
            lastAuthUrl = authUrl
            binding.webView.loadUrl(authUrl)
        } else if (current == null || !UrlPolicy.isAllowedNavigation(current) || current == "about:blank") {
            binding.webView.loadUrl(DshConfig.URL)
        } else {
            binding.webView.reload()
        }
        showWeb()
        if (repo.current().keepAlive) {
            try {
                DshKeepAliveService.start(this)
            } catch (e: Exception) {
                Toast.makeText(this, R.string.service_start_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Command output is deliberately not shown or logged; only a fixed, safe explanation is displayed. */
    private fun showTermuxFailure(reason: TermuxResult.Reason) {
        val detail = when (reason) {
            TermuxResult.Reason.PERMISSION_DENIED -> getString(R.string.err_permission_detail)
            TermuxResult.Reason.NOT_ALLOWED_BY_TERMUX, TermuxResult.Reason.NO_RESULT ->
                getString(R.string.err_external_detail)
            TermuxResult.Reason.NOT_INSTALLED -> getString(R.string.state_no_termux_detail)
            TermuxResult.Reason.ERROR -> getString(R.string.err_generic_detail)
        }
        render(
            title = getString(R.string.err_termux_title),
            detail = detail,
            retryLabel = getString(R.string.action_retry),
            command = DshConfig.EXTERNAL_APPS_COMMAND,
            termuxButtons = true,
        )
        if (reason == TermuxResult.Reason.PERMISSION_DENIED) {
            permissionLauncher.launch(arrayOf(TermuxBridge.PERMISSION_RUN_COMMAND))
        }
    }

    private fun showCommandError(detail: String) {
        render(getString(R.string.err_command_title), detail,
            retryLabel = getString(R.string.action_retry), showHelp = true)
    }

    // ---------------------------------------------------------------- Host actions

    override fun onRestartRequested() {
        startJob?.cancel()
        lifecycleScope.launch {
            render(getString(R.string.state_restarting_title), null, progress = true)
            bridge.stopDsh()
            delay(1_500)
            beginStart()
        }
    }

    override fun onStopRequested() {
        startJob?.cancel()
        lifecycleScope.launch {
            repo.setUserStopped(true)
            DshKeepAliveService.stop(applicationContext)
            binding.webView.loadUrl("about:blank")
            render(getString(R.string.state_stopping_title), null, progress = true)
            bridge.stopDsh()
            showStopped()
        }
    }

    private fun showStopped() {
        render(getString(R.string.state_stopped_title), getString(R.string.state_stopped_detail),
            retryLabel = getString(R.string.action_start))
    }

    override fun onShowBattery() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.battery_title)
            .setMessage(R.string.battery_body)
            .setPositiveButton(R.string.battery_open_settings) { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (e: ActivityNotFoundException) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
            .setNeutralButton(R.string.battery_open_app_info) { _, _ ->
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
                )
            }
            .setNegativeButton(R.string.action_close, null)
            .show()
    }

    override fun onShowHelp() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.help_title)
            .setMessage(R.string.help_body)
            .setPositiveButton(R.string.action_close, null)
            .show()
    }

    override fun onCopySetupCommand() = copySetupCommand()

    override fun onOpenTermux() = openTermux()

    private fun copySetupCommand() {
        val cm = getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("Termux setup", DshConfig.EXTERNAL_APPS_COMMAND))
        Toast.makeText(this, R.string.command_copied, Toast.LENGTH_SHORT).show()
    }

    private fun openTermux() {
        val intent = packageManager.getLaunchIntentForPackage(DshConfig.TERMUX_PACKAGE)
        if (intent != null) startActivity(intent) else Toast.makeText(this, R.string.state_no_termux_title, Toast.LENGTH_LONG).show()
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onResume() {
        super.onResume()
        binding.webView.onResume()
        revalidateServer()
    }

    /**
     * Coming back to the app: if the server died while we were away, start it again; if it was restarted
     * (new token), load the new tokenised URL so the page does not stay on a dead session. Throttled.
     */
    private fun revalidateServer() {
        if (binding.swipe.visibility != View.VISIBLE) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastRevalidate < REVALIDATE_INTERVAL_MS) return
        lastRevalidate = now
        lifecycleScope.launch {
            if (repo.current().userStopped) {
                // Stopped from the notification while the page was open: do not leave a dead page on screen.
                binding.webView.loadUrl("about:blank")
                showStopped()
                return@launch
            }
            if (!ServerProbe.isUpConfirmedAsync()) {
                beginStart()
                return@launch
            }
            if (bridge.isInstalled() && bridge.hasRunCommandPermission()) {
                val url = bridge.readAuthUrl()
                if (url != null && url != lastAuthUrl) {
                    lastAuthUrl = url
                    binding.webView.loadUrl(url)
                }
            }
        }
    }

    override fun onPause() {
        binding.webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        startJob?.cancel()
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        (binding.webView.parent as? android.view.ViewGroup)?.removeView(binding.webView)
        binding.webView.destroy()
        super.onDestroy()
    }

    private companion object {
        const val REVALIDATE_INTERVAL_MS = 20_000L
    }
}
