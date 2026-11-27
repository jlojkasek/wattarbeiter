package io.github.jlojkasek.wattarbeiter

import android.content.Context

internal class IntervalPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("interval_settings", Context.MODE_PRIVATE)

    var markLaps: Boolean
        get() = preferences.getBoolean("mark_laps", false)
        set(value) { preferences.edit().putBoolean("mark_laps", value).apply() }

    var countdownEnabled: Boolean
        get() = preferences.getBoolean("countdown_enabled", false)
        set(value) { preferences.edit().putBoolean("countdown_enabled", value).apply() }

    var countdownDuration: Int
        get() = preferences.getInt("countdown_duration", 5).coerceIn(COUNTDOWN_DURATIONS)
        set(value) { preferences.edit().putInt("countdown_duration", value).apply() }

    val workCountdownSeconds: Int get() = if (countdownEnabled) countdownDuration else 0

    var trainerBeta: Boolean
        get() = preferences.getBoolean("trainer_beta", false)
        set(value) { preferences.edit().putBoolean("trainer_beta", value).apply() }

    val trainerAddress: String? get() = preferences.getString("trainer_address", null)
    val trainerName: String? get() = preferences.getString("trainer_name", null)

    fun selectTrainer(address: String, name: String) {
        preferences.edit().putString("trainer_address", address).putString("trainer_name", name).apply()
    }

    fun get(preset: Preset): IntervalSettings {
        val defaults = IntervalSettings.defaults(preset)
        val key = preset.name
        return IntervalSettings(
            preferences.getInt("$key.work", defaults.workSeconds),
            preferences.getInt("$key.lower", defaults.lowerFtp),
            preferences.getInt("$key.upper", defaults.upperFtp),
            preferences.getInt("$key.recovery", defaults.recoverySeconds),
            preferences.getInt("$key.recoveryFtp", defaults.recoveryFtp),
            preferences.getInt("$key.microRecovery", defaults.microRecoverySeconds),
            preferences.getInt("$key.microRecoveryPercent", defaults.microRecoveryPercentOfWork),
        )
    }

    fun save(preset: Preset, settings: IntervalSettings) {
        val key = preset.name
        preferences.edit()
            .putInt("$key.work", settings.workSeconds)
            .putInt("$key.lower", settings.lowerFtp)
            .putInt("$key.upper", settings.upperFtp)
            .putInt("$key.recovery", settings.recoverySeconds)
            .putInt("$key.recoveryFtp", settings.recoveryFtp)
            .putInt("$key.microRecovery", settings.microRecoverySeconds)
            .putInt("$key.microRecoveryPercent", settings.microRecoveryPercentOfWork)
            .apply()
    }

    companion object {
        val COUNTDOWN_DURATIONS = 1..30
    }
}
