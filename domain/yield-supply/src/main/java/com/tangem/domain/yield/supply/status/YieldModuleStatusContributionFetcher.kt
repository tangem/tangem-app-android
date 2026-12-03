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
    private val isJointAccountYieldModeEnabled: () -> Boolean,
) : YieldSupplyBalanceFetcher {

    override suspend fun fetch(
        userWalletId: UserWalletId,
        currencies: Collection<CryptoCurrency>,
    ): Either<Throwable, Unit> {
        // The Yield Module of a joint account belongs to its Safe and is read only while its Yield Mode is on
        val isJointIncluded = isJointAccountYieldModeEnabled()
        val tokens = currencies
            .filterIsInstance<CryptoCurrency.Token>()
            .filterNotTo(hashSetOf()) { it.isJoint && !isJointIncluded }

        if (tokens.isEmpty()) return Unit.right()

        return yieldModuleStatusFetcher(
            params = YieldModuleStatusFetcher.Params(userWalletId = userWalletId, tokens = tokens),
        )
    }
}