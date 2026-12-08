package com.tangem.domain.moneyaccount.usecase

import arrow.core.Either
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.NetworkStatus
import com.tangem.domain.models.quote.QuoteStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.networks.single.SingleNetworkStatusFetcher
import com.tangem.domain.networks.single.SingleNetworkStatusProducer
import com.tangem.domain.networks.single.SingleNetworkStatusSupplier
import com.tangem.domain.moneyaccount.currency.MoneyAccountCurrencyFactory
import com.tangem.domain.quotes.single.SingleQuoteStatusFetcher
import com.tangem.domain.quotes.single.SingleQuoteStatusProducer
import com.tangem.domain.quotes.single.SingleQuoteStatusSupplier
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class GetMoneyAccountBalanceUseCase(
    private val singleNetworkStatusFetcher: SingleNetworkStatusFetcher,
    private val singleNetworkStatusSupplier: SingleNetworkStatusSupplier,
    private val singleQuoteStatusFetcher: SingleQuoteStatusFetcher,
    private val singleQuoteStatusSupplier: SingleQuoteStatusSupplier,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        currency: MoneyAccountCurrency,
        token: CryptoCurrency.Token,
    ): Either<Throwable, MoneyAccountStatusValue.Balance> = Either.catch {
        coroutineScope {
            val networkStatus = async { fetchNetworkStatus(userWalletId, token) }
            val quote = async { fetchQuote(currency) }

            val verified = requireNotNull(networkStatus.await()) {
                "Money account network status is unavailable for $userWalletId"
            }

            val amount = requireNotNull(verified.amounts[token.id] as? NetworkStatus.Amount.Loaded) {
                "Money account balance is unavailable for $userWalletId"
            }

            val quoteData = quote.await()
            MoneyAccountStatusValue.Balance(
                cryptoAmount = amount.value,
                depositAddress = verified.address.defaultAddress.value,
                currencyCode = currency.code(),
                fiatRate = quoteData?.fiatRate,
                fiatRateUSD = quoteData?.fiatRateUSD,
            )
        }
    }

    private suspend fun fetchNetworkStatus(
        userWalletId: UserWalletId,
        token: CryptoCurrency.Token,
    ): NetworkStatus.Verified? {
        singleNetworkStatusFetcher(
            SingleNetworkStatusFetcher.Params(
                userWalletId = userWalletId,
                network = token.network,
                extraTokens = setOf(token),
            ),
        )

        val networkStatus = singleNetworkStatusSupplier.getSyncOrNull(
            params = SingleNetworkStatusProducer.Params(userWalletId = userWalletId, network = token.network),
        )

        return networkStatus?.value as? NetworkStatus.Verified
    }

    private suspend fun fetchQuote(currency: MoneyAccountCurrency): QuoteStatus.Data? {
        val rawCurrencyId = when (currency) {
            MoneyAccountCurrency.USD -> MoneyAccountCurrencyFactory.USD_TOKEN_ID
            MoneyAccountCurrency.EUR -> MoneyAccountCurrencyFactory.EUR_TOKEN_ID
        }
        singleQuoteStatusFetcher(SingleQuoteStatusFetcher.Params(rawCurrencyId = rawCurrencyId, appCurrencyId = null))

        val quoteStatus = singleQuoteStatusSupplier.getSyncOrNull(
            params = SingleQuoteStatusProducer.Params(rawCurrencyId = rawCurrencyId),
        )

        return quoteStatus?.value as? QuoteStatus.Data
    }

    private fun MoneyAccountCurrency.code(): String = when (this) {
        MoneyAccountCurrency.USD -> "USD"
        MoneyAccountCurrency.EUR -> "EUR"
    }
}