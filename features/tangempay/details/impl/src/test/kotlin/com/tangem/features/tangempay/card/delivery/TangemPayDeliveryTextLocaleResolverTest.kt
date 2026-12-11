package com.tangem.features.tangempay.card.delivery

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.util.Locale

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayDeliveryTextLocaleResolverTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN device locales and rendered text WHEN resolve THEN returns the locale of the text`(
        model: ResolveModel,
    ) {
        // Act
        val actual = TangemPayDeliveryTextLocaleResolver.resolve(
            text = model.text,
            deviceLocales = model.deviceLocales.map(Locale::forLanguageTag),
            textIn = { locale -> model.translations[locale.language] ?: ENGLISH_TEXT },
        )

        // Assert
        assertThat(actual).isEqualTo(Locale.forLanguageTag(model.expected))
    }

    private fun provideTestModels() = listOf(
        ResolveModel(
            name = "russian device, translated",
            deviceLocales = listOf("ru-RU"),
            translations = mapOf("ru" to RUSSIAN_TEXT),
            text = RUSSIAN_TEXT,
            expected = "ru-RU",
        ),
        ResolveModel(
            name = "russian device, not translated yet",
            deviceLocales = listOf("ru-RU"),
            translations = emptyMap(),
            text = ENGLISH_TEXT,
            expected = "en",
        ),
        ResolveModel(
            name = "language the app has no strings for",
            deviceLocales = listOf("pl-PL"),
            translations = mapOf("ru" to RUSSIAN_TEXT),
            text = ENGLISH_TEXT,
            expected = "en",
        ),
        ResolveModel(
            name = "british english keeps its order of day and month",
            deviceLocales = listOf("en-GB"),
            translations = mapOf("ru" to RUSSIAN_TEXT),
            text = ENGLISH_TEXT,
            expected = "en-GB",
        ),
        ResolveModel(
            name = "untranslated first language, translated second",
            deviceLocales = listOf("pl-PL", "ru-RU"),
            translations = mapOf("ru" to RUSSIAN_TEXT),
            text = RUSSIAN_TEXT,
            expected = "ru-RU",
        ),
        ResolveModel(
            name = "partially translated language without this key",
            deviceLocales = listOf("ko-KR"),
            translations = mapOf("ru" to RUSSIAN_TEXT),
            text = ENGLISH_TEXT,
            expected = "en",
        ),
        ResolveModel(
            name = "untranslated text with english among device languages",
            deviceLocales = listOf("ru-RU", "en-GB"),
            translations = emptyMap(),
            text = ENGLISH_TEXT,
            expected = "en-GB",
        ),
        ResolveModel(
            name = "regional variant of a translated language",
            deviceLocales = listOf("pt-BR"),
            translations = mapOf("pt" to PORTUGUESE_TEXT),
            text = PORTUGUESE_TEXT,
            expected = "pt-BR",
        ),
    )

    data class ResolveModel(
        val name: String,
        val deviceLocales: List<String>,
        val translations: Map<String, String>,
        val text: String,
        val expected: String,
    )

    private companion object {
        const val ENGLISH_TEXT = "Expected around %1\$s"
        const val RUSSIAN_TEXT = "Ожидается около %1\$s"
        const val PORTUGUESE_TEXT = "Previsto para %1\$s"
    }
}