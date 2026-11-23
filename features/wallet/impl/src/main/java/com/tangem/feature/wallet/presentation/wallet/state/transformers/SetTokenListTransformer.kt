package com.tangem.feature.wallet.presentation.wallet.state.transformers

import com.tangem.common.ui.tokens.TokenConverterParams
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.jointaccount.model.JointPendingOperation
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.feature.wallet.child.wallet.model.intents.WalletClickIntents
import com.tangem.feature.wallet.presentation.wallet.state.model.*
import com.tangem.feature.wallet.presentation.wallet.state.transformers.converter.*
import com.tangem.feature.wallet.presentation.wallet.state.utils.createWalletActionButtons
import com.tangem.feature.wallet.presentation.wallet.state.utils.enableButtons
import com.tangem.features.earn.api.overview.EarnOverviews
import com.tangem.features.polymarket.api.walletblock.PolymarketWalletBlockUM
import com.tangem.features.tangempay.entity.TangemPayMainUM
import com.tangem.features.moneyaccount.main.entity.MoneyAccountMainUM
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal

@Suppress("LongParameterList")
internal class SetTokenListTransformer(
    private val params: TokenConverterParams,
    private val userWallet: UserWallet,
    private val appCurrency: AppCurrency,
    private val clickIntents: WalletClickIntents,
    private val yieldSupplyApyMap: Map<String, BigDecimal> = emptyMap(),
    private val earnOverviews: EarnOverviews = EarnOverviews.Empty,
    private val shouldShowMainPromo: Boolean,
    private val isAccountsModeEnabled: Boolean,
    private val isHotBackedUp: Boolean? = null,
    private val jointPendingOperations: List<JointPendingOperation> = emptyList(),
    private val isRedesignedAccountRowsEnabled: Boolean = false,
    @RemoveWithToggle(toggleName = "AND_18671_REDESIGNED_TOKEN_ROWS_ENABLED", description = "Inline true")
    private val isRedesignedTokenRowsEnabled: Boolean = false,
    private val isTangemPayGroupEnabled: Boolean = false,
    private val isMoneyAccountYieldModeEnabled: Boolean = false,
) : WalletStateTransformer(userWallet.walletId) {

    private val tangemPayConverter by lazy {
        TangemPayMainBlockConverter(tangemPayClickIntents = clickIntents)
    }

    private val moneyAccountConverter by lazy {
        MoneyAccountMainBlockConverter(
            moneyAccountIntents = clickIntents,
            isYieldModeEnabled = isMoneyAccountYieldModeEnabled,
        )
    }

    private val polymarketConverter by lazy {
        PolymarketWalletBlockConverter(appCurrency = appCurrency, clickIntents = clickIntents)
    }

    override fun transform(prevState: WalletState): WalletState {
        return when (prevState) {
            is WalletState.MultiCurrency.Content -> {
                prevState.copy(
                    walletCardState = prevState.walletCardState.toLoadedState(),
                    tokensListState = prevState.tokensListState.toLoadedState(),
                    tangemPayMainUM = prevState.tangemPayMainUM.toLoadedState(),
                    moneyAccountMainUM = prevState.moneyAccountMainUM.toLoadedMoneyAccountState(),
                    polymarketWalletBlockUM = predictionBlockState(),
                    buttons = prevState.enableButtons(),
                )
            }
            is WalletState.MultiCurrency.Locked -> {
                TangemLogger.w("Impossible to load tokens list for locked wallet")
                prevState
            }
            is WalletState.SingleCurrency,
            -> {
                TangemLogger.w("Impossible to load tokens list for single-currency wallet")
                prevState
            }
        }
    }

    override fun transform(walletUM: WalletUM): WalletUM {
        return when (walletUM) {
            is WalletUM.Content -> {
                val tokensListUM = toLoadedState()
                val isTokensEmpty = !hasPersonalCurrencies()
                val areActionsAvailable = getTotalFiatBalance().areActionsAvailable()
                val tangemPayMainUM = walletUM.tangemPayMainUM.toLoadedState()
                val moneyAccountMainUM = walletUM.moneyAccountMainUM.toLoadedMoneyAccountState()
                walletUM.copy(
                    walletsBalanceUM = walletUM.walletsBalanceUM.toLoadedState2(),
                    tangemPayMainUM = tangemPayMainUM,
                    moneyAccountMainUM = moneyAccountMainUM,
                    tangemPayGroupUM = tangemPayGroupState(tangemPayMainUM, moneyAccountMainUM),
                    polymarketWalletBlockUM = predictionBlockState(),
                    tokensListUM = tokensListUM,
                    areActionsAvailable = areActionsAvailable,
                    buttons = createWalletActionButtons(
                        userWallet = userWallet,
                        clickIntents = clickIntents,
                        isAddFundsEnabled = !isTokensEmpty,
                        isSwapEnabled = !isTokensEmpty && areActionsAvailable,
                        isTransferEnabled = !isTokensEmpty,
                    ),
                )
            }
            is WalletUM.Locked -> {
                TangemLogger.w("Impossible to load tokens list for locked wallet")
                walletUM
            }
        }
    }

    private fun hasPersonalCurrencies(): Boolean = when (params) {
        is TokenConverterParams.Account -> params.accountList.flattenPersonalCurrencies().isNotEmpty()
        is TokenConverterParams.Wallet -> params.tokenList.flattenCurrencies().isNotEmpty()
    }

    private fun getTotalFiatBalance(): TotalFiatBalance = when (params) {
        is TokenConverterParams.Account -> params.accountList.totalFiatBalance
        is TokenConverterParams.Wallet -> params.tokenList.totalFiatBalance
    }

    private fun TotalFiatBalance.areActionsAvailable(): Boolean =
        (this as? TotalFiatBalance.Loaded)?.source != StatusSource.ONLY_CACHE

    private fun WalletCardState.toLoadedState(): WalletCardState {
        val fiatBalance = when (params) {
            is TokenConverterParams.Account -> params.accountList.totalFiatBalance
            is TokenConverterParams.Wallet -> params.tokenList.totalFiatBalance
        }
        return MultiWalletCardStateConverter(
            fiatBalance = fiatBalance,
            selectedWallet = userWallet,
            appCurrency = appCurrency,
            isHotBackedUp = isHotBackedUp,
        ).convert(value = this)
    }

    private fun WalletBalanceUM.toLoadedState2(): WalletBalanceUM {
        val fiatBalance = when (params) {
            is TokenConverterParams.Account -> params.accountList.totalFiatBalance
            is TokenConverterParams.Wallet -> params.tokenList.totalFiatBalance
        }
        return MultiWalletBalanceUMTransformer(
            fiatBalance = fiatBalance,
            appCurrency = appCurrency,
        ).transform(prevState = this)
    }

    private fun WalletTokensListState.toLoadedState(): WalletTokensListState {
        return TokenListStateConverter(
            params = params,
            selectedWallet = userWallet,
            appCurrency = appCurrency,
            clickIntents = clickIntents,
            yieldModuleApyMap = yieldSupplyApyMap,
            earnOverviews = earnOverviews,
            shouldShowMainPromo = shouldShowMainPromo,
        ).convert(value = this)
    }

    private fun TangemPayMainUM.toLoadedState(): TangemPayMainUM {
        val paymentAccountStatus = when (params) {
            is TokenConverterParams.Account -> params.accountList.accountStatuses
                .filterIsInstance<AccountStatus.Payment>()
                .firstOrNull()
            is TokenConverterParams.Wallet -> return TangemPayMainUM.Empty
        } ?: return this

        return tangemPayConverter.convert(paymentAccountStatus)
    }

    private fun MoneyAccountMainUM.toLoadedMoneyAccountState(): MoneyAccountMainUM {
        val moneyAccountStatus = when (params) {
            is TokenConverterParams.Account -> params.accountList.accountStatuses
                .filterIsInstance<AccountStatus.Money>()
                .firstOrNull()
            is TokenConverterParams.Wallet -> return MoneyAccountMainUM.Empty
        } ?: return this

        return moneyAccountConverter.convert(moneyAccountStatus)
    }

    private fun tangemPayGroupState(
        tangemPayMainUM: TangemPayMainUM,
        moneyAccountMainUM: MoneyAccountMainUM,
    ): TangemPayGroupUM {
        if (!isTangemPayGroupEnabled || params !is TokenConverterParams.Account) return TangemPayGroupUM.Hidden
        val accountStatuses = params.accountList.accountStatuses
        return TangemPayGroupConverter(
            expandedAccounts = params.expandedAccounts,
            clickIntents = clickIntents,
        ).convert(
            paymentStatus = accountStatuses.filterIsInstance<AccountStatus.Payment>().firstOrNull(),
            moneyStatus = accountStatuses.filterIsInstance<AccountStatus.Money>().firstOrNull(),
            tangemPayMainUM = tangemPayMainUM,
            moneyAccountMainUM = moneyAccountMainUM,
        )
    }

    private fun predictionBlockState(): PolymarketWalletBlockUM {
        val predictionAccountStatus = when (params) {
            is TokenConverterParams.Account -> params.accountList.accountStatuses
                .filterIsInstance<AccountStatus.Prediction>()
                .firstOrNull()
            is TokenConverterParams.Wallet -> return PolymarketWalletBlockUM.Hidden
        } ?: return PolymarketWalletBlockUM.Hidden

        return polymarketConverter.convert(predictionAccountStatus)
    }

    private fun toLoadedState(): WalletTokensListUM {
        if (params !is TokenConverterParams.Account) {
            return WalletTokensListUM.Empty(
                onEmptyClick = {
                    clickIntents.onAssetsDiscoveryManageClick(userWallet.walletId)
                },
            )
        }

        return WalletTokensListUMConverter(
            selectedWallet = userWallet,
            appCurrency = appCurrency,
            clickIntents = clickIntents,
            yieldModuleApyMap = yieldSupplyApyMap,
            earnOverviews = earnOverviews,
            shouldShowMainPromo = shouldShowMainPromo,
            isAccountsModeEnabled = isAccountsModeEnabled,
            expandedAccounts = params.expandedAccounts,
            jointPendingOperations = jointPendingOperations,
            isRedesignedAccountRowsEnabled = isRedesignedAccountRowsEnabled,
            isRedesignedTokenRowsEnabled = isRedesignedTokenRowsEnabled,
        ).convert(value = params.accountList)
    }
}