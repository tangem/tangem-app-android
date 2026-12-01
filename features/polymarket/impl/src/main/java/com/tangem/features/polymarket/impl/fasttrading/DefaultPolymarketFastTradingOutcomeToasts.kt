package com.tangem.features.polymarket.impl.fasttrading

import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationOutcome
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.domain.polymarket.usecase.AcknowledgePolymarketSessionKeyOutcomeUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSessionKeyOperationStateUseCase
import com.tangem.features.polymarket.api.PolymarketFastTradingOutcomeToasts
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.fasttrading.model.PolymarketSessionKeyMessagesFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DefaultPolymarketFastTradingOutcomeToasts @Inject constructor(
    private val featureToggles: PolymarketFeatureToggles,
    private val presentedWallets: PolymarketPresentedWallets,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val observeOperationState: ObservePolymarketSessionKeyOperationStateUseCase,
    private val acknowledgeOutcome: AcknowledgePolymarketSessionKeyOutcomeUseCase,
    private val onboardingFastTrading: PolymarketOnboardingFastTradingHandover,
) : PolymarketFastTradingOutcomeToasts {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(): Flow<SnackbarMessage> {
        if (!featureToggles.isPolymarketFastOrdersEnabled) return emptyFlow()

        return combine(
            presentedWallets.presence,
            userWalletsListRepository.selectedUserWallet,
            ::targetOf,
        )
            .distinctUntilChanged()
            .flatMapLatest { target -> target?.let(::observeOutcomes) ?: emptyFlow() }
            .mapNotNull { (walletId, outcome) -> toastOf(walletId, outcome) }
    }

    private fun targetOf(presence: PolymarketPresence, selectedWallet: UserWallet?): Target? = when {
        presence.isShown -> null
        presence.userWalletId != null -> Target(userWalletId = presence.userWalletId, isHeldOutcomeShown = true)
        selectedWallet != null -> Target(userWalletId = selectedWallet.walletId, isHeldOutcomeShown = false)
        else -> null
    }

    private fun observeOutcomes(target: Target): Flow<Pair<UserWalletId, PolymarketSessionKeyOperationOutcome>> {
        val outcomes = observeOperationState(target.userWalletId)
            .map { state -> state.finished }
            .distinctUntilChanged()
            .drop(if (target.isHeldOutcomeShown) 0 else 1)
            .filterNotNull()
        val isUnlocked = userWalletsListRepository.userWallets
            .map { wallets -> wallets?.firstOrNull { it.walletId == target.userWalletId }?.isLocked == false }
            .distinctUntilChanged()
        return combine(outcomes, isUnlocked) { outcome, unlocked -> outcome.takeIf { unlocked } }
            .filterNotNull()
            .distinctUntilChanged()
            .map { outcome -> target.userWalletId to outcome }
    }

    private fun toastOf(userWalletId: UserWalletId, outcome: PolymarketSessionKeyOperationOutcome): SnackbarMessage? {
        if (!acknowledgeOutcome(userWalletId, outcome.id)) return null
        val toast = PolymarketSessionKeyMessagesFactory.create(outcome) ?: return null
        if (outcome.request is PolymarketSessionKeyOperationRequest.ActivateSigned) {
            onboardingFastTrading.reportFailure(userWalletId)
            return null
        }
        return toast
    }

    private data class Target(val userWalletId: UserWalletId, val isHeldOutcomeShown: Boolean)
}