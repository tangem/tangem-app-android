package com.tangem.features.earn.product.api.session

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.datetime.Instant
import java.math.BigDecimal

/** Returns `null` for an id the product does not own or an operation it cannot show. Must not throw. */
interface EarnFinishedTxLoader {

    suspend fun load(params: Params): EarnFinishedTx?

    data class Params(
        val userWalletId: UserWalletId,
        val currency: CryptoCurrency,
        val transactionId: String,
    )
}

/** Without [timestamp] a result that has no subtitle of its own is shown without one. */
data class EarnFinishedTx(
    val productId: EarnProductId,
    val status: EarnTxStatus,
    val result: EarnResult,
    val explorerHash: String?,
    val amount: BigDecimal,
    val timestamp: Instant?,
)