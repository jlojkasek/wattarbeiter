package io.github.jlojkasek.wattarbeiter

internal enum class Preset(
    val workSeconds: Int,
    val lowerFtp: Int,
    val upperFtp: Int,
    val recoverySeconds: Int,
) {
    FOUR(240, 106, 120, 120),
    EIGHT(480, 100, 110, 120),
    THRESHOLD(960, 95, 100, 180),
    MICRO(30, 115, 130, 180),
    SPRINT(30, 0, 0, 240),
    TEMPO(1200, 76, 90, 180),
    SWEET_SPOT(600, 88, 94, 300),
}

internal data class IntervalSettings(
    val workSeconds: Int,
    val lowerFtp: Int,
    val upperFtp: Int,
    val recoverySeconds: Int,
    val recoveryFtp: Int,
    val microRecoverySeconds: Int = 15,
    val microRecoveryPercentOfWork: Int = 50,
) {
    companion object {
        fun defaults(preset: Preset) = IntervalSettings(
            preset.workSeconds, preset.lowerFtp, preset.upperFtp, preset.recoverySeconds, 55,
        )
    }
}

internal sealed interface Target {
    data class Ftp(val lower: Int, val upper: Int) : Target
    data object Maximal : Target
}

internal enum class PhaseKind { WORK, MICRO_RECOVERY, RECOVERY }

internal data class Phase(
    val kind: PhaseKind,
    val seconds: Int,
    val target: Target,
    val repetition: Int = 1,
    val startsLap: Boolean = true,
)

internal data class IntervalRun(
    val preset: Preset?,
    val workNumber: Int,
    val phases: List<Phase>,
    val index: Int,
    val deadline: Long,
) {
    val phase: Phase get() = phases[index]
}

internal data class IntervalTime(val seconds: Long, val overtime: Boolean = false)

internal data class WorkCountdown(
    val preset: Preset,
    val settings: IntervalSettings,
    val deadline: Long,
)

internal class IntervalEngine(
    private val markLap: () -> Unit,
    private val signalPhaseChange: () -> Unit,
) {
    private val workCounts = mutableMapOf<Preset, Int>()
    var run: IntervalRun? = null
        private set
    var countdown: WorkCountdown? = null
        private set
    var lastPreset: Preset? = null
        private set
    var pausedAt: Long? = null
        private set

    fun start(preset: Preset, settings: IntervalSettings, now: Long, countdownSeconds: Int = 0) {
        val current = run
        if (countdown != null || (current != null && current.phase.kind != PhaseKind.RECOVERY)) return
        if (countdownSeconds > 0) {
            countdown = WorkCountdown(preset, settings, now + countdownSeconds * 1000L)
        } else {
            beginWork(preset, settings, now)
        }
    }

    fun repeatLast(settings: IntervalSettings, now: Long, countdownSeconds: Int = 0) {
        val preset = lastPreset ?: return
        if (run?.phase?.kind != PhaseKind.RECOVERY) return
        start(preset, settings, now, countdownSeconds)
    }

    fun cancelCountdown() {
        countdown = null
    }

    fun countdownSeconds(now: Long): Long {
        val pending = countdown ?: return 0
        return remainingSeconds(pending.deadline - (pausedAt ?: now))
    }

    private fun beginWork(preset: Preset, settings: IntervalSettings, now: Long, afterCountdown: Boolean = false) {
        val work = Phase(
            kind = PhaseKind.WORK,
            seconds = settings.workSeconds,
            target = if (preset == Preset.SPRINT) Target.Maximal else Target.Ftp(settings.lowerFtp, settings.upperFtp),
        )
        val recovery = recoveryPhase(settings)
        val phases = if (preset == Preset.MICRO) {
            val microRecovery = Phase(
                kind = PhaseKind.MICRO_RECOVERY,
                seconds = settings.microRecoverySeconds,
                target = Target.Ftp(0, (settings.lowerFtp + settings.upperFtp) * settings.microRecoveryPercentOfWork / 200),
                startsLap = false,
            )
            buildList {
                for (repeat in 1..MICRO_REPETITIONS) {
                    if (repeat > 1) add(microRecovery.copy(repetition = repeat - 1))
                    add(work.copy(repetition = repeat, startsLap = repeat == 1))
                }
                add(recovery)
            }
        } else listOf(work, recovery)
        val workNumber = workCounts.getOrDefault(preset, 0) + 1
        workCounts[preset] = workNumber
        lastPreset = preset
        transitionTo(
            IntervalRun(preset, workNumber, phases, 0, now + work.seconds * 1000L),
            signal = afterCountdown || run != null,
        )
    }

    fun recover(settings: IntervalSettings?, now: Long) {
        if (countdown != null) return
        val current = run
        if (current?.phase?.kind == PhaseKind.RECOVERY) return
        val recovery = current?.phases?.last() ?: recoveryPhase(settings)
        val workNumber = current?.workNumber ?: lastPreset?.let(workCounts::get) ?: 0
        transitionTo(IntervalRun(lastPreset, workNumber, listOf(recovery), 0, now + recovery.seconds * 1000L))
    }

    fun stop() {
        if (countdown != null) {
            cancelCountdown()
            return
        }
        if (run != null) {
            run = null
            markLap()
        }
    }

    fun reset() {
        run = null
        countdown = null
        pausedAt = null
        lastPreset = null
        workCounts.clear()
    }

    fun pause(now: Long) {
        if (pausedAt == null) pausedAt = now
    }

    fun resume(now: Long) {
        val pauseStart = pausedAt ?: return
        run = run?.let { it.copy(deadline = it.deadline + now - pauseStart) }
        countdown = countdown?.let { it.copy(deadline = it.deadline + now - pauseStart) }
        pausedAt = null
    }

    fun advance(now: Long) {
        if (pausedAt != null) return
        countdown?.let { pending ->
            if (now >= pending.deadline) {
                countdown = null
                beginWork(pending.preset, pending.settings, now, afterCountdown = true)
            }
            return
        }
        val current = run ?: return
        if (now < current.deadline || current.phase.kind == PhaseKind.RECOVERY) return

        var index = current.index
        var deadline = current.deadline
        var shouldMark = false
        do {
            val next = current.phases[++index]
            deadline += next.seconds * 1000L
            shouldMark = shouldMark || next.startsLap
        } while (now >= deadline && current.phases[index].kind != PhaseKind.RECOVERY)

        transitionTo(current.copy(index = index, deadline = deadline), startsLap = shouldMark)
    }

    private fun transitionTo(next: IntervalRun, startsLap: Boolean = true, signal: Boolean = run != null) {
        run = next
        if (startsLap) markLap()
        if (signal) signalPhaseChange()
    }

    fun time(now: Long): IntervalTime {
        val current = run ?: return IntervalTime(0)
        val remaining = current.deadline - (pausedAt ?: now)
        if (current.phase.kind == PhaseKind.RECOVERY && remaining <= 0) {
            return IntervalTime(-remaining / 1000L, overtime = true)
        }
        return IntervalTime(remainingSeconds(remaining))
    }

    private fun remainingSeconds(milliseconds: Long): Long = (milliseconds.coerceAtLeast(0) + 999L) / 1000L

    private fun recoveryPhase(settings: IntervalSettings?) = Phase(
        PhaseKind.RECOVERY, settings?.recoverySeconds ?: 180, Target.Ftp(0, settings?.recoveryFtp ?: 55),
    )

    companion object {
        const val MICRO_REPETITIONS = 13
    }
}
