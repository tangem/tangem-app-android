package com.tangem.data.collectibles.blockaid

import com.domain.blockaid.models.transaction.CheckTransactionResult
import com.domain.blockaid.models.transaction.TransactionData
import com.domain.blockaid.models.transaction.TransactionParams
import com.domain.blockaid.models.transaction.ValidationResult
import com.tangem.blockchain.extensions.decodeBase58
import com.tangem.blockchain.extensions.encodeBase64NoWrap
import com.tangem.domain.blockaid.BlockAidVerifier
import com.tangem.domain.collectibles.blockaid.BuybackBlockaidGate
import com.tangem.domain.collectibles.models.BuybackBlockaidVerdict
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

internal class DefaultBuybackBlockaidGate @Inject constructor(
    private val blockAidVerifier: BlockAidVerifier,
    private val featureToggles: CollectiblesFeatureToggles,
    private val dispatchers: CoroutineDispatcherProvider,
) : BuybackBlockaidGate {

    override suspend fun verify(ownerAddress: String, transaction: String): BuybackBlockaidVerdict {
        if (!featureToggles.isBuybackBlockaidValidationEnabled) return BuybackBlockaidVerdict.Unchecked

        val request = TransactionData(
            chain = SOLANA_CHAIN,
            // Blockaid's Solana scan expects the address as base64 of its base58-decoded bytes
            accountAddress = ownerAddress.decodeBase58()?.encodeBase64NoWrap() ?: ownerAddress,
            method = SOLANA_METHOD,
            domainUrl = null,
            params = TransactionParams.Solana(transactions = listOf(transaction)),
        )

        val result = withContext(dispatchers.io) {
            withTimeoutOrNull(BLOCKAID_TIMEOUT) { blockAidVerifier.verifyTransaction(data = request) }
        }
        if (result == null) {
            TangemLogger.e("Blockaid check of a buyback timed out")
            return BuybackBlockaidVerdict.Unchecked
        }

        return result.fold(
            ifLeft = { error ->
                TangemLogger.e("Blockaid check of a buyback did not run", error)
                BuybackBlockaidVerdict.Unchecked
            },
            ifRight = ::toVerdict,
        )
    }

    private fun toVerdict(result: CheckTransactionResult): BuybackBlockaidVerdict = when (result.validation) {
        ValidationResult.SAFE -> BuybackBlockaidVerdict.Safe
        ValidationResult.WARNING -> BuybackBlockaidVerdict.Warning(result.classification)
        ValidationResult.UNSAFE -> BuybackBlockaidVerdict.Malicious(result.classification)
        ValidationResult.FAILED_TO_VALIDATE -> BuybackBlockaidVerdict.Unchecked
    }

    private companion object {
        const val SOLANA_CHAIN = "mainnet"
        const val SOLANA_METHOD = "signTransaction"
        val BLOCKAID_TIMEOUT = 10.seconds
    }
}