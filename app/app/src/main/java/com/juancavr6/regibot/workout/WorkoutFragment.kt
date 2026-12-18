package com.juancavr6.regibot.workout

import com.juancavr6.regibot.R

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import com.juancavr6.regibot.databinding.FragmentWorkoutBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Workout tab: Activity Logger's manual logging of workouts you actually did (Health Connect).
 * Every record is marked as a manual entry; future finish times are refused.
 */
class WorkoutFragment : Fragment() {

    private var _binding: FragmentWorkoutBinding? = null
    private val binding get() = _binding!!
    private lateinit var health: HealthRepository
    private lateinit var presets: PresetStore

    /** When the activity finished. Null means "now", taken at the moment you save. */
    private var finishedAt: ZonedDateTime? = null

    /** Intervals added to the form, in order. Empty means one steady session. */
    private val intervals = mutableListOf<Interval>()

    private val requestPermissions =
        registerForActivityResult(PermissionController.createRequestPermissionResultContract()) {
            refresh()
        }

    /** Asked once when a live session starts, so its progress notification can show. */
    private val requestNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** The logged distance last shown, to refresh the history when a new piece is written. */
    private var shownLiveKm = -1.0

    private val timeFormat =DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withZone(ZoneId.systemDefault())

    private val chipKinds by lazy {
        mapOf(
            R.id.treadmillRunChip to ActivityKind.TREADMILL_RUN,
            R.id.treadmillWalkChip to ActivityKind.TREADMILL_WALK,
            R.id.runChip to ActivityKind.RUN,
            R.id.walkChip to ActivityKind.WALK,
        )
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentWorkoutBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        health = HealthRepository(requireContext())
        presets = PresetStore(requireContext())

        binding.saveButton.setOnClickListener { readForm()?.let { save(it) } }
        binding.savePresetButton.setOnClickListener {
            readForm()?.let {
                presets.add(it)
                showPresets()
            }
        }
        binding.changeTimeButton.setOnClickListener { pickFinishTime() }
        binding.nowButton.setOnClickListener {
            finishedAt = null
            showFinishTime()
        }
        binding.addIntervalButton.setOnClickListener { addInterval() }
        binding.liveButton.setOnClickListener {
            if (LiveSession.load(requireContext()) != null) {
                LiveSessionService.stop(requireContext())
                message(getString(R.string.live_stopped))
                binding.root.postDelayed({ showLive() }, 300)
            } else {
                startLive()
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    showLive()
                    delay(10_000)
                }
            }
        }
        showFinishTime()
        showIntervals()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    /** Checks Health Connect and permissions, then shows the right part of the screen. */
    private fun refresh() {
        if (_binding == null) return
        when (health.sdkStatus()) {
            HealthConnectClient.SDK_UNAVAILABLE -> {
                showStatus(getString(R.string.status_unavailable), button = null)
                return
            }
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                showStatus(getString(R.string.status_update_needed), R.string.open_store) { openStore() }
                return
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            if (health.hasAllPermissions()) {
                showStatus(getString(R.string.status_ready), button = null)
                binding.mainContent.visibility = View.VISIBLE
                showPresets()
                showHistory()
            } else {
                showStatus(getString(R.string.status_need_permission), R.string.connect) {
                    requestPermissions.launch(health.permissions)
                }
            }
        }
    }

    private fun showStatus(text: String, button: Int?, onClick: (() -> Unit)? = null) {
        binding.statusText.text = text
        binding.mainContent.visibility = View.GONE
        binding.connectButton.visibility = if (button == null) View.GONE else View.VISIBLE
        if (button != null) {
            binding.connectButton.setText(button)
            binding.connectButton.setOnClickListener { onClick?.invoke() }
        }
    }

    private fun openStore() {
        val uri = Uri.parse(
            "market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"
        )
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.android.vending"))
        }
    }

    /** Lets you pick the date, then the time, the activity finished. Future times are refused. */
    private fun pickFinishTime() {
        val base = finishedAt ?: ZonedDateTime.now()
        val dateDialog = DatePickerDialog(
            requireContext(),
            { _, year, month, day ->
                TimePickerDialog(
                    requireContext(),
                    { _, hour, minute ->
                        val chosen = ZonedDateTime.of(year, month + 1, day, hour, minute, 0, 0, ZoneId.systemDefault())
                        if (chosen.isAfter(ZonedDateTime.now())) {
                            message(getString(R.string.error_future))
                        } else {
                            finishedAt = chosen
                            showFinishTime()
                        }
                    },
                    base.hour,
                    base.minute,
                    DateFormat.is24HourFormat(requireContext()),
                ).show()
            },
            base.year,
            base.monthValue - 1,
            base.dayOfMonth,
        )
        dateDialog.datePicker.maxDate = System.currentTimeMillis()
        dateDialog.show()
    }

    private fun showFinishTime() {
        binding.finishText.text = finishedAt
            ?.let { getString(R.string.finished_at, timeFormat.format(it)) }
            ?: getString(R.string.finished_now)
    }

    /** Adds the interval typed in the small row under "Intervals". */
    private fun addInterval() {
        val minutes = binding.intervalMinutesInput.text?.toString()?.trim()?.toIntOrNull()
        val speed = binding.intervalSpeedInput.text.decimalOrNull()
        if (minutes == null || minutes !in 1..600 || speed == null || speed < 0.5 || speed > 30.0) {
            message(getString(R.string.error_interval))
            return
        }
        if (intervals.size >= 30) {
            message(getString(R.string.error_too_many_intervals))
            return
        }
        intervals += Interval(minutes, speed)
        binding.intervalMinutesInput.text?.clear()
        binding.intervalSpeedInput.text?.clear()
        showIntervals()
    }

    private fun showIntervals() {
        val list = binding.intervalList
        list.removeAllViews()
        if (intervals.isEmpty()) {
            list.addView(hintText(getString(R.string.no_intervals)))
            return
        }
        intervals.forEachIndexed { index, interval ->
            list.addView(
                row(
                    getString(R.string.interval_row, index + 1, interval.minutes, oneDecimal(interval.speedKmh), twoDecimals(interval.km)),
                    getString(R.string.remove) to {
                        intervals.removeAt(index)
                        showIntervals()
                    },
                )
            )
        }
    }

    /**
     * Reads and checks the form. Returns null and shows a message when something is wrong.
     *
     * Distance, time and average speed fill each other in: any two give the third. With intervals,
     * the time and distance are added up from them unless typed in.
     */
    /** Starts a live session from the activity type and speed above and the live inputs. */
    private fun startLive() {
        val kind = chipKinds[binding.kindGroup.checkedChipId] ?: ActivityKind.TREADMILL_RUN
        val typedSpeed = binding.speedInput.text.decimalOrNull()
        if (!binding.speedInput.text.isNullOrBlank() && (typedSpeed == null || typedSpeed < 0.5 || typedSpeed > 30.0)) {
            message(getString(R.string.error_speed_range))
            return
        }
        val speed = typedSpeed ?: kind.typicalSpeedKmh
        val target = binding.liveTargetInput.text.decimalOrNull()
        if (target == null || target < 0.5 || target > 100.0) {
            message(getString(R.string.error_live_target))
            return
        }
        val piece = binding.livePieceInput.text.decimalOrNull() ?: 3.0
        if (piece < 0.5 || piece > 10.0 || piece > target) {
            message(getString(R.string.error_live_piece))
            return
        }
        LiveSession.begin(requireContext(), kind, speed, target, piece)
        LiveSessionService.start(requireContext())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        message(getString(R.string.live_started))
        showLive()
    }

    /** Shows the live session's progress, or the Start button when none is running. */
    private fun showLive() {
        if (_binding == null) return
        val s = LiveSession.load(requireContext())
        if (s == null) {
            binding.liveStatus.visibility = View.GONE
            binding.liveInputs.visibility = View.VISIBLE
            binding.liveButton.setText(R.string.live_start)
            if (shownLiveKm >= 0) showHistory()
            shownLiveKm = -1.0
            return
        }
        binding.liveStatus.visibility = View.VISIBLE
        binding.liveStatus.text = LiveSessionService.progressText(requireContext(), s)
        binding.liveInputs.visibility = View.GONE
        binding.liveButton.setText(R.string.live_stop)
        if (shownLiveKm >= 0 && s.loggedKm != shownLiveKm) showHistory()
        shownLiveKm = s.loggedKm
    }

    private fun readForm(): Preset? {
        fun fail(text: String): Preset? {
            message(text)
            return null
        }
        val kind = chipKinds[binding.kindGroup.checkedChipId] ?: ActivityKind.TREADMILL_RUN
        val parts = intervals.toList()

        val typedKm = binding.distanceInput.text.decimalOrNull()
        if (!binding.distanceInput.text.isNullOrBlank() && (typedKm == null || typedKm < 0.1 || typedKm > 50.0)) {
            return fail(getString(R.string.error_distance))
        }
        val typedMinutes = binding.minutesInput.text?.toString()?.trim()?.toIntOrNull()
        if (!binding.minutesInput.text.isNullOrBlank() && (typedMinutes == null || typedMinutes !in 1..600)) {
            return fail(getString(R.string.error_minutes))
        }
        val speed = binding.speedInput.text.decimalOrNull()
        if (!binding.speedInput.text.isNullOrBlank() && (speed == null || speed < 0.5 || speed > 30.0)) {
            return fail(getString(R.string.error_speed_range))
        }

        val intervalMinutes = parts.sumOf { it.minutes }
        val intervalKm = parts.sumOf { it.km }

        val minutes = when {
            parts.isNotEmpty() -> {
                if (typedMinutes != null && typedMinutes != intervalMinutes) {
                    return fail(getString(R.string.error_minutes_mismatch, intervalMinutes))
                }
                intervalMinutes
            }
            typedMinutes != null -> typedMinutes
            typedKm != null && speed != null -> (typedKm / speed * 60).roundToInt().coerceAtLeast(1)
            typedKm != null -> (typedKm / kind.typicalSpeedKmh * 60).roundToInt().coerceAtLeast(1)
            else -> return fail(getString(R.string.error_distance))
        }
        if (minutes !in 1..600) return fail(getString(R.string.error_minutes))

        val km = when {
            typedKm != null -> typedKm
            parts.isNotEmpty() -> roundTo2(intervalKm)
            speed != null -> roundTo2(speed * minutes / 60.0)
            else -> return fail(getString(R.string.error_distance))
        }
        if (km < 0.1 || km > 50.0) return fail(getString(R.string.error_distance))
        if (parts.isNotEmpty() && typedKm != null && abs(typedKm - intervalKm) > 0.25 * intervalKm) {
            return fail(getString(R.string.error_distance_mismatch, twoDecimals(intervalKm)))
        }

        val actualSpeed = km / (minutes / 60.0)
        if (actualSpeed > 30.0) return fail(getString(R.string.error_speed))
        if (speed != null && abs(actualSpeed - speed) > 0.2 * speed) {
            return fail(getString(R.string.error_speed_mismatch, oneDecimal(actualSpeed)))
        }

        val typedCalories = binding.caloriesInput.text?.toString()?.trim().orEmpty()
        val calories = if (typedCalories.isEmpty()) null else typedCalories.toIntOrNull()
        if (typedCalories.isNotEmpty() && (calories == null || calories < 1 || calories > 3000)) {
            return fail(getString(R.string.error_calories))
        }
        return Preset(kind, km, minutes, calories, speed, parts)
    }

    private fun save(entry: Preset) {
        val end = finishedAt?.toInstant() ?: Instant.now()
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching {
                health.logActivity(entry, end)
            }.onSuccess {
                message(getString(R.string.saved))
                // Go back to "now" so the same past time isn't reused by accident.
                finishedAt = null
                showFinishTime()
                showHistory()
            }.onFailure {
                if (it is CancellationException) throw it
                if (!isAdded) return@onFailure
                message(getString(R.string.error_generic, it.message ?: it.javaClass.simpleName))
            }
        }
    }

    /** One line such as "Treadmill run · 3.20 km · 30 min · 6.4 km/h avg · 3 intervals · 250 kcal". */
    private fun describe(kind: ActivityKind?, km: Double?, minutes: Long, calories: Double?, intervalCount: Int): String {
        val parts = mutableListOf(kind?.let { getString(it.labelRes) } ?: "Exercise")
        parts += km?.let { "${twoDecimals(it)} km" } ?: "no distance"
        parts += "$minutes min"
        if (km != null && minutes > 0) parts += "${oneDecimal(km / (minutes / 60.0))} km/h avg"
        if (intervalCount > 0) parts += getString(R.string.intervals_count, intervalCount)
        calories?.let { parts += "${it.roundToInt()} kcal" }
        return parts.joinToString(" · ")
    }

    private fun oneDecimal(value: Double) = String.format(Locale.getDefault(), "%.1f", value)

    private fun twoDecimals(value: Double) = String.format(Locale.getDefault(), "%.2f", value)

    private fun roundTo2(value: Double) = (value * 100).roundToInt() / 100.0

    /** Reads a decimal number, accepting a comma as the decimal mark. Null when empty or not a number. */
    private fun CharSequence?.decimalOrNull(): Double? =
        this?.toString()?.trim()?.replace(',', '.')?.takeIf { it.isNotEmpty() }?.toDoubleOrNull()

    private fun showPresets() {
        val list = binding.presetList
        list.removeAllViews()
        val saved = presets.load()
        if (saved.isEmpty()) {
            list.addView(hintText(getString(R.string.no_presets)))
            return
        }
        saved.forEachIndexed { index, preset ->
            list.addView(
                row(
                    "#${index + 1}  " +
                        describe(preset.kind, preset.distanceKm, preset.minutes.toLong(), preset.calories?.toDouble(), preset.intervals.size),
                    getString(R.string.log) to { save(preset) },
                    getString(R.string.delete) to {
                        presets.removeAt(index)
                        showPresets()
                    },
                )
            )
        }
    }

    private fun showHistory() {
        viewLifecycleOwner.lifecycleScope.launch {
            val list = binding.historyList
            val items = runCatching { health.recentActivities() }.getOrElse {
                // Leaving the tab cancels this; the fragment is gone then, so touch nothing.
                if (it is CancellationException) throw it
                if (!isAdded) return@launch
                list.removeAllViews()
                list.addView(hintText(getString(R.string.error_generic, it.message ?: "")))
                return@launch
            }
            list.removeAllViews()
            if (items.isEmpty()) {
                list.addView(hintText(getString(R.string.no_history)))
                return@launch
            }
            items.forEach { item ->
                val minutes = Duration.between(item.start, item.end).toMinutes()
                val label = timeFormat.format(item.end) + "\n" +
                    describe(item.kind, item.distanceKm, minutes, item.calories, item.intervals)
                list.addView(
                    row(label, getString(R.string.delete) to {
                        viewLifecycleOwner.lifecycleScope.launch {
                            runCatching { health.delete(item) }
                                .onSuccess { message(getString(R.string.deleted)) }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    if (isAdded) message(getString(R.string.error_generic, it.message ?: ""))
                                }
                            showHistory()
                        }
                    })
                )
            }
        }
    }

    private fun row(label: String, vararg actions: Pair<String, () -> Unit>): View {
        val pad = (8 * resources.displayMetrics.density).toInt()
        return LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, pad / 2, 0, pad / 2)
            addView(
                TextView(context).apply { text = label },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            actions.forEach { (text, onClick) ->
                addView(MaterialButton(context, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                    this.text = text
                    setOnClickListener { onClick() }
                })
            }
        }
    }

    private fun hintText(text: String) = TextView(requireContext()).apply { this.text = text }

    private fun message(text: String) { _binding?.let { Snackbar.make(it.root, text, Snackbar.LENGTH_LONG).show() } }
}
