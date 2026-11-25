package com.tangem.domain.express.models

import com.tangem.domain.models.currency.CryptoCurrency
import java.math.BigDecimal

/**
 * An express exchange (swap) operation, independent of how it is presented in the transaction history.
 *
 * Minimal set for now; extend as more of the express deal is needed.
 *
 * @property txId The express operation id.
 * @property status The current exchange status.

 * @property provider The provider behind the deal; `null` if not resolved.
 * @property providerId Id of the provider as the deal reports it. Unlike [provider] it is there even when the provider
 *  is not in the local table.
 * @property payinHash On-chain hash of the pay-in (from-side) leg, if known.
 * @property payoutHash On-chain hash of the payout (to-side) leg, if known.
 * @property fromAddress Address the `from` assets were taken from (the user's own source address).
 * @property payoutAddress Address that received the `to` assets — the user's own address for a regular swap, an
 *  external one for a send-and-swap.
 * @property refundAddress Address the provider refunds to on a failed deal; `null` when the deal names none.
 * @property fromAsset The asset sent.
 * @property toAsset The asset received.
 * @property externalTxUrl The provider's page for this deal (tracking / refund / KYC); `null` when the provider
 *  supplies none (CEX only).
 * @property externalTxId The provider-side id of this deal; `null` when the provider supplies none.
 * @property payinAddress Provider deposit address the pay-in was sent to — the per-deal discriminator for the
 *  heuristic on-chain match of the outgoing (pay-in) leg.
 * @property updatedAtMillis Last status-update timestamp (ms since epoch). Bounds the refund heuristic time

 */
data class ExchangeTransaction(
    val txId: String,
    val status: ExpressExchangeStatus,
    val createdAtMillis: Long,
    val provider: ExpressProvider?,
    val providerId: String,
    val payinHash: String?,
    val payoutHash: String?,
    val fromAddress: String,
    val payoutAddress: String,
    val refundAddress: String?,
    val fromAsset: ExpressTransactionAsset,
    val toAsset: ExpressTransactionAsset,
    val externalTxUrl: String?,
    val externalTxId: String?,
    val payinAddress: String,
    val updatedAtMillis: Long,
    val refundAssetId: ExpressAsset.ID?,
    val refundCurrency: CryptoCurrency?,

    val fromAmount: BigDecimal,
    val toAmount: BigDecimal,
    val toActualAmount: BigDecimal?,
)