package com.tangem.features.tokenreceive.helper

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tokens.repository.CurrencyChecksRepository
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import javax.inject.Inject

internal class GetReceiveHelperReserveUseCase @Inject constructor(
    private val currencyChecksRepository: CurrencyChecksRepository,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    suspend operator fun invoke(userWalletId: UserWalletId, currency: CryptoCurrency): BigDecimal? {
        if (currency !is CryptoCurrency.Coin || currency.network.toBlockchain() !in reserveBlockchains) return null

        return withContext(dispatchers.io) {
            runSuspendCatching { currencyChecksRepository.getReserveAmount(userWalletId, currency.network) }
                .onFailure { TangemLogger.e("Receive helper failed to read the account reserve", it) }
                .getOrNull()
        }
    }

    private companion object {
        val reserveBlockchains = setOf(Blockchain.XRP, Blockchain.Stellar, Blockchain.StellarTestnet)
    }
}