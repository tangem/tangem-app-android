package com.tangem.feature.referral.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ReferralEventsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN source WHEN ReferralScreenOpened created THEN id and params match the spec`(model: SourceModel) {
        // Act
        val event = ReferralEvents.ReferralScreenOpened(source = model.source)

        // Assert
        assertThat(event.id).isEqualTo("[Referral Program] Referral Screen Opened")
        assertThat(event.params).isEqualTo(mapOf("Source" to model.expectedValue))
    }

    private fun provideTestModels() = listOf(
        SourceModel(source = AnalyticsParam.ScreensSources.Main, expectedValue = "Main"),
        SourceModel(source = AnalyticsParam.ScreensSources.WalletSettings, expectedValue = "Wallet Settings"),
        SourceModel(source = AnalyticsParam.ScreensSources.Markets, expectedValue = "Markets"),
        SourceModel(source = AnalyticsParam.ScreensSources.Deeplink, expectedValue = "Deeplink"),
    )

    data class SourceModel(val source: AnalyticsParam.ScreensSources, val expectedValue: String)
}