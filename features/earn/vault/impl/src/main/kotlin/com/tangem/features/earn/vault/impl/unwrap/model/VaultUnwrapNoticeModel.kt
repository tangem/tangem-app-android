package com.tangem.features.earn.vault.impl.unwrap.model

import com.tangem.common.ui.amountScreen.utils.getFiatString
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.format.bigdecimal.BigDecimalFormatConstants
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.earn.vault.EarnVaultUnwrapDismissStore
import com.tangem.domain.models.wallet.isHotWallet
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.yield.supply.YieldSupplyWrappedNativeFactory
import com.tangem.features.earn.api.EarnFeatureEntry
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.api.EarnUnwrapNoticeComponent
import com.tangem.features.earn.vault.impl.product.VaultUnwrapTexts
import com.tangem.features.earn.vault.impl.product.vaultOfferId
import com.tangem.features.earn.vault.impl.session.VaultFees
import com.tangem.features.earn.vault.impl.session.VaultUnwrap
import com.tangem.features.earn.vault.impl.session.WRAPPED_SYMBOL
import com.tangem.features.earn.vault.impl.supplier.VaultFetcher
import com.tangem.features.earn.vault.impl.supplier.VaultSupplier
import com.tangem.features.earn.vault.impl.unwrap.VaultUnwrapCandidate
import com.tangem.features.earn.vault.impl.unwrap.VaultUnwrapNoticeRule
import com.tangem.features.earn.vault.impl.unwrap.fiatRate
import com.tangem.features.earn.vault.impl.unwrap.ui.state.VaultUnwrapNoticeUM
import com.tangem.features.earn.vault.impl.unwrap.unwrapCandidate
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class VaultUnwrapNoticeModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    vaultSupplier: VaultSupplier,
    private val vaultFetcher: VaultFetcher,
    private val fees: VaultFees,
    private val dismissStore: EarnVaultUnwrapDismissStore,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val wrappedNativeFactory: YieldSupplyWrappedNativeFactory,
    toggles: EarnFeatureToggles,
    private val router: Router,
) : Model() {

    private val params: EarnUnwrapNoticeComponent.Params = paramsContainer.require()

    private val iconConverter = CryptoCurrencyToIconStateConverter()

    val uiState: StateFlow<VaultUnwrapNoticeUM>
        field = MutableStateFlow<VaultUnwrapNoticeUM>(VaultUnwrapNoticeUM.Hidden)

    init {
        if (toggles.isGauntletVaultEnabled) {
            val snapshots = vaultSupplier(params.userWalletId)
                .shareIn(modelScope, SharingStarted.Eagerly, replay = 1)
            val candidates = snapshots
                .map { snapshot -> snapshot.unwrapCandidate(params.cryptoCurrency) }
                .distinctUntilChanged()
                .shareIn(modelScope, SharingStarted.Eagerly, replay = 1)
            val fiatRates = snapshots
                .map { snapshot -> snapshot.fiatRate(params.cryptoCurrency) }
                .distinctUntilChanged()

            refreshWhenPendingSettles(candidates)
            combine(
                flow = visibleCandidates(candidates),
                flow2 = fiatRates,
                flow3 = getSelectedAppCurrencyUseCase.invokeOrDefault(),
                flow4 = getBalanceHidingSettingsUseCase.isBalanceHidden(),
            ) { candidate, fiatRate, appCurrency, isBalanceHidden ->
                candidate?.let { visible ->
                    shown(
                        candidate = visible,
                        fiatRate = fiatRate,
                        appCurrency = appCurrency,
                        isBalanceHidden = isBalanceHidden,
                    )
                } ?: VaultUnwrapNoticeUM.Hidden
            }
                .onEach { uiState.value = it }
                .launchIn(modelScope)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun visibleCandidates(candidates: Flow<VaultUnwrapCandidate?>): Flow<VaultUnwrapCandidate?> =
        candidates.flatMapLatest { candidate ->
            if (candidate == null) {
                flowOf(null)
            } else {
                dismissStore.dismissedOwed(params.userWalletId, candidate.dismissKey)
                    .map { dismissed -> candidate.takeIfShown(dismissed) }
            }
        }

    private suspend fun VaultUnwrapCandidate.takeIfShown(dismissed: BigDecimal?): VaultUnwrapCandidate? {
        if (dismissed != null) followDismissal(dismissed)
        // A transaction still in the network may be the unwrap itself; neither case is worth a fee request
        if (owed.signum() <= 0 || hasPendingTx) return null

        val isShown = VaultUnwrapNoticeRule.isShown(owed = owed, cheapestFee = cheapestFee(), dismissedOwed = dismissed)
        if (!isShown) return null

        // Shown over a dismissal means more arrived since it was closed
        if (dismissed != null) dismissStore.forget(params.userWalletId, dismissKey)
        return this
    }

    /**
     * Unwrapped in part elsewhere: the lower amount is remembered, so the notice returns as soon as more arrives.
     * Nothing owed: the dismissal is dropped and the next payout shows the notice
     */
    private suspend fun VaultUnwrapCandidate.followDismissal(dismissed: BigDecimal) {
        when {
            owed.signum() <= 0 -> dismissStore.forget(params.userWalletId, dismissKey)
            owed < dismissed -> dismissStore.dismiss(params.userWalletId, dismissKey, owed)
        }
    }

    private suspend fun VaultUnwrapCandidate.cheapestFee(): BigDecimal? {
        val userWallet = getUserWalletUseCase(params.userWalletId).getOrNull() ?: return null
        return fees.cheapestUnwrapFee(userWallet, params.cryptoCurrency, unwrapGasLimit)
    }

    /** The unwrap may be the transaction that just settled: the backend's cached position would bring the notice back */
    private fun refreshWhenPendingSettles(candidates: Flow<VaultUnwrapCandidate?>) {
        candidates
            .map { candidate -> candidate?.hasPendingTx == true }
            .distinctUntilChanged()
            .runningFold(PendingChange(wasPending = false, isPending = false)) { previous, isPending ->
                PendingChange(wasPending = previous.isPending, isPending = isPending)
            }
            .filter { it.wasPending && !it.isPending }
            .onEach { refreshPositions() }
            .launchIn(modelScope)
    }

    private suspend fun refreshPositions() {
        vaultFetcher(VaultFetcher.Params(userWalletId = params.userWalletId, currency = params.cryptoCurrency))
            .onLeft { error -> TangemLogger.e("Vault positions not refreshed after a pending transaction", error) }
    }

    private fun shown(
        candidate: VaultUnwrapCandidate,
        fiatRate: BigDecimal?,
        appCurrency: AppCurrency,
        isBalanceHidden: Boolean,
    ): VaultUnwrapNoticeUM.Shown {
        val currency = params.cryptoCurrency
        val amount = candidate.owed.format { crypto(WRAPPED_SYMBOL, currency.decimals, ignoreSymbolPosition = true) }
        val fiat = fiatRate?.let { rate ->
            getFiatString(value = candidate.owed, rate = rate, appCurrency = appCurrency)
        }
        return VaultUnwrapNoticeUM.Shown(
            title = VaultUnwrapTexts.noticeTitle(WRAPPED_SYMBOL),
            description = VaultUnwrapTexts.noticeDescription(
                amount = amount.orMaskWithStars(isBalanceHidden),
                fiat = fiat?.orMaskWithStars(isBalanceHidden) ?: BigDecimalFormatConstants.EMPTY_BALANCE_SIGN,
                coinSymbol = currency.symbol,
                isHotWallet = getUserWalletUseCase(params.userWalletId).getOrNull()?.isHotWallet == true,
            ),
            icon = wrappedNativeFactory.create(currency.network)?.let(iconConverter::convert),
            onUnwrapClick = { openUnwrap(candidate) },
            onCloseClick = { dismiss(candidate) },
        )
    }

    private fun openUnwrap(candidate: VaultUnwrapCandidate) {
        router.push(
            EarnFeatureEntry(
                userWalletId = params.userWalletId,
                cryptoCurrency = params.cryptoCurrency,
                source = EarnFeatureEntry.Source.TokenPage,
                start = EarnFeatureEntry.Start.Flow(
                    productId = vaultOfferId(candidate.vaultId),
                    actionId = VaultUnwrap.id,
                ),
            ),
        )
    }

    private fun dismiss(candidate: VaultUnwrapCandidate) {
        uiState.value = VaultUnwrapNoticeUM.Hidden
        modelScope.launch { dismissStore.dismiss(params.userWalletId, candidate.dismissKey, candidate.owed) }
    }

    private data class PendingChange(val wasPending: Boolean, val isPending: Boolean)
}