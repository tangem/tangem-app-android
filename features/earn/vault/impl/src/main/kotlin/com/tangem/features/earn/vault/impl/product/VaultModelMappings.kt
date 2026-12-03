package com.tangem.features.earn.vault.impl.product

import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.earn.vault.models.EarnVaultRisk
import com.tangem.features.earn.product.api.product.EarnRisk
import java.math.BigDecimal
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.DurationUnit

internal val EarnVaultPosition.isHeld: Boolean
    get() = balance > BigDecimal.ZERO || pendingWithdraw > BigDecimal.ZERO

/** Funds still being withdrawn stay part of the position until they arrive in the wallet */
internal val EarnVaultPosition.totalBalance: BigDecimal
    get() = balance + pendingWithdraw

internal fun EarnVaultRisk.toEarnRisk(): EarnRisk? = when (this) {
    EarnVaultRisk.LOW -> EarnRisk.Low
    EarnVaultRisk.MEDIUM -> EarnRisk.Medium
    EarnVaultRisk.HIGH -> EarnRisk.High
    EarnVaultRisk.UNKNOWN -> null
}

/** Rounded up so that a payout or an unlock is never promised earlier than the vault allows */
internal fun Duration.toWholeHoursUp(): Int = ceil(toDouble(DurationUnit.HOURS)).toInt()

internal fun Duration.toWholeDaysUp(): Int = ceil(toDouble(DurationUnit.DAYS)).toInt()

internal fun Duration.toWholeMinutesUp(): Int = ceil(toDouble(DurationUnit.MINUTES)).toInt()