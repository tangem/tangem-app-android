package com.tangem.features.tangempay.withdraw.hub.model

import androidx.compose.runtime.Stable
import arrow.core.Either
import arrow.core.right
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.currency.MoneyAccountCurrencyFactory
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.tangempay.TangemPayCurrencyFactory
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOptions
import com.tangem.domain.tangempay.model.recents.TokenTransferJournal
import com.tangem.domain.tangempay.repository.TangemPayWithdrawRepository
import com.tangem.domain.tangempay.usecase.bankofframp.GetBankOfframpOptionsUseCase
import com.tangem.domain.tangempay.usecase.bankofframp.GetRecentBankAccountsUseCase
import com.tangem.domain.tangempay.usecase.recents.GetRecentTokenTransfersUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.common.TangemPayDetailsErrorType
import com.tangem.features.tangempay.common.TangemPayMessagesFactory
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawOptions
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawSourcesObserver
import com.tangem.features.tangempay.withdraw.bank.model.recipientsRail
import com.tangem.features.tangempay.withdraw.bank.preview.completion.MoonpayWithdrawOrders
import com.tangem.features.tangempay.withdraw.buildWithdrawSwapRoute
import com.tangem.features.tangempay.withdraw.hub.state.TangemPayWithdrawHubUM
import com.tangem.features.tangempay.withdraw.hub.state.TangemPayWithdrawHubUMFactory
import com.tangem.features.txhistory.entity.TxHistoryContentUpdateEmitter
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class TangemPayWithdrawHubModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    tangemPayCurrencyFactory: TangemPayCurrencyFactory,
    moneyAccountCurrencyFactory: MoneyAccountCurrencyFactory,
    private val tangemPayWithdrawRepository: TangemPayWithdrawRepository,
    private val uiMessageSender: UiMessageSender,
    private val getRecentBankAccountsUseCase: GetRecentBankAccountsUseCase,
    private val getRecentTokenTransfersUseCase: GetRecentTokenTransfersUseCase,
    private val getBankOfframpOptionsUseCase: GetBankOfframpOptionsUseCase,
    private val bankWithdrawSourcesObserver: BankWithdrawSourcesObserver,
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    private val moneyAccountStatusFetcher: MoneyAccountStatusFetcher,
    private val txHistoryContentUpdateEmitter: TxHistoryContentUpdateEmitter,
    private val analytics: AnalyticsEventHandler,
    private val moonpayWithdrawOrders: MoonpayWithdrawOrders,
    tangemPayFeatureToggles: TangemPayFeatureToggles,
) : Model() {

    private val params = paramsContainer.require<Params>()

    private val isBankTransferOffered: Boolean = when (val account = params.sourceAccount) {
        is BankWithdrawSourceAccount.Payment -> true
        is BankWithdrawSourceAccount.Money -> {
            account.productInstanceId != null &&
                (!account.isEurAccount || tangemPayFeatureToggles.isEurBankWithdrawEnabled)
        }
    }

    private val cryptoCurrency: CryptoCurrency.Token = when (val account = params.sourceAccount) {
        is BankWithdrawSourceAccount.Payment -> tangemPayCurrencyFactory.create(params.userWalletId)
        is BankWithdrawSourceAccount.Money -> moneyAccountCurrencyFactory.create(params.userWalletId, account.currency)
    }

    private val umFactory = TangemPayWithdrawHubUMFactory(
        sourceAccount = params.sourceAccount,
        callbacks = TangemPayWithdrawHubUMFactory.Callbacks(
            onBackClick = ::onBackClick,
            onWithinPortfolioClick = ::onWithinPortfolioClick,
            onRecentTokenClick = ::onRecentTokenClick,
            onToPersonalAccountClick = {
                onBankOptionClick(
                    paymentAccountEvent = TangemPayAnalyticsEvents.Offramp.ToPersonalAccountClicked(),
                    entry = BankWithdrawEntry.NewPersonal,
                )
            },
            onToBusinessAccountClick = {
                onBankOptionClick(
                    paymentAccountEvent = TangemPayAnalyticsEvents.Offramp.ToBusinessAccountClicked(),
                    entry = BankWithdrawEntry.NewBusiness,
                )
            },
            onRecentRecipientClick = { bankAccountId ->
                onBankOptionClick(
                    paymentAccountEvent = TangemPayAnalyticsEvents.Offramp.SavedContactClicked(),
                    entry = BankWithdrawEntry.Saved(bankAccountId = bankAccountId),
                )
            },
            onSeeAllClick = {
                onBankOptionClick(
                    paymentAccountEvent = TangemPayAnalyticsEvents.Offramp.SavedContactsSeeAllClicked(),
                    entry = BankWithdrawEntry.SeeAll,
                )
            },
            onRetryRecentsClick = ::loadRecents,
            onUnavailableBankClick = ::onUnavailableBankClick,
        ),
    )

    private val state = MutableStateFlow(
        WithdrawHubState(options = if (isBankTransferOffered) OptionsState.Loading else OptionsState.NotOffered),
    )

    private val recentsJobHolder = JobHolder()
    private val optionsJobHolder = JobHolder()

    private var liveOptions: StateFlow<BankWithdrawOptions>? = null

    val uiState: StateFlow<TangemPayWithdrawHubUM>
        field = MutableStateFlow(umFactory.create(state.value))

    init {
        state
            .onEach { uiState.value = umFactory.create(it) }
            .launchIn(modelScope)
        if (isBankTransferOffered) {
            loadRecents()
            loadOptions()
            params.resumeOrderId?.let(::resumeWithdrawal)
            params.rejectedOrderId?.let(::reopenRejectedWithdrawal)
        }
        if (params.sourceAccount is BankWithdrawSourceAccount.Payment) {
            analytics.send(TangemPayAnalyticsEvents.Offramp.BankTransferSheetOpened())
        }
        observeTokenRecents()
    }

    private fun loadRecents() {
        state.update { it.copy(recents = RecentsState.Loading) }
        modelScope.launch {
            val recents = getRecentBankAccountsUseCase(
                userWalletId = params.userWalletId,
                includeSpeiRecipients = params.sourceAccount is BankWithdrawSourceAccount.Money,
                rail = params.sourceAccount.recipientsRail,
            ).fold(
                ifLeft = { RecentsState.Failed },
                ifRight = { RecentsState.Loaded(accounts = it.recents, hasMoreAccounts = it.hasMoreAccounts) },
            )
            state.update { it.copy(recents = recents) }
        }.saveIn(recentsJobHolder)
    }

    private fun loadOptions() {
        state.update { it.copy(options = OptionsState.Loading) }
        modelScope.launch {
            getBankOfframpOptionsUseCase(params.userWalletId, params.sourceAccount.product).fold(
                ifLeft = { error ->
                    TangemLogger.withTag(TAG).e("Failed to load bank offramp options: $error")
                    state.update { it.copy(options = OptionsState.Unavailable) }
                },
                ifRight = { options -> observeAvailableSources(options) },
            )
        }.saveIn(optionsJobHolder)
    }

    private fun resumeWithdrawal(orderId: String) {
        modelScope.launch {
            val bankAccountId = moonpayWithdrawOrders.findBankAccountId(params.userWalletId, orderId)
            val options = state.first { it.options != OptionsState.Loading }.options
            when {
                options !is OptionsState.Ready -> onUnavailableBankClick()
                bankAccountId == null -> uiMessageSender.send(TangemPayMessagesFactory.createGenericError())
                else -> openBankWithdraw(
                    entry = BankWithdrawEntry.Saved(bankAccountId = bankAccountId, resumedOrderId = orderId),
                )
            }
        }
    }

    private fun reopenRejectedWithdrawal(orderId: String) {
        modelScope.launch {
            val options = state.first { it.options != OptionsState.Loading }.options
            if (options is OptionsState.Ready) {
                openBankWithdraw(entry = BankWithdrawEntry.RejectedRecipient(orderId = orderId))
            } else {
                onUnavailableBankClick()
            }
        }
    }

    private fun observeTokenRecents() {
        getRecentTokenTransfersUseCase(
            userWalletId = params.userWalletId,
            journal = when (params.sourceAccount) {
                is BankWithdrawSourceAccount.Payment -> TokenTransferJournal.PAYMENT_ACCOUNT
                is BankWithdrawSourceAccount.Money -> TokenTransferJournal.MONEY_ACCOUNT
            },
        )
            .onEach { transfers ->
                state.update { it.copy(tokenRecents = TokenRecentsState.Loaded(transfers = transfers)) }
            }
            .launchIn(modelScope)
    }

    /** Balances move while the hub is open, so the tokens the wizard may start from are resolved on every update. */
    private suspend fun observeAvailableSources(options: BankOfframpOptions) {
        bankWithdrawSourcesObserver.observe(params.sourceAccount, options).collect { resolved ->
            state.update { current ->
                current.copy(options = resolved?.let(OptionsState::Ready) ?: OptionsState.Unavailable)
            }
        }
    }

    fun onWithdrawSent() {
        modelScope.launch {
            when (params.sourceAccount) {
                is BankWithdrawSourceAccount.Payment -> paymentAccountStatusFetcher(params.userWalletId)
                is BankWithdrawSourceAccount.Money -> withContext(NonCancellable) {
                    delay(ON_CHAIN_REFRESH_DELAY_MILLIS)
                    txHistoryContentUpdateEmitter.triggerUpdate()
                    moneyAccountStatusFetcher(params.userWalletId)
                }
            }.onLeft { error ->
                TangemLogger.withTag(TAG).e("Failed to refresh the source account after a bank withdraw: $error")
            }
        }
    }

    private fun onBackClick() {
        router.pop()
    }

    private fun onWithinPortfolioClick() {
        sendMoneyAccountOnChainOptionSelected()
        openWithdrawSwap()
    }

    private fun onRecentTokenClick(currencyId: String) {
        val loaded = state.value.tokenRecents as? TokenRecentsState.Loaded ?: return
        val transfer = loaded.transfers.firstOrNull { it.currency.id.value == currencyId } ?: return

        sendMoneyAccountOnChainOptionSelected()
        openWithdrawSwap(toCryptoCurrency = transfer.currency)
    }

    private fun openWithdrawSwap(toCryptoCurrency: CryptoCurrency? = null) {
        modelScope.launch {
            hasActiveWithdrawal().fold(
                ifLeft = { uiMessageSender.send(TangemPayMessagesFactory.createGenericError()) },
                ifRight = { hasActive ->
                    if (hasActive) {
                        uiMessageSender.send(
                            TangemPayMessagesFactory.createErrorMessage(
                                errorType = TangemPayDetailsErrorType.WithdrawInProgress,
                            ),
                        )
                    } else {
                        router.push(createWithdrawSwapRoute(toCryptoCurrency))
                    }
                },
            )
        }
    }

    private suspend fun hasActiveWithdrawal(): Either<TangemPayApiError, Boolean> =
        when (val account = params.sourceAccount) {
            is BankWithdrawSourceAccount.Payment -> {
                tangemPayWithdrawRepository.hasWithdrawOrder(params.userWalletId).right()
            }
            is BankWithdrawSourceAccount.Money -> hasActiveMoonpayOrder(account)
        }

    private suspend fun hasActiveMoonpayOrder(
        account: BankWithdrawSourceAccount.Money,
    ): Either<TangemPayApiError, Boolean> {
        val productInstanceId = account.productInstanceId
            ?.takeIf { account.isEurAccount && isBankTransferOffered }
            ?: return false.right()
        return moonpayWithdrawOrders.findActiveOrder(params.userWalletId, productInstanceId).map { it != null }
    }

    private fun createWithdrawSwapRoute(toCryptoCurrency: CryptoCurrency?): SwapFeatureEntry =
        when (val account = params.sourceAccount) {
            is BankWithdrawSourceAccount.Payment -> buildWithdrawSwapRoute(
                userWalletId = params.userWalletId,
                cryptoCurrency = cryptoCurrency,
                toCryptoCurrency = toCryptoCurrency,
            )
            is BankWithdrawSourceAccount.Money -> buildWithdrawSwapRoute(
                userWalletId = params.userWalletId,
                cryptoCurrency = cryptoCurrency,
                toCryptoCurrency = toCryptoCurrency,
                accountFlow = AccountFlow.MoneyWithdraw(currency = account.currency),
                screenSource = MONEY_ACCOUNT_SWAP_SCREEN_SOURCE,
            )
        }

    private fun onBankOptionClick(paymentAccountEvent: AnalyticsEvent, entry: BankWithdrawEntry) {
        analytics.send(
            when (params.sourceAccount) {
                is BankWithdrawSourceAccount.Payment -> paymentAccountEvent
                is BankWithdrawSourceAccount.Money -> MoneyAccountAnalyticsEvents.WithdrawOptionSelected(
                    method = MoneyAccountAnalyticsEvents.WithdrawMethod.BANK_TRANSFER,
                )
            },
        )
        openBankWithdraw(entry = entry)
    }

    private fun onUnavailableBankClick() {
        uiMessageSender.send(
            TangemPayMessagesFactory.createErrorMessage(errorType = TangemPayDetailsErrorType.ServiceUnavailable),
        )
    }

    private fun sendMoneyAccountOnChainOptionSelected() {
        if (params.sourceAccount !is BankWithdrawSourceAccount.Money) return
        analytics.send(
            MoneyAccountAnalyticsEvents.WithdrawOptionSelected(
                method = MoneyAccountAnalyticsEvents.WithdrawMethod.ON_CHAIN,
            ),
        )
    }

    /**
     * The wizard prices the whole withdrawal from these options, so it gets them as a flow: balances move while it
     * is open. The flow keeps the last prepared value if the account stops qualifying mid-flow — the order is
     * refused by the backend anyway, and blanking the open wizard would be worse.
     */
    private fun openBankWithdraw(entry: BankWithdrawEntry) {
        val options = (state.value.options as? OptionsState.Ready)?.options ?: return
        val liveOptions = liveOptions ?: state
            .map { (it.options as? OptionsState.Ready)?.options }
            .filterNotNull()
            .stateIn(scope = modelScope, started = SharingStarted.Eagerly, initialValue = options)
            .also { liveOptions = it }
        params.onOpenBankWithdraw(entry, liveOptions)
    }

    data class Params(
        val sourceAccount: BankWithdrawSourceAccount,
        val resumeOrderId: String? = null,
        val rejectedOrderId: String? = null,
        val onOpenBankWithdraw: (entry: BankWithdrawEntry, options: StateFlow<BankWithdrawOptions>) -> Unit,
    ) {
        val userWalletId: UserWalletId get() = sourceAccount.userWalletId
    }
}

private const val ON_CHAIN_REFRESH_DELAY_MILLIS = 11_000L

private const val MONEY_ACCOUNT_SWAP_SCREEN_SOURCE = "MoneyAccount"

private const val TAG = "TangemPayWithdrawHubModel"