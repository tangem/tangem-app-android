package com.tangem.features.earn.vault.impl.unwrap

import java.math.BigDecimal

internal object VaultUnwrapNoticeRule {

    /** Dust the cheapest fee would eat is not offered, and a closed notice returns only once more wrapped coin arrives */
    fun isShown(owed: BigDecimal, cheapestFee: BigDecimal?, dismissedOwed: BigDecimal?): Boolean {
        if (cheapestFee == null || owed <= cheapestFee) return false
        return dismissedOwed == null || owed > dismissedOwed
    }
}