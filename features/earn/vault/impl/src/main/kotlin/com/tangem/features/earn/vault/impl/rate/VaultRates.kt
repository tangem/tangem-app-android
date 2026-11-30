package com.tangem.features.earn.vault.impl.rate

import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.product.DefaultEarnProjection
import com.tangem.features.earn.product.api.product.EarnProjection
import java.math.BigDecimal
import java.math.MathContext

internal fun beforeFee(apy: BigDecimal, performanceFee: BigDecimal): BigDecimal =
    if (apy > BigDecimal.ZERO && performanceFee < BigDecimal.ONE) {
        apy.divide(BigDecimal.ONE - performanceFee, MathContext.DECIMAL64)
    } else {
        apy
    }

internal fun EarnVaultMarket.displayedRate(): EarnProductRate? =
    currentApy?.let { EarnProductRate(fraction = beforeFee(it, performanceFee), type = EarnRateType.APY) }

internal fun EarnVaultMarket.projection(): EarnProjection? = projectionApy?.let(::DefaultEarnProjection)