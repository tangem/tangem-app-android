package com.tangem.features.polymarket.impl.onboarding.walletchoice.model

import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

/** Decides what Welcome offers when it has no wallet yet: nothing, the user's only wallet, or a choice. */
internal class PolymarketOnlyWalletFinder @Inject constructor(
    private val userWalletsListRepository: UserWalletsListRepository,
    private val getEligibleWalletsUseCase: GetPolymarketEligibleWalletsUseCase,
    private val onboardedStore: PolymarketOnboardedStore,
) {

    suspend fun find(): WalletOffer {
        val eligibleWallets = getEligibleWalletsUseCase()
        val isOnlyWallet = userWalletsListRepository.userWallets.value?.size == 1

        return when {
            eligibleWallets.isEmpty() -> {
                TangemLogger.i("Wallet choice: no wallet is eligible for Predictions")
                WalletOffer.None
            }
            isOnlyWallet -> {
                val walletId = eligibleWallets.single().walletId
                WalletOffer.Only(userWalletId = walletId, isAdded = onboardedStore.isOnboardedSync(walletId))
            }
            else -> WalletOffer.Choice
        }
    }

    sealed interface WalletOffer {

        /** No wallet can hold a Predictions account */
        data object None : WalletOffer

        /** @param isAdded whether [userWalletId] already has an account */
        data class Only(val userWalletId: UserWalletId, val isAdded: Boolean) : WalletOffer

        data object Choice : WalletOffer
    }
}