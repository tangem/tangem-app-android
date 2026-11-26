package com.tangem.common.ui.markets.action

import com.tangem.common.ui.backup.BackupErrorWarningSender
import com.tangem.common.ui.bottomsheet.receive.mapToAddressModels
import com.tangem.common.ui.markets.R
import com.tangem.common.ui.tokens.getUnavailabilityReasonText
import com.tangem.common.ui.tokens.getUnavailabilityReasonTitle
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.event.JointAccountFakedoorAnalyticsEvent
import com.tangem.core.analytics.models.event.OfframpAnalyticsEvent
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.demo.IsDemoCardUseCase
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.offramp.GetOfframpUrlUseCase
import com.tangem.domain.onramp.model.OnrampSource
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.domain.tokens.model.TokenActionsState
import com.tangem.features.onramp.OnrampFeatureEntry
import com.tangem.features.send.api.SendFeatureEntry
import com.tangem.features.staking.api.StakingFeatureEntry
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry
import com.tangem.utils.Provider
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Suppress("LongParameterList")
class TokenActionsHandler @AssistedInject constructor(
    private val router: Router,
    private val clipboardManager: ClipboardManager,
    private val uiMessageSender: UiMessageSender,
    private val getOfframpUrlUseCase: GetOfframpUrlUseCase,
    private val urlOpener: UrlOpener,
    private val analyticsEventHandler: AnalyticsEventHandler,
    @Assisted private val currentAppCurrency: Provider<AppCurrency>,
    @Assisted private val onHandleQuickAction: (action: HandledQuickAction, shouldDismiss: Boolean) -> Unit,
    @Assisted private val coroutineScope: CoroutineScope,
    private val isDemoCardUseCase: IsDemoCardUseCase,
    private val backupErrorWarningSender: BackupErrorWarningSender,
    private val messageSender: UiMessageSender,
) {

    private val disabledActionsInDemoMode = buildSet {
        add(TokenActionsBSContentUM.Action.Sell)
    }

    fun handle(
        action: TokenActionsBSContentUM.Action,
        cryptoCurrencyData: CryptoCurrencyData,
        context: TokenActionsContext = TokenActionsContext.Markets,
    ) {
        if (handleUnavailabilityReason(action, cryptoCurrencyData, context)) return

        warnAboutBackupErrorOrProceed(action, cryptoCurrencyData.userWallet) {
            proceed(action, cryptoCurrencyData, context)
        }
    }

    private fun proceed(
        action: TokenActionsBSContentUM.Action,
        cryptoCurrencyData: CryptoCurrencyData,
        context: TokenActionsContext,
    ) {
        onHandleQuickAction(
            HandledQuickAction(
                action = action,
                cryptoCurrencyData = cryptoCurrencyData,
            ),
            action.shouldDismissBottomSheet(),
        )
        val userWallet = cryptoCurrencyData.userWallet
        if (userWallet is UserWallet.Cold && handleDemoMode(action, userWallet)) return

        dispatchAction(action, cryptoCurrencyData, context)
    }

    private fun TokenActionsBSContentUM.Action.shouldDismissBottomSheet(): Boolean = when (this) {
        TokenActionsBSContentUM.Action.Receive,
        TokenActionsBSContentUM.Action.CopyAddress,
        TokenActionsBSContentUM.Action.Sell,
        -> false
        TokenActionsBSContentUM.Action.Send,
        TokenActionsBSContentUM.Action.Stake,
        TokenActionsBSContentUM.Action.YieldMode,
        TokenActionsBSContentUM.Action.Buy,
        TokenActionsBSContentUM.Action.Exchange,
        TokenActionsBSContentUM.Action.SendWithSwap,
        -> true
    }

    private fun dispatchAction(
        action: TokenActionsBSContentUM.Action,
        cryptoCurrencyData: CryptoCurrencyData,
        context: TokenActionsContext,
    ) {
        when (action) {
            TokenActionsBSContentUM.Action.Buy -> onBuyClick(cryptoCurrencyData)
            TokenActionsBSContentUM.Action.Exchange -> onExchangeClick(cryptoCurrencyData, context)
            TokenActionsBSContentUM.Action.SendWithSwap -> onSwapAndSendClick(cryptoCurrencyData)
            TokenActionsBSContentUM.Action.Receive -> Unit
            TokenActionsBSContentUM.Action.CopyAddress -> onCopyAddress(cryptoCurrencyData)
            TokenActionsBSContentUM.Action.Sell -> onSellClick(cryptoCurrencyData)
            TokenActionsBSContentUM.Action.Send -> onSendClick(cryptoCurrencyData)
            TokenActionsBSContentUM.Action.Stake -> onStakeClick(cryptoCurrencyData)
            TokenActionsBSContentUM.Action.YieldMode -> onYieldModeClick(cryptoCurrencyData)
        }
    }

    /**
     * Exchange tapped in a [TokenActionsContext] whose [TokenActionsContext.swapPosition] is TO (Add-funds
     * flows) means "fund this token", not "swap out of it" — a joint account's own
     * [ScenarioUnavailabilityReason.JointAccount] hold-back doesn't apply there. Every other reason, and every
     * other context, still gates.
     */
    private fun handleUnavailabilityReason(
        action: TokenActionsBSContentUM.Action,
        cryptoCurrencyData: CryptoCurrencyData,
        context: TokenActionsContext,
    ): Boolean {
        val reason = QuickActionsConverter.unavailabilityReason(action, cryptoCurrencyData.actions)
        val isJointAddFundsSwap = action == TokenActionsBSContentUM.Action.Exchange &&
            reason == ScenarioUnavailabilityReason.JointAccount &&
            context.swapPosition == SwapFeatureEntry.CurrencyPosition.TO
        if (reason == ScenarioUnavailabilityReason.None || isJointAddFundsSwap) return false

        if (reason == ScenarioUnavailabilityReason.JointAccount && context == TokenActionsContext.Transfer) {
            sendJointFakedoor(action = action, currency = cryptoCurrencyData.status.currency)
        }
        uiMessageSender.send(
            DialogMessage(
                message = reason.getUnavailabilityReasonText(),
                title = reason.getUnavailabilityReasonTitle(),
            ),
        )
        return true
    }

    private fun sendJointFakedoor(action: TokenActionsBSContentUM.Action, currency: CryptoCurrency) {
        val fakedoorAction = when (action) {
            TokenActionsBSContentUM.Action.Exchange -> JointAccountFakedoorAnalyticsEvent.Action.Swap
            TokenActionsBSContentUM.Action.SendWithSwap -> JointAccountFakedoorAnalyticsEvent.Action.SwapAndSend
            TokenActionsBSContentUM.Action.Sell -> JointAccountFakedoorAnalyticsEvent.Action.Sell
            else -> return
        }
        analyticsEventHandler.send(
            JointAccountFakedoorAnalyticsEvent(
                source = JointAccountFakedoorAnalyticsEvent.Source.Transfer,
                action = fakedoorAction,
                blockchain = currency.network.name,
                token = currency.symbol,
            ),
        )
    }

    private fun warnAboutBackupErrorOrProceed(
        action: TokenActionsBSContentUM.Action,
        userWallet: UserWallet,
        onProceed: () -> Unit,
    ) {
        val isTopUpAction = action == TokenActionsBSContentUM.Action.Buy ||
            action == TokenActionsBSContentUM.Action.Receive
        if (!isTopUpAction) {
            onProceed()
            return
        }

        backupErrorWarningSender.forWallet(scope = coroutineScope, userWallet = userWallet, onProceed = onProceed)
    }

    private fun handleDemoMode(action: TokenActionsBSContentUM.Action, userWallet: UserWallet.Cold): Boolean {
        val isDemoCard = isDemoCardUseCase.invoke(userWallet.cardId)
        val isNeededShowDemoWarning = isDemoCard && disabledActionsInDemoMode.contains(action)

        if (isNeededShowDemoWarning) {
            showDemoModeWarning()
        }

        return isNeededShowDemoWarning
    }

    private fun showDemoModeWarning() {
        val message = DialogMessage.Companion(
            message = resourceReference(R.string.alert_demo_feature_disabled),
        )
        messageSender.send(message)
    }

    private fun onCopyAddress(cryptoCurrencyData: CryptoCurrencyData) {
        val cryptoCurrencyStatus = cryptoCurrencyData.status
        val networkAddress = cryptoCurrencyStatus.value.networkAddress ?: return
        val addresses = networkAddress.availableAddresses
            .mapToAddressModels(cryptoCurrencyStatus.currency)
            .toImmutableList()
        val defaultAddress = addresses.firstOrNull()?.value ?: return

        clipboardManager.setText(text = defaultAddress, isSensitive = true)
        uiMessageSender.send(SnackbarMessage(resourceReference(R.string.wallet_notification_address_copied)))
    }

    private fun onBuyClick(cryptoCurrencyData: CryptoCurrencyData) {
        router.push(
            OnrampFeatureEntry.Onramp(
                userWalletId = cryptoCurrencyData.userWallet.walletId,
                currency = cryptoCurrencyData.status.currency,
                source = OnrampSource.MARKETS,
            ),
        )
    }

    private fun onSellClick(cryptoCurrencyData: CryptoCurrencyData) {
        coroutineScope.launch {
            getOfframpUrlUseCase(
                userWalletId = cryptoCurrencyData.userWallet.walletId,
                cryptoCurrencyStatus = cryptoCurrencyData.status,
                appCurrencyCode = currentAppCurrency().code,
            ).onRight { url ->
                urlOpener.openUrl(url)
                analyticsEventHandler.send(OfframpAnalyticsEvent.ScreenOpened)
            }
        }
    }

    private fun onExchangeClick(cryptoCurrencyData: CryptoCurrencyData, context: TokenActionsContext) {
        router.push(
            SwapFeatureEntry(
                fromCryptoCurrency = cryptoCurrencyData.status.currency,
                userWalletId = cryptoCurrencyData.userWallet.walletId,
                screenSource = AnalyticsParam.ScreensSources.Markets.value,
                fromCurrencyPosition = context.swapPosition,
            ),
        )
    }

    private fun onSendClick(cryptoCurrencyData: CryptoCurrencyData) {
        val route = SendFeatureEntry.SendEntryPoint(
            userWalletId = cryptoCurrencyData.userWallet.walletId,
            currency = cryptoCurrencyData.status.currency,
        )
        router.push(route)
    }

    private fun onSwapAndSendClick(cryptoCurrencyData: CryptoCurrencyData) {
        router.push(
            SendFeatureEntry.SendEntryPoint(
                userWalletId = cryptoCurrencyData.userWallet.walletId,
                currency = cryptoCurrencyData.status.currency,
                shouldStartWithSwap = true,
            ),
        )
    }

    private fun onStakeClick(cryptoCurrencyData: CryptoCurrencyData) {
        val option = cryptoCurrencyData.actions.firstOrNull { it is TokenActionsState.ActionState.Stake }
            ?.let { it as TokenActionsState.ActionState.Stake }
            ?.option ?: return

        router.push(
            StakingFeatureEntry(
                userWalletId = cryptoCurrencyData.userWallet.walletId,
                cryptoCurrency = cryptoCurrencyData.status.currency,
                integrationId = option.integrationId,
            ),
        )
    }

    private fun onYieldModeClick(cryptoCurrencyData: CryptoCurrencyData) {
        val yieldSupplyApy = cryptoCurrencyData.actions.filterIsInstance<TokenActionsState.ActionState.YieldMode>()
            .firstOrNull()?.apy ?: return

        router.push(
            YieldSupplyFeatureEntry(
                userWalletId = cryptoCurrencyData.userWallet.walletId,
                cryptoCurrency = cryptoCurrencyData.status.currency,
                apy = yieldSupplyApy,
            ),
        )
    }

    @AssistedFactory
    interface Factory {
        fun create(
            currentAppCurrency: Provider<AppCurrency>,
            onHandleQuickAction: (HandledQuickAction, shouldDismiss: Boolean) -> Unit,
            coroutineScope: CoroutineScope,
        ): TokenActionsHandler
    }

    data class HandledQuickAction(
        val action: TokenActionsBSContentUM.Action,
        val cryptoCurrencyData: CryptoCurrencyData,
    )
}