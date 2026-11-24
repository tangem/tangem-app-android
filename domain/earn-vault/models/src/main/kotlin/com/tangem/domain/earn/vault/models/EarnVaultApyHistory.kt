package com.tangem.domain.earn.vault.models

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import java.math.BigDecimal

enum class EarnVaultApyPeriod { ONE_MONTH, THREE_MONTHS, SIX_MONTHS }

/**
 * @property points     one per day, oldest first
 * @property averageApy null when the period has no point
 */
data class EarnVaultApyHistory(
    val points: List<EarnVaultApyPoint>,
    val averageApy: BigDecimal?,
    val asOf: Instant,
    val isStale: Boolean,
)

data class EarnVaultApyPoint(
    val date: LocalDate,
    val apy: BigDecimal,
)