package com.tangem.features.earn.yield.impl

import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.yield.supply.usecase.YieldSupplyApyFlowUseCase
import com.tangem.features.earn.api.overview.EarnBadgeAccent
import com.tangem.features.earn.product.api.product.EarnRateEntry
import com.tangem.features.earn.product.api.product.EarnRateSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Yield Mode of tokens: a rate and a click route without a product of its own. */
internal class YieldModeRateSource @Inject constructor(
    private val accountStatusListSupplier: SingleAccountStatusListSupplier,
    private val yieldSupplyApyFlowUseCase: YieldSupplyApyFlowUseCase,
    private val mapper: YieldModeRateMapper,
) : EarnRateSource {

    override val id: EarnProductId = EarnProductId("yield_mode")

    override val rank: Int = 3

    override val badgeAccent: EarnBadgeAccent = EarnBadgeAccent.Success

    override fun rates(userWalletId: UserWalletId): Flow<Map<CryptoCurrency.ID, EarnRateEntry>> = combine(
        // Yield Mode of a joint account is not entered from Earn: its route leads to the flow of a single signer
        flow = accountStatusListSupplier(userWalletId).map { it.flattenPersonalCurrencies() },
        flow2 = yieldSupplyApyFlowUseCase(),
    ) { statuses, apyByKey ->
        statuses.mapNotNull { status ->
            mapper.entry(userWalletId, status, apyByKey)?.let { entry -> status.currency.id to entry }
        }.toMap()
    }
}