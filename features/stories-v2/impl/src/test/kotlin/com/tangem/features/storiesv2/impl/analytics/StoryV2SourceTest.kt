package com.tangem.features.storiesv2.impl.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.features.storiesv2.StoryV2Source
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class StoryV2SourceTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a source WHEN reported THEN the analytics value matches the spec`(model: SourceModel) {
        // Act
        val actual = model.source.analyticsValue

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        SourceModel(source = StoryV2Source.MAIN, expected = "Main"),
        SourceModel(source = StoryV2Source.WALLET_SETTINGS, expected = "Wallet Settings"),
        SourceModel(source = StoryV2Source.PERMANENT_BANNER, expected = "Permanent Banner"),
        SourceModel(source = StoryV2Source.TOKEN, expected = "Token"),
        SourceModel(source = StoryV2Source.MARKETS, expected = "Markets"),
        SourceModel(source = StoryV2Source.TANGEM_PAY, expected = "Tangem Pay"),
        SourceModel(source = StoryV2Source.LONG_TAP, expected = "Long Tap"),
        SourceModel(source = StoryV2Source.ONBOARDING, expected = "Onboarding"),
        SourceModel(source = StoryV2Source.PREDICTIONS, expected = "Predictions"),
        SourceModel(source = StoryV2Source.STORYBOOK, expected = "Storybook"),
    )

    internal data class SourceModel(val source: StoryV2Source, val expected: String)
}