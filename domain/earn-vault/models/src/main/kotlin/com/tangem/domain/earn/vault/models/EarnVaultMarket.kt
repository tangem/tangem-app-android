package com.tangem.domain.earn.vault.models

import kotlinx.datetime.Instant
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.time.Duration

/** A market is a vault on one network: the same vault may be offered on several networks */
data class EarnVaultMarketId(
    val vaultId: String,
    val networkId: String,
)

/**
 * APY and fees are fractions: `0.0509` is 5.09 %.
 *
 * @property currentApy          null together with [projectionApy] until the curator publishes its 7-day APY
 * @property wrappedTokenAddress the token a coin is wrapped into before the deposit when [isWrapNative]
 * @property withdrawalPeriod    how long a queued withdrawal waits for its payout
 * @property unitLock            how long the vault units of a deposit cannot be withdrawn
 * @property isStale             the backend could not refresh the market and returns the last known one
 */
data class EarnVaultMarket(
    val id: EarnVaultMarketId,
    val name: String,
    val risk: EarnVaultRisk,
    val token: EarnVaultToken,
    val vaultAddress: String,
    val isWrapNative: Boolean,
    val wrappedTokenAddress: String?,
    val wrapGasLimit: BigInteger?,
    val unwrapGasLimit: BigInteger?,
    val isGaslessDeposits: Boolean,
    val isApprovalResetRequired: Boolean,
    val currentApy: BigDecimal?,
    val projectionApy: BigDecimal?,
    val performanceFee: BigDecimal,
    val managementFee: BigDecimal,
    val curator: EarnVaultCurator,
    val description: String,
    val auditReportUrl: String,
    val withdrawalPeriod: Duration,
    val unitLock: Duration,
    val isDepositsEnabled: Boolean,
    val isWithdrawalsEnabled: Boolean,
    val asOf: Instant,
    val isStale: Boolean,
)

/** @property contractAddress null for the network's coin */
data class EarnVaultToken(
    val symbol: String,
    val contractAddress: String?,
    val decimals: Int,
)

data class EarnVaultCurator(
    val name: String,
    val url: String,
)

enum class EarnVaultRisk { LOW, MEDIUM, HIGH, UNKNOWN }