package com.tangem.features.allservices.impl.analytics

import com.tangem.core.analytics.models.AnalyticsEvent

internal sealed class AllServicesAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = "All Services", event = event, params = params) {

    class CatalogOpened : AllServicesAnalyticsEvent(event = "Catalog Opened")

    class ItemClicked(item: Item) : AllServicesAnalyticsEvent(
        event = "Item Clicked",
        params = mapOf("Category" to item.category.value, "Item Name" to item.value),
    )

    class BuyTangemClicked : AllServicesAnalyticsEvent(event = "Buy Tangem Clicked")

    enum class Category(val value: String) {
        Account("Account"),
        Payments("Payments"),
        Earn("Earn"),
        InvestAndTrade("Invest & Trade"),
    }

    enum class Item(val value: String, val category: Category) {
        CryptoAccount("Crypto account", Category.Account),
        JointAccount("Joint account", Category.Account),
        PaymentAccount("Payment account", Category.Payments),
        UsdAccount("USD account", Category.Payments),
        Staking("Staking", Category.Earn),
        YieldMode("Yield mode", Category.Earn),
        Cryptocurrencies("Cryptocurrencies", Category.InvestAndTrade),
        RealWorldAssets("Real World Assets", Category.InvestAndTrade),
        Predictions("Predictions", Category.InvestAndTrade),
        Packs("Packs", Category.InvestAndTrade),
    }
}