package com.tangem.grow.datasource.earnvault.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [unavailable] are markets the backend could not compute and has no last known position for: the address may hold
 * one there.
 */
@Serializable
data class EarnVaultPositionsResponse(
    @SerialName("items")
    val items: List<EarnVaultPositionDto>,
    @SerialName("unavailable")
    val unavailable: List<EarnVaultUnavailableMarketDto> = emptyList(),
)

/**
 * [wrappedOwed] is the wrapped token vault flows left in the wallet, capped at its balance.
 * [isStale]: every figure but [earned] is the last known. [isEarnedStale]: [earned] is the last known; always true with
 * [isStale].
 */
@Serializable
data class EarnVaultPositionDto(
    @SerialName("vaultId")
    val vaultId: String,
    @SerialName("network")
    val network: String,
    @SerialName("balance")
    val balance: EarnVaultMoneyDto,
    @SerialName("pendingWithdraw")
    val pendingWithdraw: EarnVaultMoneyDto,
    @SerialName("earned")
    val earned: EarnVaultMoneyDto,
    @SerialName("wrappedOwed")
    val wrappedOwed: EarnVaultMoneyDto,
    @SerialName("unitsLockedUntil")
    val unitsLockedUntil: String?,
    @SerialName("asOf")
    val asOf: String,
    @SerialName("stale")
    val isStale: Boolean,
    @SerialName("earnedStale")
    val isEarnedStale: Boolean = false,
)

@Serializable
data class EarnVaultUnavailableMarketDto(
    @SerialName("vaultId")
    val vaultId: String,
    @SerialName("network")
    val network: String,
)

@Serializable
data class EarnVaultMoneyDto(
    @SerialName("amount")
    val amount: String,
    @SerialName("usd")
    val usd: String,
)