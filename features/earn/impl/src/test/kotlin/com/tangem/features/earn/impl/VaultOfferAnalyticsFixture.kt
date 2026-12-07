package com.tangem.features.earn.impl

import com.tangem.features.earn.product.api.analytics.EarnProductAnalytics

internal val VAULT_OFFER_ANALYTICS = EarnProductAnalytics(
    category = "Vault",
    product = "Vault",
    params = mapOf("Vault" to "v1", "Network" to "ethereum"),
)