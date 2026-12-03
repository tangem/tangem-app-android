package com.tangem.features.yield.supply.api.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics.SkipReason
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class YieldSupplyAnalyticsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a skip reason WHEN Promo Screen Skipped is built THEN it carries the reason`(model: SkipModel) {
        // Act
        val event = YieldSupplyAnalytics.PromoScreenSkipped(model.reason)

        // Assert
        assertThat(event.id).isEqualTo("[Earning] Promo Screen Skipped")
        assertThat(event.params).isEqualTo(mapOf("Reason" to model.expected))
    }

    private fun provideTestModels() = listOf(
        SkipModel(reason = SkipReason.SurfaceBusy, expected = "Surface Busy"),
        SkipModel(reason = SkipReason.Interrupted, expected = "Interrupted"),
        SkipModel(reason = SkipReason.DataNotReady, expected = "Data Not Ready"),
        SkipModel(reason = SkipReason.NoEligibleToken, expected = "No Eligible Token"),
        SkipModel(reason = SkipReason.VariantNotReady, expected = "Variant Not Ready"),
    )

    internal data class SkipModel(val reason: SkipReason, val expected: String)

    @ParameterizedTest
    @MethodSource("provideInfoModels")
    fun `GIVEN token and source WHEN Earning Screen Info Opened is built THEN each sent only when present`(model: InfoModel) {
        // Act
        val event = YieldSupplyAnalytics.EarningScreenInfoOpened(
            token = model.token,
            blockchain = model.blockchain,
            source = model.source,
        )

        // Assert
        assertThat(event.id).isEqualTo("[Earning] Earning Screen Info Opened")
        assertThat(event.params).isEqualTo(model.expectedParams)
    }

    private fun provideInfoModels() = listOf(
        InfoModel(
            token = "USDT",
            blockchain = "Ethereum",
            source = null,
            expectedParams = mapOf("Token" to "USDT", "Blockchain" to "Ethereum"),
        ),
        InfoModel(
            token = "USDT",
            blockchain = "Ethereum",
            source = AnalyticsParam.ScreensSources.AllServices,
            expectedParams = mapOf("Token" to "USDT", "Blockchain" to "Ethereum", "Source" to "All Services"),
        ),
        InfoModel(
            token = null,
            blockchain = null,
            source = AnalyticsParam.ScreensSources.AllServices,
            expectedParams = mapOf("Source" to "All Services"),
        ),
    )

    internal data class InfoModel(
        val token: String?,
        val blockchain: String?,
        val source: AnalyticsParam.ScreensSources?,
        val expectedParams: Map<String, String>,
    )
}