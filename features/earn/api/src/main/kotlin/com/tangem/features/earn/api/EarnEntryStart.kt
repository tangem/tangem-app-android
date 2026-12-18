package com.tangem.features.earn.api

import com.tangem.domain.models.earn.EarnProductId

sealed interface EarnEntryStart {

    /** Only for the For You card when Lending or Vault won: opens Info of the active product, else the picker. */
    data object Auto : EarnEntryStart

    data class Picker(val preselected: EarnProductId? = null) : EarnEntryStart

    data class Info(val productId: EarnProductId) : EarnEntryStart

    /** Info of [productId] when it holds a position, else the picker with it chosen */
    data class Product(val productId: EarnProductId) : EarnEntryStart

    data class Flow(val productId: EarnProductId, val actionId: String) : EarnEntryStart

    data class FinishedTx(val transactionId: String) : EarnEntryStart
}