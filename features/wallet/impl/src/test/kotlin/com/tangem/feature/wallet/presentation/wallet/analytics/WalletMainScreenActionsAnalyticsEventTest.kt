package com.tangem.feature.wallet.presentation.wallet.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.feature.wallet.presentation.wallet.analytics.WalletScreenAnalyticsEvent.MainScreen
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class WalletMainScreenActionsAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a main screen event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = MainScreen.EnableBiometrics(AnalyticsParam.OnOffState.On),
            expected = EventSpec(id = "[Main Screen] Enable Biometric", params = mapOf("State" to "On")),
        ),
        EventModel(
            event = MainScreen.EnableBiometrics(AnalyticsParam.OnOffState.Off),
            expected = EventSpec(id = "[Main Screen] Enable Biometric", params = mapOf("State" to "Off")),
        ),
        EventModel(
            event = MainScreen.ButtonBuy(status = AnalyticsParam.Status.Success),
            expected = EventSpec(id = "[Main Screen] Button - Buy", params = mapOf("Status" to "Success")),
        ),
        EventModel(
            event = MainScreen.ButtonBuy(status = AnalyticsParam.Status.Success, screenType = "Hot"),
            expected = EventSpec(
                id = "[Main Screen] Button - Buy",
                params = mapOf("Status" to "Success", "Type" to "Hot"),
            ),
        ),
        EventModel(
            event = MainScreen.ButtonSwap(status = AnalyticsParam.Status.Error),
            expected = EventSpec(id = "[Main Screen] Button - Swap", params = mapOf("Status" to "Error")),
        ),
        EventModel(
            event = MainScreen.ButtonSell(status = AnalyticsParam.Status.Pending),
            expected = EventSpec(id = "[Main Screen] Button - Sell", params = mapOf("Status" to "Pending")),
        ),
        EventModel(
            event = MainScreen.ButtonAddFunds(status = AnalyticsParam.Status.Success),
            expected = EventSpec(id = "[Main Screen] Button - Add Funds", params = mapOf("Status" to "Success")),
        ),
        EventModel(
            event = MainScreen.ButtonTransfer(status = AnalyticsParam.Status.Success),
            expected = EventSpec(id = "[Main Screen] Button - Transfer", params = mapOf("Status" to "Success")),
        ),
        EventModel(event = MainScreen.ButtonQrScan(), expected = EventSpec(id = "[Main Screen] Button - QR Scan")),
        EventModel(
            event = MainScreen.AccountShowTokens(),
            expected = EventSpec(id = "[Main Screen] Button - Account Show Tokens"),
        ),
        EventModel(
            event = MainScreen.AccountHideTokens(),
            expected = EventSpec(id = "[Main Screen] Button - Account Hide Tokens"),
        ),
        EventModel(
            event = MainScreen.YieldPromo(token = "USDT", blockchain = "Ethereum"),
            expected = EventSpec(
                id = "[Main Screen] Yield Promo",
                params = mapOf("Token" to "USDT", "Blockchain" to "Ethereum"),
            ),
        ),
        EventModel(
            event = MainScreen.YieldPromoClicked(token = "USDT", blockchain = "Ethereum"),
            expected = EventSpec(
                id = "[Main Screen] Yield Promo Clicked",
                params = mapOf("Token" to "USDT", "Blockchain" to "Ethereum"),
            ),
        ),
        EventModel(
            event = MainScreen.NoticeSoftUpdate(),
            expected = EventSpec(id = "[Main Screen] Notice - Soft Update"),
        ),
    )

    internal data class EventModel(val event: AnalyticsEvent, val expected: EventSpec)

    internal data class EventSpec(val id: String, val params: Map<String, String> = emptyMap())
}