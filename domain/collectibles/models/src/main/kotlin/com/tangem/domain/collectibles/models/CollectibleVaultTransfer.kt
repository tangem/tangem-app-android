package com.tangem.domain.collectibles.models

import java.math.BigDecimal
import java.time.Instant

/** A confirmed USDC transfer into or out of the vault, as the chain reports it. [amount] is in USDC. */
data class CollectibleVaultTransfer(
    val txHash: String,
    val occurredAt: Instant,
    val isOutgoing: Boolean,
    val amount: BigDecimal,
    val counterpartyAddress: String,
)

/** @property nextCursor where the next, older page starts; `null` on the last page */
data class CollectibleVaultTransfersPage(
    val transfers: List<CollectibleVaultTransfer>,
    val nextCursor: String?,
)