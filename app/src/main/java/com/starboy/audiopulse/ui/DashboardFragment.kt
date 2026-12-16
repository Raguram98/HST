package com.starboy.audiopulse.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.starboy.audiopulse.R
import com.starboy.audiopulse.data.ConnectionType
import com.starboy.audiopulse.data.HeadphoneSession
import com.starboy.audiopulse.databinding.FragmentDashboardBinding
import com.starboy.audiopulse.ui.viewmodels.SessionViewModel
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

/** Fragment that displays listening statistics and device insights. */
class DashboardFragment : Fragment() {

    private val viewModel: SessionViewModel by viewModels()
    private var _binding: FragmentDashboardBinding? = null
    private val binding get() = _binding!!
    private val handler = Handler(Looper.getMainLooper())
    private var latestSessions: List<HeadphoneSession> = emptyList()
    private var hasLoadedSessions = false

    private val updateRunnable = object : Runnable {
        override fun run() {
            if (_binding != null && hasLoadedSessions) {
                updateDashboard(latestSessions)
                handler.postDelayed(this, 1000)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        hasLoadedSessions = false
        latestSessions = emptyList()
        _binding = FragmentDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.settingsButton.root.setOnClickListener {
            SettingsNavigation.open(requireContext())
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.allSessions.collect { sessions ->
                latestSessions = sessions
                hasLoadedSessions = true
                updateDashboard(sessions)

                // Start the one-second refresh only after Room has supplied
                // its initial data, rather than briefly rendering empty stats.
                handler.removeCallbacks(updateRunnable)
                handler.postDelayed(updateRunnable, 1000)
            }
        }
    }

    private fun updateDashboard(sessions: List<HeadphoneSession>) {
        val totalDuration = sessions.sumOf { it.getDurationMs() }
        binding.totalDurationText.text = formatInsightsDuration(totalDuration)
        binding.sessionCountText.text = sessions.size.toString()

        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val todaysSessions = sessions.filter { it.connectedTime >= startOfToday }
        val todayDuration = todaysSessions.sumOf { it.getDurationMs() }
        binding.todayDurationText.text = viewModel.formatDuration(todayDuration)

        updateConnectionStats(sessions)
        updateFavoriteDevice(sessions)
    }

    private fun updateConnectionStats(sessions: List<HeadphoneSession>) {
        val bluetoothSessions = sessions.filter { it.connectionType == ConnectionType.BLUETOOTH }
        val wiredSessions = sessions.filter { it.connectionType == ConnectionType.WIRED }

        binding.bluetoothDurationText.text = formatInsightsDuration(
            bluetoothSessions.sumOf { it.getDurationMs() }
        )
        binding.bluetoothCountText.text = sessionCountLabel(bluetoothSessions.size)

        binding.wiredDurationText.text = formatInsightsDuration(
            wiredSessions.sumOf { it.getDurationMs() }
        )
        binding.wiredCountText.text = sessionCountLabel(wiredSessions.size)
    }

    private fun updateFavoriteDevice(sessions: List<HeadphoneSession>) {
        val favorite = sessions
            .groupBy { it.deviceName }
            .maxByOrNull { (_, deviceSessions) ->
                deviceSessions.sumOf { it.getDurationMs() }
            }

        if (favorite == null) {
            binding.mostUsedDeviceText.text = "N/A"
            binding.favoriteDeviceType.text = "No sessions recorded yet"
            binding.favoriteDeviceIcon.setImageResource(R.drawable.ic_headphones)
            return
        }

        val (deviceName, deviceSessions) = favorite
        val isBluetooth = deviceSessions.first().connectionType == ConnectionType.BLUETOOTH

        binding.mostUsedDeviceText.text = deviceName
        binding.favoriteDeviceType.text =
            "${if (isBluetooth) "Wireless" else "Wired"} · ${sessionCountLabel(deviceSessions.size)}"
        binding.favoriteDeviceIcon.setImageResource(
            if (isBluetooth) R.drawable.ic_headphones else R.drawable.ic_audio_jack
        )
    }

    private fun formatInsightsDuration(durationMs: Long): String {
        val totalSeconds = durationMs / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60

        return String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    }

    private fun sessionCountLabel(count: Int): String =
        "$count session${if (count == 1) "" else "s"}"

    override fun onDestroyView() {
        handler.removeCallbacks(updateRunnable)
        hasLoadedSessions = false
        _binding = null
        super.onDestroyView()
    }
}
