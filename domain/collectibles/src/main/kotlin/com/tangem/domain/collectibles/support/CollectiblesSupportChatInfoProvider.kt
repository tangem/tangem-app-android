package com.tangem.domain.collectibles.support

import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.flow.CollectiblesActiveTxsSupplier
import com.tangem.domain.collectibles.models.CollectibleActiveTx
import com.tangem.domain.feedback.models.SupportChatInfoProvider
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * The Packs block of the support chat logs. Ids go in full: support looks the purchase up by its backend `txId`.
 *
 * The `subject` is the `txId` of the failed purchase the chat was opened from, written as is.
 */
class CollectiblesSupportChatInfoProvider @Inject constructor(
    private val accountStatusSupplier: CollectiblesAccountStatusSupplier,
    private val activeTxsSupplier: CollectiblesActiveTxsSupplier,
) : SupportChatInfoProvider {

    override suspend fun getInfo(userWalletId: UserWalletId, subject: String?): String {
        val status = withTimeoutOrNull(READ_TIMEOUT_MILLIS) { accountStatusSupplier(userWalletId).firstOrNull() }
        val purchases = withTimeoutOrNull(READ_TIMEOUT_MILLIS) { activeTxsSupplier(userWalletId).firstOrNull() }

        return buildList {
            add("Packs account state" to describeState(status))
            add("Packs vault address" to (status?.balance?.vaultAddress ?: NOT_LOADED))
            add("Packs vault USDC account" to (status?.balance?.ataAddress ?: NOT_LOADED))
            subject?.let { add("Packs failed pack opening" to it) }
            when {
                purchases == null -> add(UNFINISHED_PURCHASE to NOT_LOADED)
                purchases.isEmpty() -> add(UNFINISHED_PURCHASE to NONE)
                else -> purchases.forEach { add(UNFINISHED_PURCHASE to describePurchase(it)) }
            }
        }.joinToString(separator = "\n") { (key, value) -> "$key: $value" }
    }

    /** The same values as the iOS logs, so support reads one vocabulary. */
    private fun describeState(status: CollectiblesAccountStatusValue?): String = when (status) {
        null -> "no account"
        is CollectiblesAccountStatusValue.Onboarded -> "ready"
        is CollectiblesAccountStatusValue.UpdateRequired -> "relink required"
        is CollectiblesAccountStatusValue.NotOnboarded -> "not onboarded"
        is CollectiblesAccountStatusValue.MissedDerivation -> "missed derivation"
        is CollectiblesAccountStatusValue.Loading -> "not loaded"
        is CollectiblesAccountStatusValue.Error.Unavailable -> "unavailable"
    }

    private fun describePurchase(tx: CollectibleActiveTx): String = listOfNotNull(
        "tx ${tx.txId}",
        tx.machineId?.let { "machine $it" },
        "status ${tx.status}",
    ).joinToString()

    private companion object {
        const val READ_TIMEOUT_MILLIS = 2_000L
        const val UNFINISHED_PURCHASE = "Packs unfinished purchase"
        const val NOT_LOADED = "[not loaded]"
        const val NONE = "[none]"
    }
}