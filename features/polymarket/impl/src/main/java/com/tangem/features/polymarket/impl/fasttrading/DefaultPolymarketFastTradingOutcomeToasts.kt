package com.tangem.features.polymarket.impl.fasttrading

import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWalletId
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
        ) { presence, selectedWallet ->
            if (presence.isShown) null else presence.userWalletId ?: selectedWallet?.walletId
        }
            .distinctUntilChanged()
            .flatMapLatest { walletId -> walletId?.let(::observeOutcomes) ?: emptyFlow() }
            .mapNotNull { (walletId, outcome) -> toastOf(walletId, outcome) }
    }

    private fun observeOutcomes(
        userWalletId: UserWalletId,
    ): Flow<Pair<UserWalletId, PolymarketSessionKeyOperationOutcome>> = observeOperationState(userWalletId)
        .map { state -> state.finished }
        .distinctUntilChanged()
        .filterNotNull()
        .map { outcome -> userWalletId to outcome }

    private fun toastOf(userWalletId: UserWalletId, outcome: PolymarketSessionKeyOperationOutcome): SnackbarMessage? {
        val toast = PolymarketSessionKeyMessagesFactory.create(outcome)
        acknowledgeOutcome(userWalletId, outcome.id)
        if (toast == null) return null
        if (outcome.request is PolymarketSessionKeyOperationRequest.ActivateSigned) {
            onboardingFastTrading.reportFailure(userWalletId)
            return null
        }
        return toast
    }
}