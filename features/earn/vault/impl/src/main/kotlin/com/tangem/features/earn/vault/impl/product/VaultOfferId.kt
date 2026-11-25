package com.tangem.features.earn.vault.impl.product

import com.tangem.domain.models.earn.EarnProductId

internal const val VAULT_PRODUCT_KEY = "vault"

internal fun vaultOfferId(vaultId: String): EarnProductId = EarnProductId.offer(VAULT_PRODUCT_KEY, vaultId)