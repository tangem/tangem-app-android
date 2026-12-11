package com.tangem.feature.referral.mainbutton.model

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.Router
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.feature.referral.api.ReferralFeatureEntry
import com.tangem.feature.referral.api.ReferralFeatureToggles
import com.tangem.feature.referral.mainbutton.ReferralAwardProvider
import com.tangem.feature.referral.mainbutton.ReferralButtonAnimationStore
import com.tangem.feature.referral.mainbutton.ReferralWalletAvailability
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LongParameterList")
@ModelScoped
internal class ReferralMainButtonModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val referralAwardProvider: ReferralAwardProvider,
    private val referralFeatureToggles: ReferralFeatureToggles,
    private val referralWalletAvailability: ReferralWalletAvailability,
    private val animationStore: ReferralButtonAnimationStore,
    userWalletsListRepository: UserWalletsListRepository,
) : Model() {

    val uiState: StateFlow<ReferralMainButtonUM>
        field = MutableStateFlow<ReferralMainButtonUM>(ReferralMainButtonUM.Hidden)

    val isVisible: StateFlow<Boolean> = uiState
        .map { it is ReferralMainButtonUM.Shown }
        .stateIn(scope = modelScope, started = SharingStarted.Eagerly, initialValue = false)

    private var shownWalletId: UserWalletId? = null

    init {
        userWalletsListRepository.selectedUserWallet
            .map { wallet ->
                wallet?.walletId?.takeIf {
                    referralFeatureToggles.isMainButtonEnabled && referralWalletAvailability.isAvailable(wallet)
                }
            }
            .distinctUntilChanged()
            .transformLatest { walletId ->
                shownWalletId = walletId
                if (walletId == null) {
                    emit(ReferralMainButtonUM.Hidden)
                    return@transformLatest
                }

                emit(createShownState(animationText = null))
                // Superseded by transformLatest when the user switches wallets, so a stale answer never animates
                loadAnimationText(walletId)?.let { emit(createShownState(animationText = it)) }
            }
            .onEach { uiState.value = it }
            .launchIn(modelScope)
    }

    private suspend fun loadAnimationText(walletId: UserWalletId): TextReference? {
        val award = referralAwardProvider.getAward(walletId)
        if (award == null || award <= 0 || !animationStore.isAnimationDue()) return null

        return resourceReference(id = R.string.main_referral_button_title, formatArgs = wrappedList("$$award"))
    }

    private fun createShownState(animationText: TextReference?) = ReferralMainButtonUM.Shown(
        animationText = animationText,
        onClick = ::onClick,
        onAnimationStarted = ::onAnimationStarted,
    )

    private fun onClick() {
        val walletId = shownWalletId ?: return
        router.push(ReferralFeatureEntry(userWalletId = walletId, source = AnalyticsParam.ScreensSources.Main))
    }

    private fun onAnimationStarted() {
        modelScope.launch { animationStore.markAnimationShown() }
        uiState.update { state ->
            if (state is ReferralMainButtonUM.Shown) state.copy(animationText = null) else state
        }
    }
}