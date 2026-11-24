package com.tangem.feature.usedesk.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class UsedeskAdditionalFieldsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN chat source WHEN additional fields built THEN field 245 carries the source tag`(model: FieldsModel) {
        // Act
        val actual = usedeskAdditionalFields(model.source)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        FieldsModel(source = ScreensSources.Swap, expected = mapOf(245L to "swap")),
        FieldsModel(source = ScreensSources.SocialLogin, expected = mapOf(245L to "social_login")),
        FieldsModel(source = ScreensSources.Predictions, expected = mapOf(245L to "polymarket")),
        FieldsModel(source = ScreensSources.Collectibles, expected = mapOf(245L to "Packs")),
        FieldsModel(source = ScreensSources.Receive, expected = mapOf(245L to "receive_screen")),
        FieldsModel(source = ScreensSources.Settings, expected = emptyMap()),
    )

    data class FieldsModel(val source: ScreensSources, val expected: Map<Long, String>)
}