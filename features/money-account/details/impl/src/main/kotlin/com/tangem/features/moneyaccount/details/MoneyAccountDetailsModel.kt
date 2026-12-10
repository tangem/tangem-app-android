package com.tangem.features.moneyaccount.details

import androidx.compose.runtime.Stable
import arrow.core.Either
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.router.slot.navigate
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.ReceiveAddressModel
import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.wallet.isColdWallet
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.moneyaccount.usecase.GetBankDetailsUseCase
import com.tangem.domain.moneyaccount.usecase.RenewTangemPaySessionUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.AccountType
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.NoticeState
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.tangempay.tangemPayProduct
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.KycAdditionalInfoAccount
import com.tangem.domain.tangempay.repository.KycAdditionalInfoPopupStore
import com.tangem.domain.wallets.usecase.GetExploreUrlUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.moneyaccount.details.addfunds.options.MoneyAccountAddFundsOptionsListener
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsAction
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsComponent
import com.tangem.features.moneyaccount.details.impl.R
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.features.tangempay.TangemPayConstants
import com.tangem.features.tangempay.components.TangemPayPendingWithdrawalsComponent
import com.tangem.features.tangempay.common.kyc.KycAdditionalInfoNotice
import com.tangem.features.txhistory.entity.TxHistoryContentUpdateEmitter
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList", "LargeClass")
@Stable
@ModelScoped
internal class MoneyAccountDetailsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    moneyAccountStatusSupplier: MoneyAccountStatusSupplier,
    getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val paySupportRouting: PaySupportRouting,
    private val urlOpener: UrlOpener,
    private val getExploreUrlUseCase: GetExploreUrlUseCase,
    private val analytics: AnalyticsEventHandler,
    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private val getBankDetailsUseCase: GetBankDetailsUseCase,
    private val moneyAccountStatusFetcher: MoneyAccountStatusFetcher,
    private val txHistoryContentUpdateEmitter: TxHistoryContentUpdateEmitter,
    private val renewTangemPaySessionUseCase: RenewTangemPaySessionUseCase,
    private val uiMessageSender: UiMessageSender,
    getUserWalletUseCase: GetUserWalletUseCase,
    kycAdditionalInfoPopupStore: KycAdditionalInfoPopupStore,
    detailsRequester: DefaultMoneyAccountDetailsRequester,
) : Model(), MoneyAccountAddFundsOptionsListener, TangemPayPendingWithdrawalsComponent.ModelCallback {

    private val params = paramsContainer.require<MoneyAccountDetailsComponent.Params>()
    private val stateFactory = MoneyAccountDetailsStateFactory(
        onAddFundsClick = ::onAddFundsClick,
        onSendClick = ::onSendClick,
        onMenuClick = ::onMenuClick,
        onTermsClick = ::onTermsClick,
        onDocumentClick = urlOpener::openUrl,
        onSupportClick = ::onSupportClick,
        onBackClick = ::onBackClick,
        onRefresh = ::onRefresh,
        onTxHistoryReload = ::onTxHistoryReload,
        onRenewSession = ::onRenewSession,
        onProvideKycInformationClick = ::onProvideKycInformationClick,
        accountCurrency = params.currency,
        isColdWallet = getUserWalletUseCase(params.userWalletId).getOrNull()?.isColdWallet == true,
    )
    val uiState: StateFlow<MoneyAccountDetailsUM>
        field = MutableStateFlow(stateFactory.createInitialState())

    val bottomSheetNavigation: SlotNavigation<MoneyAccountDetailsNavigation> = SlotNavigation()

    val pendingWithdrawalsRefreshes: Flow<Unit>
        field = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private var currentState: MoneyAccountStatusValue.Account? = null
    private val statusRefreshJobHolder = JobHolder()

    private val kycAdditionalInfoNotice = KycAdditionalInfoNotice(
        account = KycAdditionalInfoAccount(userWalletId = params.userWalletId, accountType = AccountType.MONEY),
        popupStore = kycAdditionalInfoPopupStore,
        analytics = analytics,
        uiMessageSender = uiMessageSender,
        isOpenedFromPush = params.isOpenedFromKycPush,
        onProvideInformation = ::openKyc,
        onContactSupport = { sendSupportEmail(source = null) },
    )

    init {
        moneyAccountStatusSupplier.invoke(params.userWalletId, params.currency)
            .map { it.value }
            .onEach { value ->
                when (value) {
                    is MoneyAccountStatusValue.Account -> onAccountLoaded(value)
                    else -> if (currentState == null) router.pop()
                }
            }
            .launchIn(modelScope)

        getBalanceHidingSettingsUseCase.isBalanceHidden()
            .onEach { isHidden -> uiState.update { it.copy(isBalanceHidden = isHidden) } }
            .launchIn(modelScope)

        detailsRequester.observe(params.userWalletId)
            .onEach { action ->
                delay(REQUESTED_ACTION_AFTER_BACK_NAVIGATION_DELAY_MS)
                when (action) {
                    MoneyAccountDetailsAction.AddFunds -> openAddFundsOptions()
                }
            }
            .launchIn(modelScope)

        refreshStatus()
    }

    private suspend fun onAccountLoaded(account: MoneyAccountStatusValue.Account) {
        val previous = currentState
        currentState = account
        uiState.update { state -> stateFactory.createAccountState(prevState = state, account = account) }
        if (previous == null) analytics.send(account.toScreenOpenedEvent())
        val wasBannerShown = previous?.hasBalanceUnavailableBanner == true
        if (account.hasBalanceUnavailableBanner && !wasBannerShown) {
            analytics.send(MoneyAccountAnalyticsEvents.BalanceErrorBannerShown())
        }
        kycAdditionalInfoNotice.onStatus(isRequired = account.isKycAdditionalInfoRequired, isPopupAllowed = true)
    }

    fun onStart() {
        if (!statusRefreshJobHolder.isActive) refreshStatus()
    }

    private fun refreshStatus(): Job = modelScope.launch { moneyAccountStatusFetcher(params.userWalletId) }
        .saveIn(statusRefreshJobHolder)

    private fun onBackClick() {
        router.pop()
    }

    private fun onRefresh() {
        if (uiState.value.pullToRefreshConfig.isRefreshing) return
        updateRefreshing(isRefreshing = true)
        pendingWithdrawalsRefreshes.tryEmit(Unit)
        modelScope.launch {
            if (uiState.value.txHistoryCurrency != null) txHistoryContentUpdateEmitter.triggerUpdate()
            refreshStatus().join()
            updateRefreshing(isRefreshing = false)
        }
    }

    private fun onTxHistoryReload() {
        modelScope.launch { txHistoryContentUpdateEmitter.triggerUpdate() }
        refreshStatus()
    }

    private fun onRenewSession() {
        updateRenewSessionProgress(isLoading = true)
        modelScope.launch {
            renewTangemPaySessionUseCase(params.userWalletId)
                .onRight { refreshStatus().join() }
                .onLeft { uiMessageSender.send(SnackbarMessage(resourceReference(R.string.common_error))) }
            updateRenewSessionProgress(isLoading = false)
        }
    }

    private fun updateRenewSessionProgress(isLoading: Boolean) {
        uiState.update { state ->
            val banner = state.messageBanner
            val button = banner?.secondaryButton
            if (banner == null || button == null) {
                state
            } else {
                state.copy(messageBanner = banner.copy(secondaryButton = button.copy(isLoading = isLoading)))
            }
        }
    }

    private fun updateRefreshing(isRefreshing: Boolean) {
        uiState.update { state ->
            state.copy(pullToRefreshConfig = state.pullToRefreshConfig.copy(isRefreshing = isRefreshing))
        }
    }

    fun onExploreClick() {
        val currency = currentState?.cryptoCurrency ?: return
        modelScope.launch {
            val url = getExploreUrlUseCase(userWalletId = params.userWalletId, currency = currency)
            if (url.isNotBlank()) urlOpener.openUrl(url)
        }
    }

    fun onTransactionClick(item: TxHistoryInfo) {
        analytics.send(item.toTransactionInListClicked())
    }

    private fun onAddFundsClick() {
        if (currentState == null) return
        analytics.send(MoneyAccountAnalyticsEvents.AddFundsClicked())
        openAddFundsOptions()
    }

    private fun openAddFundsOptions() {
        val account = currentState ?: return
        bottomSheetNavigation.activate(
            MoneyAccountDetailsNavigation.AddFundsOptions(
                depositAddress = account.balance?.depositAddress,
                product = params.currency.tangemPayProduct,
            ),
        )
    }

    private fun onSendClick() {
        val account = currentState ?: return
        if (account.balance == null) return
        analytics.send(MoneyAccountAnalyticsEvents.SendClicked())
        val bankTransferProductInstanceId = (account as? MoneyAccountStatusValue.Account.Active)
            ?.takeIf { it.isBankOfframpAvailable == true }
            ?.productInstanceId
        router.push(MoneyAccountDetailsRoute.WithdrawHub(productInstanceId = bankTransferProductInstanceId))
    }

    override fun onConfirmTransferClick(orderId: String) {
        val instanceId = uiState.value.pendingWithdrawalsProductInstanceId
        router.push(MoneyAccountDetailsRoute.WithdrawHub(productInstanceId = instanceId, resumeOrderId = orderId))
    }

    override fun onRejectedTransferClick(orderId: String) {
        val instanceId = uiState.value.pendingWithdrawalsProductInstanceId
        router.push(MoneyAccountDetailsRoute.WithdrawHub(productInstanceId = instanceId, rejectedOrderId = orderId))
    }

    override fun onSwapClick() {
        val account = currentState ?: return
        if (account.balance == null) return
        bottomSheetNavigation.dismiss()
        router.push(
            SwapFeatureEntry(
                userWalletId = params.userWalletId,
                fromCryptoCurrency = account.cryptoCurrency,
                screenSource = SWAP_SCREEN_SOURCE,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.TO,
                accountFlow = SwapFeatureEntry.AccountFlow.MoneyTopUp,
            ),
        )
    }

    override fun onReceiveClick(depositAddress: String) {
        val currency = currentState?.cryptoCurrency ?: return
        bottomSheetNavigation.dismiss()
        val config = TokenReceiveConfig(
            shouldShowWarning = true,
            cryptoCurrency = currency,
            userWalletId = params.userWalletId,
            shouldShowMemoDisclaimer = false,
            receiveAddress = listOf(
                ReceiveAddressModel(displayType = ReceiveAddressModel.DisplayType.Default, value = depositAddress),
            ),
            shouldShowCustomBadge = false,
        )
        bottomSheetNavigation.activate(MoneyAccountDetailsNavigation.Receive(config))
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    override fun onBankingDetailsLoadFailed() {
        analytics.send(MoneyAccountAnalyticsEvents.DetailsLoadFailed())
        bottomSheetNavigation.dismiss()
        bottomSheetNavigation.activate(MoneyAccountDetailsNavigation.BankDetailsError)
    }

    override fun onDismissAddFunds() {
        bottomSheetNavigation.navigate { config ->
            config.takeUnless { it is MoneyAccountDetailsNavigation.AddFundsOptions }
        }
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    suspend fun retryBankCredentials(): Either<TangemPayApiError, Unit> {
        analytics.send(MoneyAccountAnalyticsEvents.DetailsRetryTapped())
        return getBankDetailsUseCase(userWalletId = params.userWalletId, product = TangemPayProduct.BANKING_ACCOUNT)
            .map { details -> onBankDetailsLoaded(details.credentials) }
    }

    override fun onBankDetailsClick(product: TangemPayProduct) {
        bottomSheetNavigation.dismiss()
        router.push(MoneyAccountDetailsRoute.BankDetails(product = product))
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    override fun onBankDetailsLoaded(bankCredentials: List<BankCredentials>) {
        analytics.send(
            MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(
                currency = MoneyAccountAnalyticsEvents.DepositCurrency.singleOf(bankCredentials),
            ),
        )
        bottomSheetNavigation.dismiss()
        router.push(MoneyAccountDetailsRoute.BankDetails(bankCredentials))
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    fun onBankDetailsSupportClick() {
        analytics.send(MoneyAccountAnalyticsEvents.DetailsErrorSupportTapped())
        bottomSheetNavigation.dismiss()
        sendSupportEmail(source = PaySupportSource.VIRTUAL_ACCOUNT_ERROR)
    }

    private fun onMenuClick() {
        analytics.send(MoneyAccountAnalyticsEvents.AccountMenuClicked())
    }

    private fun onTermsClick() {
        analytics.send(
            TangemPayAnalyticsEvents.TermsAndLimitsClicked(product = TangemPayAnalyticsEvents.Product.ACCOUNT),
        )
        urlOpener.openUrl(TangemPayConstants.virtualAccountTermsLink())
    }

    private fun onSupportClick() {
        analytics.send(MoneyAccountAnalyticsEvents.SupportClicked())
        sendSupportEmail(source = PaySupportSource.MONEY_ACCOUNT_MENU)
    }

    private fun onProvideKycInformationClick() {
        kycAdditionalInfoNotice.onBannerProvideInformationClick()
    }

    private fun openKyc() {
        router.push(
            KycFeatureEntry(
                userWalletId = params.userWalletId,
                origin = KycOrigin(source = KycSource.ADDITIONAL_INFO, kycCase = null),
            ),
        )
    }

    private fun sendSupportEmail(source: PaySupportSource?) {
        val customerId = currentState?.customerId ?: return
        val context = source?.let {
            paySupportRouting.context(source = it, customerId = customerId, moneyAccountCurrency = params.currency)
        }
        context?.let { analytics.send(it.toRequestSupportEvent()) }
        modelScope.launch {
            sendFeedbackEmailUseCase(
                type = FeedbackEmailType.TangemPay.MoneyAccountRequest(
                    walletMetaInfo = WalletMetaInfo(userWalletId = params.userWalletId),
                    customerId = customerId,
                    currency = params.currency,
                ),
                paySupportContext = context,
            ).onLeft { error -> context?.let { openPaySupportAddress(error = error, sourceId = it.source.id) } }
        }
    }

    private fun openPaySupportAddress(error: NoMailAppError, sourceId: String) {
        bottomSheetNavigation.activate(
            MoneyAccountDetailsNavigation.PaySupportAddress(
                address = error.address,
                sourceId = sourceId,
                logsPath = error.attachment?.path,
            ),
        )
    }

    private fun MoneyAccountStatusValue.Account.toScreenOpenedEvent() = MoneyAccountAnalyticsEvents.AccountScreenOpened(
        accountState = when (this) {
            is MoneyAccountStatusValue.Account.Active -> MoneyAccountAnalyticsEvents.AccountState.ACTIVE
        },
        balanceBand = balance?.cryptoAmount?.let(MoneyAccountAnalyticsEvents.BalanceBand::of),
        currency = balance?.currencyCode,
        additionalVerificationNotice = NoticeState.of(isRequired = isKycAdditionalInfoRequired),
    )

    private companion object {
        const val SWAP_SCREEN_SOURCE = "MoneyAccount"
        const val REQUESTED_ACTION_AFTER_BACK_NAVIGATION_DELAY_MS = 500L
    }
}