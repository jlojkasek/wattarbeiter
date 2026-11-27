package io.github.jlojkasek.wattarbeiter

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

internal fun systemUiLocale(): Locale {
    val primaryLocale = Resources.getSystem().configuration.locales[0]
    return if (primaryLocale?.language == Locale.GERMAN.language) primaryLocale else Locale.ENGLISH
}

internal fun Context.withUiLocale(locale: Locale): Context {
    val locales = resources.configuration.locales
    if (locales.size() == 1 && locales[0] == locale) return this
    return createConfigurationContext(Configuration().apply { setLocale(locale) })
}
