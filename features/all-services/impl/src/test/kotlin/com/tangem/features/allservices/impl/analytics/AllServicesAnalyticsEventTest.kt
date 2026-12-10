package com.tangem.features.allservices.impl.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AllServicesAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun create(model: EventModel) {
        // Assert
        assertThat(model.event.id).isEqualTo(model.expectedId)
        assertThat(model.event.params).isEqualTo(model.expectedParams)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = AllServicesAnalyticsEvent.CatalogOpened(),
            expectedId = "[All Services] Catalog Opened",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = AllServicesAnalyticsEvent.BuyTangemClicked(),
            expectedId = "[All Services] Buy Tangem Clicked",
            expectedParams = emptyMap(),
        ),
        itemClicked(AllServicesAnalyticsEvent.Item.CryptoAccount, category = "Account", name = "Crypto account"),
        itemClicked(AllServicesAnalyticsEvent.Item.JointAccount, category = "Account", name = "Joint account"),
        itemClicked(AllServicesAnalyticsEvent.Item.PaymentAccount, category = "Payments", name = "Payment account"),
        itemClicked(AllServicesAnalyticsEvent.Item.UsdAccount, category = "Payments", name = "USD account"),
        itemClicked(AllServicesAnalyticsEvent.Item.Staking, category = "Earn", name = "Staking"),
        itemClicked(AllServicesAnalyticsEvent.Item.YieldMode, category = "Earn", name = "Yield mode"),
        itemClicked(
            AllServicesAnalyticsEvent.Item.Cryptocurrencies,
            category = "Invest & Trade",
            name = "Cryptocurrencies",
        ),
        itemClicked(
            AllServicesAnalyticsEvent.Item.RealWorldAssets,
            category = "Invest & Trade",
            name = "Real World Assets",
        ),
        itemClicked(AllServicesAnalyticsEvent.Item.Predictions, category = "Invest & Trade", name = "Predictions"),
        itemClicked(AllServicesAnalyticsEvent.Item.Packs, category = "Invest & Trade", name = "Packs"),
        EventModel(
            event = AllServicesIntroOpenedEvent(category = "Crypto", source = AnalyticsParam.ScreensSources.AllServices),
            expectedId = "[Crypto] Onboarding Screen Opened",
            expectedParams = mapOf("Source" to "All Services"),
        ),
        EventModel(
            event = AllServicesIntroOpenedEvent(
                category = "Real Assets",
                source = AnalyticsParam.ScreensSources.AllServices,
            ),
            expectedId = "[Real Assets] Onboarding Screen Opened",
            expectedParams = mapOf("Source" to "All Services"),
        ),
    )

    private fun itemClicked(item: AllServicesAnalyticsEvent.Item, category: String, name: String) = EventModel(
        event = AllServicesAnalyticsEvent.ItemClicked(item),
        expectedId = "[All Services] Item Clicked",
        expectedParams = mapOf("Category" to category, "Item Name" to name),
    )

    internal data class EventModel(
        val event: AnalyticsEvent,
        val expectedId: String,
        val expectedParams: Map<String, String>,
    ) {
        override fun toString(): String = "${event.id} ${event.params}"
    }
}