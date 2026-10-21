package com.dshmobile.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.dshmobile.app.databinding.SheetSettingsBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class SettingsBottomSheet : BottomSheetDialogFragment() {
    interface Host {
        fun onRestartRequested()
        fun onStopRequested()
        fun onDesktopViewChanged(enabled: Boolean)
        fun onShowBattery()
        fun onShowHelp()
        fun onCopySetupCommand()
        fun onOpenTermux()
    }

    private var binding: SheetSettingsBinding? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = SheetSettingsBinding.inflate(inflater, container, false)
        binding = b
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        val ctx = requireContext().applicationContext
        val repo = SettingsRepository(ctx)
        val host = requireActivity() as Host

        viewLifecycleOwner.lifecycleScope.launch {
            val s = repo.current()
            b.modeToggle.check(if (s.mode == DshMode.UBUNTU) R.id.mode_ubuntu_button else R.id.mode_termux_button)
            b.keepAliveSwitch.isChecked = s.keepAlive
            b.desktopViewSwitch.isChecked = s.desktopView

            b.modeToggle.addOnButtonCheckedListener { _, id, checked ->
                if (!checked) return@addOnButtonCheckedListener
                val mode = if (id == R.id.mode_ubuntu_button) DshMode.UBUNTU else DshMode.TERMUX
                viewLifecycleOwner.lifecycleScope.launch { repo.setMode(mode) }
                Toast.makeText(ctx, R.string.mode_saved_hint, Toast.LENGTH_LONG).show()
            }
            b.desktopViewSwitch.setOnCheckedChangeListener { _, checked ->
                viewLifecycleOwner.lifecycleScope.launch {
                    repo.setDesktopView(checked)
                    host.onDesktopViewChanged(checked)
                }
            }
            b.keepAliveSwitch.setOnCheckedChangeListener { _, checked ->
                viewLifecycleOwner.lifecycleScope.launch { repo.setKeepAlive(checked) }
                if (checked) DshKeepAliveService.start(ctx) else DshKeepAliveService.stop(ctx)
            }
        }

        b.restartButton.setOnClickListener { dismiss(); host.onRestartRequested() }
        b.stopButton.setOnClickListener { dismiss(); host.onStopRequested() }
        b.batteryButton.setOnClickListener { dismiss(); host.onShowBattery() }
        b.helpSheetButton.setOnClickListener { dismiss(); host.onShowHelp() }
        b.copyCommandSheetButton.setOnClickListener { host.onCopySetupCommand() }
        b.openTermuxSheetButton.setOnClickListener { host.onOpenTermux() }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}
