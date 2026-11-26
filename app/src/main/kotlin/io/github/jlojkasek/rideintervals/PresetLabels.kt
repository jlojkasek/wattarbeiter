package io.github.jlojkasek.rideintervals

import android.content.Context

internal fun Preset.label(context: Context): String = context.getString(when (this) {
    Preset.FOUR -> R.string.preset_vo2max
    Preset.EIGHT -> R.string.preset_aerobic
    Preset.THRESHOLD -> R.string.preset_threshold
    Preset.MICRO -> R.string.preset_micro
    Preset.SPRINT -> R.string.preset_sprint
    Preset.TEMPO -> R.string.preset_tempo
    Preset.SWEET_SPOT -> R.string.preset_sweet_spot
})

internal fun Preset.selectionLabel(context: Context, separator: String = " · "): String {
    val name = label(context)
    return when (this) {
        Preset.FOUR, Preset.EIGHT -> name + separator + context.getString(R.string.preset_minutes, workSeconds / 60)
        else -> name
    }
}
