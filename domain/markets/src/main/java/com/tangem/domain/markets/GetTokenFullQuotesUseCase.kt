package com.tangem.domain.markets

import arrow.core.Either
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.repositories.MarketsTokenRepository
import com.tangem.domain.models.currency.CryptoCurrency

class GetTokenFullQuotesUseCase(
    private val marketsTokenRepository: MarketsTokenRepository,
) {
    suspend operator fun invoke(
        appCurrency: AppCurrency,
        tokenId: CryptoCurrency.RawID,
        tokenSymbol: String,
        keepMissingChanges: Boolean = false,
    ): Either<Unit, TokenQuotes> {
        return Either.catch {
            marketsTokenRepository.getTokenQuotes(
                fiatCurrencyCode = appCurrency.code,
                tokenId = tokenId,
                tokenSymbol = tokenSymbol,
                keepMissingChanges = keepMissingChanges,
            )
        }.mapLeft {}
    }
}