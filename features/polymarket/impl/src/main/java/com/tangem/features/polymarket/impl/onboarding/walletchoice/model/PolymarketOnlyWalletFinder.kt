package com.tangem.features.polymarket.impl.onboarding.walletchoice.model

import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import javax.inject.Inject

/** Finds the wallet Welcome goes on with when there is nothing to choose from. */
internal class PolymarketOnlyWalletFinder @Inject constructor(
    private val userWalletsListRepository: UserWalletsListRepository,
    private val getEligibleWalletsUseCase: GetPolymarketEligibleWalletsUseCase,
    private val onboardedStore: PolymarketOnboardedStore,
) {

    /** The user's only wallet, when it can hold a Predictions account; `null` means the wallet choice is needed */
    fun find(): UserWalletId? = userWalletsListRepository.userWallets.value
        ?.singleOrNull()
        ?.takeIf(getEligibleWalletsUseCase::isEligible)
        ?.walletId

    suspend fun isAdded(userWalletId: UserWalletId): Boolean = onboardedStore.isOnboardedSync(userWalletId)
}