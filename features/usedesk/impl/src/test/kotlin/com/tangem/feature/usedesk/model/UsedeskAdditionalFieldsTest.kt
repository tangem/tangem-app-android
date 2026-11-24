package com.tangem.feature.usedesk.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.domain.feedback.models.SupportChatSwapInfo
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class UsedeskAdditionalFieldsTest {

    private val fields = UsedeskAdditionalFields()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN source and swap WHEN build THEN returns the Usedesk fields`(model: BuildModel) {
        // Act
        val actual = fields.build(source = model.source, swap = model.swap)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        BuildModel(
            name = "swap source with a swap",
            source = ScreensSources.Swap,
            swap = SWAP,
            expected = mapOf(
                245L to "swap",
                275L to "swap-1",
                276L to "Provider: provider-x",
                277L to "From: ETH / ethereum / native",
                278L to "From amount: 1.5 (decimals 18)",
                279L to "Payin hash: 0xPAYIN",
                280L to "Payout address: 0xPAYOUT",
            ),
        ),
        BuildModel(
            name = "swap source without a swap",
            source = ScreensSources.Swap,
            swap = null,
            expected = mapOf(245L to "swap"),
        ),
        BuildModel(
            name = "social login",
            source = ScreensSources.SocialLogin,
            swap = null,
            expected = mapOf(245L to "social_login"),
        ),
        BuildModel(
            name = "predictions",
            source = ScreensSources.Predictions,
            swap = null,
            expected = mapOf(245L to "polymarket"),
        ),
        BuildModel(
            name = "collectibles",
            source = ScreensSources.Collectibles,
            swap = null,
            expected = mapOf(245L to "Packs"),
        ),
        BuildModel(
            name = "receive screen",
            source = ScreensSources.Receive,
            swap = null,
            expected = mapOf(245L to "receive_screen"),
        ),
        BuildModel(
            name = "settings",
            source = ScreensSources.Settings,
            swap = null,
            expected = emptyMap(),
        ),
    )

    data class BuildModel(
        val name: String,
        val source: ScreensSources,
        val swap: SupportChatSwapInfo?,
        val expected: Map<Long, String>,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val SWAP = SupportChatSwapInfo(
            swapId = "swap-1",
            details = "Provider: provider-x",
            route = "From: ETH / ethereum / native",
            amounts = "From amount: 1.5 (decimals 18)",
            hashes = "Payin hash: 0xPAYIN",
            addresses = "Payout address: 0xPAYOUT",
        )
    }
}