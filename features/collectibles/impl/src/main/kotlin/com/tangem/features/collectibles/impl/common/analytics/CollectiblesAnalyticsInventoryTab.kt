package com.tangem.features.collectibles.impl.common.analytics

import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.InventoryTab
import com.tangem.features.collectibles.impl.inventory.model.CollectiblesInventoryTab

internal fun CollectiblesInventoryTab.toAnalyticsTab(): InventoryTab = when (this) {
    CollectiblesInventoryTab.Buyback -> InventoryTab.Buyback
    CollectiblesInventoryTab.Collection -> InventoryTab.Collection
}