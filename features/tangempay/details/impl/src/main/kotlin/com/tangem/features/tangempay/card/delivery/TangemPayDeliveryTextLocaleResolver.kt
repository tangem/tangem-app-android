package com.tangem.features.tangempay.card.delivery

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject

internal class TangemPayDeliveryTextLocaleResolver @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun localeOf(@StringRes textId: Int): Locale {
        val configuration = context.resources.configuration
        val deviceLocales = List(configuration.locales.size()) { index -> configuration.locales[index] }
        return resolve(
            text = context.getString(textId),
            deviceLocales = deviceLocales,
            textIn = { locale -> context.localizedTo(locale, configuration).getString(textId) },
        )
    }

    private fun Context.localizedTo(locale: Locale, configuration: Configuration): Context {
        val localizedConfiguration = Configuration(configuration).apply { setLocale(locale) }
        return createConfigurationContext(localizedConfiguration)
    }

    companion object {

        fun resolve(text: String, deviceLocales: List<Locale>, textIn: (Locale) -> String): Locale {
            val isUntranslated = text == textIn(Locale.ENGLISH)
            if (isUntranslated) {
                return deviceLocales.firstOrNull { it.language == Locale.ENGLISH.language } ?: Locale.ENGLISH
            }
            return deviceLocales.firstOrNull { locale -> textIn(locale) == text } ?: Locale.getDefault()
        }
    }
}