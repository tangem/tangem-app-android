package com.tangem.features.earn.vault.impl.contribution

import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.balance.BalanceContribution
import java.math.BigDecimal

internal data class VaultContribution(
    val amount: BigDecimal,
    override val source: StatusSource,
) : BalanceContribution {

    override fun totalDeltaCryptoAmount(): BigDecimal = amount
}