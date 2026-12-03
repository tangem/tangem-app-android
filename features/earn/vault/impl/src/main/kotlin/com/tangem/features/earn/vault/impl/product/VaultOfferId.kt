package com.tangem.features.earn.vault.impl.product

import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.vault.impl.supplier.VaultMarketKey

internal const val VAULT_PRODUCT_KEY = "vault"

internal fun vaultOfferId(vaultId: String): EarnProductId = EarnProductId.offer(VAULT_PRODUCT_KEY, vaultId)

internal fun EarnProduct.Params.vaultMarketKey(): VaultMarketKey? {
    val vaultId = productId.variant?.takeIf { productId.productKey == VAULT_PRODUCT_KEY } ?: return null
    return VaultMarketKey(currencyId = currency.id, vaultId = vaultId)
}