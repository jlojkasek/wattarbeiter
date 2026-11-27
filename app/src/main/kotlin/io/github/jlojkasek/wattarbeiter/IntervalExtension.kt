package io.github.jlojkasek.wattarbeiter

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.extension.KarooExtension
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.ActiveRideProfile
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.MarkLap
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.PerformHardwareAction
import io.hammerhead.karooext.models.PlayBeepPattern
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.UserProfile
import io.hammerhead.karooext.models.ViewConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private const val EXTENSION_ID = "rideintervals"
private const val FIELD_ID = "intervals"
private const val FREE_RECOVERY = "free_recovery"
private const val EARLY_RECOVERY = "early_recovery"
private const val REPEAT_LAST = "repeat_last"
private const val CHOOSE_INTERVAL = "choose_interval"
private const val END_RECOVERY = "end_recovery"
private const val PREVIOUS_PAGE = "previous_page"
private const val CONNECT_TRAINER = "connect_trainer"
private const val DISCONNECT_TRAINER = "disconnect_trainer"
private const val TAP_GENERATION = "tap_generation"
private const val END = "end"
private const val CANCEL_COUNTDOWN = "cancel_countdown"

class FieldActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!intent.hasExtra(TAP_GENERATION)) return
        intent.action?.let { handleAction?.invoke(it, intent.getIntExtra(TAP_GENERATION, 0)) }
    }

    internal companion object {
        var handleAction: ((String, Int) -> Unit)? = null
    }
}

class IntervalExtension : KarooExtension(EXTENSION_ID, BuildConfig.VERSION_NAME) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var karoo: KarooSystemService
    private lateinit var preferences: IntervalPreferences
    private lateinit var trainer: FtmsTrainer

    private var ride: RideState = RideState.Idle
    private var indoor = false
    private var trainerAddressInUse: String? = null
    private var ftp: Int? = null
    private var watts: Int? = null
    private var rawPower: TimedReading? = null
    private var currentCadence: TimedReading? = null
    private var currentHeartRate: TimedReading? = null
    private val phaseAverage = PhasePowerAverage()
    private var choosingDuringRecovery = false
    private val tapGuard = FieldTapGuard()
    private val viewRevision = MutableStateFlow(0)

    private val engine = IntervalEngine(
        markLap = {
            if (ride == RideState.Recording && preferences.markLaps) karoo.dispatch(MarkLap)
        },
        signalPhaseChange = {
            tapGuard.invalidate()
            karoo.dispatch(PlayBeepPattern(listOf(PlayBeepPattern.Tone(frequency = 1600, durationMs = 220))))
            viewRevision.value++
        },
    )
    private val handleAction = ::onFieldAction

    override val types = listOf(object : DataTypeImpl(EXTENSION_ID, FIELD_ID) {
        override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
            val viewJob = scope.launch {
                emitter.onNext(UpdateGraphicConfig(showHeader = false))
                var locale = systemUiLocale()
                var displayContext = context.withUiLocale(locale)
                if (config.gridSize.first < 55 || config.gridSize.second < 50) {
                    emitter.updateView(RemoteViews(context.packageName, R.layout.field_small).apply {
                        setTextViewText(R.id.full_page_hint, displayContext.getString(R.string.full_page_hint))
                    })
                    return@launch
                }
                if (config.preview) {
                    emitter.updateView(menu(displayContext, preview = true))
                    return@launch
                }
                viewRevision.collectLatest {
                    do {
                        val currentLocale = systemUiLocale()
                        if (locale != currentLocale) {
                            locale = currentLocale
                            displayContext = context.withUiLocale(locale)
                        }
                        val countdown = engine.countdown
                        val run = engine.run
                        val now = SystemClock.elapsedRealtime()
                        emitter.updateView(when {
                            countdown != null -> countdownView(displayContext, countdown.preset, now)
                            run == null || choosingDuringRecovery -> menu(displayContext)
                            else -> active(displayContext, run)
                        })
                        val remaining = countdown?.deadline?.minus(now)
                        val refreshDelay = if (ride == RideState.Recording && remaining != null && remaining > 0) {
                            (remaining - 1) % 1000 + 1
                        } else 1000
                        delay(refreshDelay)
                    } while (isActive)
                }
            }
            emitter.setCancellable { viewJob.cancel() }
        }
    })

    override fun onCreate() {
        super.onCreate()
        preferences = IntervalPreferences(this)
        trainer = FtmsTrainer(this)
        FieldActionReceiver.handleAction = handleAction
        karoo = KarooSystemService(this)
        karoo.connect { connected ->
            if (!connected) scope.launch {
                watts = null
                rawPower = null
                currentCadence = null
                currentHeartRate = null
                ftp = null
                indoor = false
                trainer.disconnect()
                if (ride == RideState.Recording) {
                    tapGuard.invalidate()
                    engine.pause(SystemClock.elapsedRealtime())
                    ride = RideState.Paused(auto = false)
                    viewRevision.value++
                }
            }
        }
        karoo.addConsumer<RideState> { state -> scope.launch {
            val now = SystemClock.elapsedRealtime()
            if (ride != state) tapGuard.invalidate()
            ride = state
            if (state != RideState.Recording) {
                rawPower = null
                currentCadence = null
                currentHeartRate = null
            }
            when (state) {
                RideState.Idle -> {
                    engine.reset()
                    watts = null
                    choosingDuringRecovery = false
                }
                RideState.Recording -> engine.resume(now)
                is RideState.Paused -> engine.pause(now)
            }
            refreshTrainer()
            viewRevision.value++
        } }
        karoo.addConsumer<ActiveRideProfile> { event -> scope.launch {
            indoor = event.profile.indoor
            refreshTrainer()
        } }
        karoo.addConsumer<UserProfile> { profile -> scope.launch {
            ftp = profile.ftp.takeIf { it > 0 }
            refreshTrainer()
        } }
        observeReading(DataType.Type.SMOOTHED_3S_AVERAGE_POWER, DataType.Field.SMOOTHED_3S_AVERAGE_POWER) {
            watts = it?.value
        }
        observeReading(DataType.Type.POWER, DataType.Field.POWER) {
            if (ride == RideState.Recording) rawPower = it
        }
        observeReading(DataType.Type.CADENCE, DataType.Field.CADENCE) {
            if (ride == RideState.Recording) currentCadence = it
        }
        observeReading(DataType.Type.HEART_RATE, DataType.Field.HEART_RATE) {
            if (ride == RideState.Recording) currentHeartRate = it?.takeIf { sample -> sample.value > 0 }
        }
        scope.launch {
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                if (ride == RideState.Recording) {
                    engine.advance(now)
                    val sample = if (indoor && preferences.trainerBeta) trainer.latestPower(now) else null
                    phaseAverage.update(engine.run, sample ?: rawPower?.takeIf { it.freshAt(now) })
                } else {
                    phaseAverage.update(engine.run, null)
                }
                if (trainer.connected) refreshTrainer()
                delay(100)
            }
        }
    }

    private fun observeReading(type: String, field: String, update: (TimedReading?) -> Unit) {
        karoo.addConsumer<OnStreamState>(OnStreamState.StartStreaming(type)) { event ->
            scope.launch {
                val point = (event.state as? StreamState.Streaming)?.dataPoint
                val value = point?.values?.get(field) ?: point?.singleValue
                update(value?.takeIf { it.isFinite() && it >= 0 }?.let {
                    TimedReading(it.roundToInt(), SystemClock.elapsedRealtime())
                })
            }
        }
    }

    override fun onDestroy() {
        if (FieldActionReceiver.handleAction === handleAction) FieldActionReceiver.handleAction = null
        scope.cancel()
        trainer.disconnect()
        karoo.disconnect()
        super.onDestroy()
    }

    private fun onFieldAction(action: String, renderedGeneration: Int) {
        val now = SystemClock.elapsedRealtime()
        if (!tapGuard.accept(renderedGeneration, now)) return
        if (engine.countdown != null) {
            if (action == CANCEL_COUNTDOWN) {
                engine.cancelCountdown()
                viewRevision.value++
            }
            return
        }
        if (action == PREVIOUS_PAGE) {
            if (choosingDuringRecovery) choosingDuringRecovery = false
            else if (engine.run == null) karoo.dispatch(PerformHardwareAction.TopLeftPress)
            return
        }
        if (ride != RideState.Recording) return
        if (action == DISCONNECT_TRAINER) {
            trainer.disconnect()
            return
        }
        if (action == CONNECT_TRAINER) {
            if (!trainer.connected && indoor && preferences.trainerBeta) {
                preferences.trainerAddress?.let {
                    trainerAddressInUse = it
                    trainer.connect(it)
                    refreshTrainer()
                }
            }
            return
        }
        val run = engine.run
        val recovery = run?.phase?.kind == PhaseKind.RECOVERY
        when {
            action == CHOOSE_INTERVAL && recovery -> choosingDuringRecovery = true
            action == END_RECOVERY && recovery && choosingDuringRecovery -> {
                engine.stop()
                choosingDuringRecovery = false
            }
            action == END && run != null && !recovery -> engine.stop()
            action == EARLY_RECOVERY && run != null && !recovery -> engine.recover(null, now)
            action == FREE_RECOVERY && run == null -> engine.recover(engine.lastPreset?.let(preferences::get), now)
            action == REPEAT_LAST && recovery && !choosingDuringRecovery -> engine.lastPreset?.let {
                engine.repeatLast(preferences.get(it), now, preferences.workCountdownSeconds)
            }
            run == null || (recovery && choosingDuringRecovery) -> Preset.entries.firstOrNull { it.name == action }?.let {
                engine.start(it, preferences.get(it), now, preferences.workCountdownSeconds)
                choosingDuringRecovery = false
            }
        }
        if (engine.countdown != null) viewRevision.value++
        refreshTrainer()
    }

    private fun refreshTrainer() {
        if (!trainer.connected) return
        if (!indoor || ride != RideState.Recording || !preferences.trainerBeta ||
            trainerAddressInUse != preferences.trainerAddress) {
            trainer.disconnect()
        } else {
            trainer.setTarget(trainerTarget(engine.run, ftp))
        }
    }

    private fun RemoteViews.showTrainerControls(context: Context) {
        if (!indoor || !preferences.trainerBeta) return
        setViewVisibility(R.id.trainer_controls, View.VISIBLE)
        val selected = preferences.trainerAddress != null
        val preset = engine.run?.preset
        val status = when {
            !selected -> context.getString(R.string.select_trainer_in_settings)
            ride != RideState.Recording -> context.getString(R.string.start_ride_for_erg)
            trainer.connected && ftp == null -> context.getString(R.string.ftp_required_for_erg)
            trainer.connected && (preset == Preset.MICRO || preset == Preset.SPRINT) -> context.getString(R.string.interval_without_erg)
            else -> trainer.status(context)
        }
        setTextViewText(R.id.trainer_status, status)
        val showButton = selected && ride == RideState.Recording
        setViewVisibility(R.id.trainer_action, if (showButton) View.VISIBLE else View.GONE)
        if (showButton) {
            setTextViewText(R.id.trainer_action, if (trainer.connected) context.getString(R.string.erg_off) else context.getString(R.string.connect_erg))
            bind(context, R.id.trainer_action, if (trainer.connected) DISCONNECT_TRAINER else CONNECT_TRAINER)
        }
    }

    private fun menu(context: Context, preview: Boolean = false): RemoteViews {
        val view = RemoteViews(context.packageName, R.layout.field_menu)
        val recoveryInProgress = !preview && choosingDuringRecovery
        val status = when {
            preview -> context.getString(R.string.choose_interval)
            ride is RideState.Paused -> context.getString(R.string.ride_paused)
            ride != RideState.Recording -> context.getString(R.string.start_recording)
            recoveryInProgress -> context.getString(R.string.recovery_running, engine.time(SystemClock.elapsedRealtime()).display())
            engine.lastPreset != null -> context.getString(R.string.ready_for_next)
            else -> context.getString(R.string.choose_interval)
        }
        view.setTextViewText(R.id.menu_status, status)
        if (!preview) view.showTrainerControls(context)
        for ((preset, id) in presetTiles) view.setTextViewText(id, preset.selectionLabel(context, separator = "\n"))
        view.setContentDescription(R.id.menu_back, context.getString(
            if (recoveryInProgress) R.string.back_to_recovery else R.string.back_to_previous_page
        ))
        view.setTextViewText(R.id.preset_recovery, context.getString(R.string.recovery))
        view.setTextViewText(R.id.end_recovery, context.getString(R.string.end_recovery))
        view.setViewVisibility(R.id.preset_recovery, if (recoveryInProgress) View.GONE else View.VISIBLE)
        view.setViewVisibility(R.id.end_recovery, if (recoveryInProgress) View.VISIBLE else View.GONE)
        if (!preview) view.bind(context, R.id.menu_back, PREVIOUS_PAGE)
        if (!preview && ride == RideState.Recording) {
            for ((preset, id) in presetTiles) view.bind(context, id, preset.name)
            if (recoveryInProgress) view.bind(context, R.id.end_recovery, END_RECOVERY)
            else view.bind(context, R.id.preset_recovery, FREE_RECOVERY)
        }
        return view
    }

    private fun countdownView(context: Context, preset: Preset, now: Long): RemoteViews {
        val paused = ride is RideState.Paused
        val seconds = engine.countdownSeconds(now).coerceAtLeast(1)
        return RemoteViews(context.packageName, R.layout.field_countdown).apply {
            setTextViewText(R.id.countdown_preset, preset.label(context))
            setTextViewText(R.id.countdown_status, context.getString(
                if (paused) R.string.ride_paused else R.string.interval_starts_in,
            ))
            setTextViewText(R.id.countdown_timer, seconds.toString())
            setTextViewText(R.id.cancel_countdown, context.getString(R.string.cancel))
            bind(context, R.id.cancel_countdown, CANCEL_COUNTDOWN)
        }
    }

    private fun active(context: Context, run: IntervalRun): RemoteViews {
        val view = RemoteViews(context.packageName, R.layout.field_active)
        val phase = run.phase
        val paused = ride is RideState.Paused
        val recovery = phase.kind == PhaseKind.RECOVERY
        val preset = run.preset
        val now = SystemClock.elapsedRealtime()
        val time = engine.time(now)
        val title = when {
            recovery -> if (time.overtime) context.getString(R.string.recovery_ready) else context.getString(R.string.recovery)
            preset == Preset.MICRO -> {
                val label = if (phase.kind == PhaseKind.MICRO_RECOVERY) context.getString(R.string.easy) else preset.label(context)
                context.getString(R.string.series_title, run.workNumber, label, phase.repetition, IntervalEngine.MICRO_REPETITIONS)
            }
            else -> context.getString(R.string.interval_title, preset?.label(context).orEmpty(), run.workNumber)
        }
        val useTrainerData = indoor && preferences.trainerBeta && ride == RideState.Recording
        val power = (if (useTrainerData) trainer.power(now) else null) ?: watts
        val cadence = (if (useTrainerData) trainer.cadence(now) else null) ?:
            currentCadence?.takeIf { it.freshAt(now) }?.value
        val heartRate = currentHeartRate?.takeIf { it.freshAt(now) }?.value
        val average = phaseAverage.forPhase(phase)
        val threshold = ftp
        val target = phase.target
        val scale = if (target is Target.Ftp && threshold != null) {
            PowerScale(
                (threshold * target.lower / 100.0).roundToInt(),
                (threshold * target.upper / 100.0).roundToInt(),
            )
        } else null
        val (targetLabel, status, color) = when (target) {
            Target.Maximal -> Triple(context.getString(R.string.max_effort), if (power == null) context.getString(R.string.no_power) else "", R.color.field_text)
            is Target.Ftp -> {
                val suffix = if (target.lower == 0) "≤ ${target.upper}" else "${target.lower}–${target.upper}"
                if (scale == null) {
                    Triple(context.getString(R.string.target_ftp, suffix), context.getString(R.string.check_ftp), R.color.field_text)
                } else {
                    val low = scale.low
                    val high = scale.high
                    val label = if (target.lower == 0) context.getString(R.string.target_power_ceiling, high)
                        else context.getString(R.string.target_power_range, low, high)
                    when {
                        power == null -> Triple(label, context.getString(R.string.no_power), R.color.field_text)
                        power < low -> Triple(label, context.getString(R.string.under_target, low - power), R.color.field_low)
                        power > high -> Triple(label, context.getString(R.string.above_target, power - high), R.color.field_high)
                        else -> Triple(label, context.getString(R.string.in_target), R.color.field_good)
                    }
                }
            }
        }

        val signal = context.getColor(if (paused) R.color.field_muted else color)
        view.setImageViewBitmap(R.id.power_hud, renderPowerHud(context, scale, power.takeUnless { paused }, signal))
        view.setTextViewText(R.id.phase_title, title)
        view.setTextViewText(R.id.work_timer, time.display())
        view.setTextColor(R.id.work_timer, context.getColor(when {
            paused -> R.color.field_muted
            time.overtime -> R.color.field_good
            else -> R.color.field_text
        }))
        view.setTextViewText(R.id.power_now, context.getString(R.string.metric_watts, power?.toString() ?: "—"))
        view.setTextColor(R.id.power_now, signal)
        view.setViewVisibility(R.id.heart_rate, if (heartRate == null) View.GONE else View.VISIBLE)
        if (heartRate != null) {
            view.setTextViewText(R.id.heart_rate_label, context.getString(R.string.heart_rate_short))
            view.setTextViewText(R.id.heart_rate_value, heartRate.toString())
            view.setContentDescription(R.id.heart_rate, context.getString(R.string.heart_rate_reading, heartRate))
        }
        view.setTextViewText(R.id.power_target, targetLabel)
        view.setTextViewText(R.id.power_status, if (paused) context.getString(R.string.ride_paused) else status)
        view.setTextColor(R.id.power_status, signal)
        view.setTextViewText(R.id.average_power_label, context.getString(R.string.average_interval_power))
        view.setTextViewText(R.id.cadence_label, context.getString(R.string.current_cadence))
        view.setTextViewText(R.id.average_watts, context.getString(R.string.metric_watts, average?.toString() ?: "—"))
        view.setTextViewText(R.id.current_cadence, context.getString(R.string.metric_cadence, cadence?.toString() ?: "—"))
        view.showTrainerControls(context)
        val canRepeat = recovery && preset != null
        view.setTextViewText(R.id.phase_action, context.getString(R.string.recovery))
        view.setTextViewText(R.id.end_interval, context.getString(R.string.end))
        view.setTextViewText(R.id.choose_interval, context.getString(R.string.selection))
        view.setViewVisibility(R.id.phase_action, if (recovery) View.GONE else View.VISIBLE)
        view.setViewVisibility(R.id.end_interval, if (recovery) View.GONE else View.VISIBLE)
        view.setViewVisibility(R.id.repeat_interval, if (canRepeat) View.VISIBLE else View.GONE)
        view.setViewVisibility(R.id.choose_interval, if (recovery) View.VISIBLE else View.GONE)
        if (canRepeat) {
            view.setTextViewText(R.id.repeat_interval, context.getString(R.string.repeat_interval, preset?.label(context).orEmpty()))
        }
        if (!paused) {
            if (recovery) {
                if (canRepeat) view.bind(context, R.id.repeat_interval, REPEAT_LAST)
                view.bind(context, R.id.choose_interval, CHOOSE_INTERVAL)
            } else {
                view.bind(context, R.id.phase_action, EARLY_RECOVERY)
                view.bind(context, R.id.end_interval, END)
            }
        }
        return view
    }

    private fun IntervalTime.display(): String {
        val timer = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
        return if (overtime) "+$timer" else timer
    }

    private fun RemoteViews.bind(context: Context, id: Int, action: String) {
        val generation = tapGuard.generation
        val intent = Intent(context, FieldActionReceiver::class.java)
            .setAction(action)
            .putExtra(TAP_GENERATION, generation)
        setOnClickPendingIntent(id, PendingIntent.getBroadcast(context, generation, intent, PendingIntent.FLAG_IMMUTABLE))
    }

    private companion object {
        val presetTiles = mapOf(
            Preset.FOUR to R.id.preset_four,
            Preset.EIGHT to R.id.preset_eight,
            Preset.THRESHOLD to R.id.preset_threshold,
            Preset.MICRO to R.id.preset_micro,
            Preset.SPRINT to R.id.preset_sprint,
            Preset.TEMPO to R.id.preset_tempo,
            Preset.SWEET_SPOT to R.id.preset_sweet_spot,
        )
    }
}
