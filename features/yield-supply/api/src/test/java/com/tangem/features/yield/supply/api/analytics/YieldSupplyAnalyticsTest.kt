package com.tangem.features.yield.supply.api.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics.SkipReason
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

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
}