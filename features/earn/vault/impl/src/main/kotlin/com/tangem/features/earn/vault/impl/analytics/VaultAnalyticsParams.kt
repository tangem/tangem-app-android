package com.tangem.features.earn.vault.impl.analytics

import com.tangem.features.earn.product.api.analytics.EarnProductAnalytics
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.vault.impl.product.vaultMarketKey

internal val VAULT_ANALYTICS = EarnProductAnalytics(category = "Vault", product = "Vault")

/** Several vaults share the Vault product name, so an event about a vault names the vault and its network */
internal fun vaultAnalytics(params: EarnProduct.Params): EarnProductAnalytics {
    val key = params.vaultMarketKey() ?: return VAULT_ANALYTICS
    return VAULT_ANALYTICS.copy(
        params = mapOf(
            VAULT to key.vaultId,
            // The backend matches a market to a wallet currency by this id, so it is the network the backend names
            NETWORK to params.currency.network.rawId,
        ),
    )
}

private const val VAULT = "Vault"
private const val NETWORK = "Network"