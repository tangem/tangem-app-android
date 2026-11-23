package com.tangem.domain.yield.supply.status

import arrow.core.Either
import arrow.core.right
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.isJoint
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.YieldSupplyBalanceFetcher

/**
 * Refreshes the Yield Module statuses of the given tokens as part of a balance update.
 */
class YieldModuleStatusContributionFetcher(
    private val yieldModuleStatusFetcher: YieldModuleStatusFetcher,
) : YieldSupplyBalanceFetcher {

    override suspend fun fetch(
        userWalletId: UserWalletId,
        currencies: Collection<CryptoCurrency>,
    ): Either<Throwable, Unit> {
        // A joint account is a Safe contract and owns no Yield Module
        val tokens = currencies
            .filterIsInstance<CryptoCurrency.Token>()
            .filterNotTo(hashSetOf()) { it.isJoint }

        if (tokens.isEmpty()) return Unit.right()

        return yieldModuleStatusFetcher(
            params = YieldModuleStatusFetcher.Params(userWalletId = userWalletId, tokens = tokens),
        )
    }
}