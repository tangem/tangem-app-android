package com.tangem.features.allservices.impl.entries

import com.tangem.features.allservices.api.AllServicesCategory

/** The key of a catalog section: its lazy-list and test-tag key and its `category` value in the deeplink */
internal object AllServicesCategoryKeys {

    fun of(category: AllServicesCategory): String = when (category) {
        AllServicesCategory.Account -> "account"
        AllServicesCategory.Payments -> "payments"
        AllServicesCategory.Invest -> "invest"
        AllServicesCategory.Earn -> "earn"
    }

    fun parse(value: String): AllServicesCategory? {
        val key = value.trim().lowercase()
        return AllServicesCategory.entries.firstOrNull { of(it) == key }
    }
}