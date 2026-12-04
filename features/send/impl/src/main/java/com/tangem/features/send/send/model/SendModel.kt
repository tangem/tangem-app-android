package com.tangem.features.send.send.model

import androidx.compose.runtime.Stable
import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.ui.utils.parseBigDecimal
import com.tangem.core.ui.utils.parseBigDecimalOrNull
import com.tangem.domain.account.status.provider.NonPortfolioCurrenciesProvider
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.account.status.usecase.GetFeePaidCryptoCurrencyStatusSyncUseCase
import com.tangem.domain.account.status.usecase.IsAccountsModeEnabledUseCase
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SaveBlockchainErrorUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.BlockchainErrorInfo
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.yield.supply.isSpendableAmountActual
import com.tangem.domain.qrscanning.models.SourceType
import com.tangem.domain.qrscanning.usecases.ListenToQrScanningUseCase
import com.tangem.domain.qrscanning.usecases.ParseQrCodeUseCase
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.usecase.CreateTransferTransactionUseCase
import com.tangem.domain.transaction.usecase.GetFeeUseCase
import com.tangem.domain.transaction.usecase.gasless.GetFeeForTokenUseCase
import com.tangem.domain.transaction.usecase.gasless.GetTronGaslessFeeUseCase
import com.tangem.domain.utils.convertToSdkAmount
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.send.api.SendComponent
import com.tangem.features.send.api.analytics.CommonSendAnalyticEvents
import com.tangem.features.send.api.analytics.CommonSendAnalyticEvents.SendScreenSource
import com.tangem.features.send.api.entity.PredefinedValues
import com.tangem.features.send.api.entity.isFromMainScreenQr
import com.tangem.features.send.api.subcomponents.amount.SendAmountComponent
import com.tangem.features.send.api.subcomponents.amount.SendAmountUpdateTrigger
import com.tangem.features.send.api.subcomponents.destination.SendDestinationComponent
import com.tangem.features.send.api.subcomponents.destination.entity.DestinationUM
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.features.send.common.CommonSendRoute
import com.tangem.features.send.common.SendConfirmAlertFactory
import com.tangem.features.send.common.ui.state.ConfirmUM
import com.tangem.features.send.send.analytics.SendAnalyticEvents
import com.tangem.features.send.send.confirm.SendConfirmComponent
import com.tangem.features.send.send.joint.JointSendDelegate
import com.tangem.features.send.send.success.SendConfirmSuccessComponent
import com.tangem.features.send.send.ui.state.SendUM
import com.tangem.features.send.subcomponents.destination.model.transformers.SendDestinationInitialStateTransformer
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.extensions.orZero
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject
import kotlin.properties.Delegates

internal interface SendComponentCallback :
    SendAmountComponent.ModelCallback,
    SendDestinationComponent.ModelCallback,
    SendConfirmComponent.ModelCallback,
    SendConfirmSuccessComponent.ModelCallback

@Stable
@ModelScoped
@Suppress("LongParameterList", "LargeClass")
internal class SendModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val getFeePaidCryptoCurrencyStatusSyncUseCase: GetFeePaidCryptoCurrencyStatusSyncUseCase,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val listenToQrScanningUseCase: ListenToQrScanningUseCase,
    private val parseQrCodeUseCase: ParseQrCodeUseCase,
    private val sendConfirmAlertFactory: SendConfirmAlertFactory,
    private val saveBlockchainErrorUseCase: SaveBlockchainErrorUseCase,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val createTransferTransactionUseCase: CreateTransferTransactionUseCase,
    private val getFeeUseCase: GetFeeUseCase,
    private val getFeeForTokenUseCase: GetFeeForTokenUseCase,
    private val getTronGaslessFeeUseCase: GetTronGaslessFeeUseCase,
    private val defaultFeeLoader: DefaultFeeLoader,
    private val tronGaslessSentAmountQuoter: TronGaslessSentAmountQuoter,
    private val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase,
    private val nonPortfolioCurrenciesProvider: NonPortfolioCurrenciesProvider,
    private val isAccountsModeEnabledUseCase: IsAccountsModeEnabledUseCase,
    private val sendAmountUpdateTrigger: SendAmountUpdateTrigger,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val jointSendDelegate: JointSendDelegate,
) : Model(), SendComponentCallback {

    private val params: SendComponent.Params = paramsContainer.require()
    private val cryptoCurrency = params.currency

    private var isEntryTypeConsumed = false

    val analyticCategoryName = CommonSendAnalyticEvents.SEND_CATEGORY
    val analyticsSendSource = CommonSendAnalyticEvents.CommonSendSource.Send

    val uiState: StateFlow<SendUM>
        field = MutableStateFlow(initialState())

    val isBalanceHiddenFlow: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val initialRoute = if (params.amount == null) {
        CommonSendRoute.Amount(isEditMode = false)
    } else {
        CommonSendRoute.Empty
    }

    val cryptoCurrencyStatusFlow: StateFlow<CryptoCurrencyStatus>
        field = MutableStateFlow(
            CryptoCurrencyStatus(
                params.currency,
                value = CryptoCurrencyStatus.Loading,
            ),
        )

    val feeCryptoCurrencyStatusFlow: StateFlow<CryptoCurrencyStatus>
        field = MutableStateFlow(
            CryptoCurrencyStatus(
                params.currency,
                value = CryptoCurrencyStatus.Loading,
            ),
        )

    val isAvailableForSend: Boolean
        get() {
            val cryptoCurrencyStatus = cryptoCurrencyStatusFlow.value
            val feeCryptoCurrencyStatus = feeCryptoCurrencyStatusFlow.value

            return cryptoCurrencyStatus.isAvailableForSend() && feeCryptoCurrencyStatus.isAvailableForSend()
        }

    private val isUnavailableForSend: Boolean
        get() {
            val cryptoCurrencyStatus = cryptoCurrencyStatusFlow.value
            val feeCryptoCurrencyStatus = feeCryptoCurrencyStatusFlow.value

            return cryptoCurrencyStatus.isUnavailableForSend() || feeCryptoCurrencyStatus.isUnavailableForSend()
        }

    val accountFlow: StateFlow<Account?>
        field = MutableStateFlow(null)
    val isAccountModeFlow: StateFlow<Boolean>
        field = MutableStateFlow(false)

    var userWallet: UserWallet by Delegates.notNull()
    var appCurrency: AppCurrency = AppCurrency.Default
    var predefinedValues: PredefinedValues = PredefinedValues.Empty

    private val balanceHidingJobHolder = JobHolder()

    init {
        subscribeOnBalanceHidden()
        subscribeOnQRScannerResult()
        subscribeOnCurrencyStatusUpdates()
        initPredefinedValues()
        if (predefinedValues is PredefinedValues.Content) {
            subscribeOnStatusForInitialNavigation()
        }
        initAppCurrency()
    }

    override fun onDestinationResult(destinationUM: DestinationUM) {
        uiState.update { it.copy(destinationUM = destinationUM) }
    }

    override fun onAmountResult(amountUM: AmountState, isResetPredefined: Boolean) {
        if (isResetPredefined) resetPredefinedAmount()
        uiState.update { it.copy(amountUM = amountUM) }
    }

    override fun onResult(sendUM: SendUM) {
        uiState.update { sendUM }
    }

    override fun onBackClick(currentRoute: Route) {
        when (currentRoute) {
            is CommonSendRoute.Amount -> if (!currentRoute.isEditMode) {
                analyticsEventHandler.send(
                    CommonSendAnalyticEvents.CloseButtonClicked(
                        categoryName = analyticCategoryName,
                        source = SendScreenSource.Amount,
                        isFromSummary = false,
                        isValid = uiState.value.amountUM.isPrimaryButtonEnabled,
                    ),
                )
            }
            is CommonSendRoute.Destination -> if (!currentRoute.isEditMode) {
                analyticsEventHandler.send(
                    CommonSendAnalyticEvents.CloseButtonClicked(
                        categoryName = analyticCategoryName,
                        source = SendScreenSource.Address,
                        isFromSummary = false,
                        isValid = uiState.value.amountUM.isPrimaryButtonEnabled,
                    ),
                )
            }
            else -> Unit
        }

        router.pop()
    }

    override fun onNextClick(currentRoute: Route) {
        if ((currentRoute as? CommonSendRoute)?.isEditMode == true) {
            onBackClick(currentRoute)
        } else {
            when (currentRoute) {
                is CommonSendRoute.Amount -> {
                    val nextRoute = if (predefinedValues.isFromMainScreenQr) {
                        CommonSendRoute.Confirm
                    } else {
                        CommonSendRoute.Destination(isEditMode = false)
                    }
                    router.push(nextRoute)
                }
                is CommonSendRoute.Destination -> router.push(CommonSendRoute.Confirm)
                CommonSendRoute.Confirm -> router.push(CommonSendRoute.ConfirmSuccess)
                else -> router.pop()
            }
        }
    }

    override fun onConvertToAnotherToken(lastAmount: String, isEnterInFiatSelected: Boolean) {
        analyticsEventHandler.send(
            SendAnalyticEvents.ConvertTokenButtonClicked(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
            ),
        )
        params.callback?.onConvertToAnotherToken(lastAmount = lastAmount, isEnterInFiatSelected = isEnterInFiatSelected)
    }

    override fun resetSendNavigation() {
        uiState.update { state ->
            state.copy(
                destinationUM = SendDestinationInitialStateTransformer(
                    cryptoCurrency = cryptoCurrency,
                ).transform(DestinationUM.Empty()),
                feeSelectorUM = FeeSelectorUM.Loading,
                confirmUM = ConfirmUM.Empty,
                confirmData = null,
            )
        }
        router.popTo(CommonSendRoute.Amount(isEditMode = false))
    }

    override fun onError(error: GetUserWalletError) {
        TangemLogger.w(error.toString())
        showAlertError()
    }

    fun consumeEntryType(): CommonSendAnalyticEvents.SendEntryType {
        if (isEntryTypeConsumed) return CommonSendAnalyticEvents.SendEntryType.Manual
        isEntryTypeConsumed = true
        return when (params.entryType) {
            SendComponent.EntryType.QR -> CommonSendAnalyticEvents.SendEntryType.QR
            SendComponent.EntryType.Manual -> CommonSendAnalyticEvents.SendEntryType.Manual
        }
    }

    private suspend fun prepareTransferTransaction(): Either<Throwable, TransactionData> {
        val predefinedValues = predefinedValues
        val cryptoCurrencyStatus = cryptoCurrencyStatusFlow.value
        val amount = currentSentAmount() ?: return IllegalStateException("Invalid amount").left()
        return when (predefinedValues) {
            is PredefinedValues.Content.Deeplink -> {
                createTransferTransactionUseCase(
                    amount = amount.convertToSdkAmount(cryptoCurrencyStatus),
                    memo = predefinedValues.memo,
                    destination = predefinedValues.address,
                    userWalletId = userWallet.walletId,
                    network = cryptoCurrency.network,
                )
            }
            is PredefinedValues.Content.QrCode -> {
                val editedDestination = editedDestinationOrNull()
                createTransferTransactionUseCase(
                    amount = amount.convertToSdkAmount(cryptoCurrencyStatus),
                    memo = if (editedDestination != null) {
                        editedDestination.memoTextField?.value
                    } else {
                        predefinedValues.memo
                    },
                    destination = editedDestination?.addressTextField?.actualAddress ?: predefinedValues.address,
                    userWalletId = userWallet.walletId,
                    network = cryptoCurrency.network,
                )
            }
            PredefinedValues.Empty -> {
                val destinationUM = uiState.value.destinationUM as? DestinationUM.Content
                    ?: return IllegalStateException("Invalid destination").left()
                val enteredDestinationAddress = destinationUM.addressTextField.actualAddress
                val enteredMemo = destinationUM.memoTextField?.value

                createTransferTransactionUseCase(
                    amount = amount.convertToSdkAmount(cryptoCurrencyStatus),
                    memo = enteredMemo,
                    destination = enteredDestinationAddress,
                    userWalletId = userWallet.walletId,
                    network = cryptoCurrency.network,
                )
            }
        }
    }

    private fun editedDestinationOrNull(): DestinationUM.Content? =
        (uiState.value.destinationUM as? DestinationUM.Content)?.takeIf { it.isInitialized }

    /**
     * The amount the transfer transaction is built with, shared by [prepareTransferTransaction] and the
     * gasless fee estimation, which needs the figure separately for a yield-supply send.
     */
    private fun currentSentAmount(): BigDecimal? = when (val predefinedValues = predefinedValues) {
        is PredefinedValues.Content.Deeplink -> predefinedValues.amount.parseBigDecimalOrNull()
        is PredefinedValues.Content.QrCode -> predefinedValues.amount?.parseBigDecimalOrNull()
            ?: enteredCryptoAmount()
        PredefinedValues.Empty -> enteredCryptoAmount()
    }

    private fun enteredCryptoAmount(): BigDecimal? {
        return (uiState.value.amountUM as? AmountState.Data)?.amountTextField?.cryptoAmount?.value
    }

    suspend fun loadFee(): Either<GetFeeError, TransactionFee> {
        if (accountFlow.value is Account.Joint) {
            return jointSendDelegate.loadFee(
                userWalletId = userWallet.walletId,
                currencyStatus = cryptoCurrencyStatusFlow.value,
                amountUM = uiState.value.amountUM,
                destinationUM = uiState.value.destinationUM,
            )
        }

        val transferTransaction = prepareTransferTransaction()
            .getOrElse { return GetFeeError.DataError(it).left() }

        return getFeeUseCase(
            transactionData = transferTransaction,
            userWallet = userWallet,
            network = params.currency.network,
        )
    }

    suspend fun loadFeeExtended(maybeToken: CryptoCurrencyStatus?): Either<GetFeeError, TransactionFeeExtended> {
        val account = accountFlow.value
        if (account is Account.Joint) {
            return jointSendDelegate.loadFeeExtended(
                userWalletId = userWallet.walletId,
                account = account,
                currencyStatus = cryptoCurrencyStatusFlow.value,
                feeCoinStatus = feeCryptoCurrencyStatusFlow.value,
                feeCurrencyStatus = maybeToken,
                amountUM = uiState.value.amountUM,
                destinationUM = uiState.value.destinationUM,
            )
        }

        val transferTransaction = prepareTransferTransaction()
            .getOrElse { return GetFeeError.DataError(it).left() }
        // A yield-supply send zeroes the amount inside TransactionData, so pass it explicitly.
        val sentAmount = currentSentAmount()

        val fee = loadFeeExtended(maybeToken, transferTransaction, sentAmount)
            .getOrElse { return it.left() }

        return if (fee.gaslessProtocolData is GaslessProtocolData.Tron) {
            quoteTronGaslessForSentAmount(
                fee = fee,
                maybeToken = maybeToken,
                transferTransaction = transferTransaction,
                sentAmount = sentAmount,
            )
        } else {
            fee.right()
        }
    }

    private suspend fun quoteTronGaslessForSentAmount(
        fee: TransactionFeeExtended,
        maybeToken: CryptoCurrencyStatus?,
        transferTransaction: TransactionData,
        sentAmount: BigDecimal?,
    ): Either<GetFeeError, TransactionFeeExtended> {
        val uncompiledTransaction = transferTransaction as? TransactionData.Uncompiled ?: return fee.right()
        val enteredAmount = sentAmount ?: return fee.right()
        val gaslessFeeToken = (maybeToken ?: cryptoCurrencyStatusFlow.value).currency as? CryptoCurrency.Token
            ?: return fee.right()

        return tronGaslessSentAmountQuoter.quoteForSentAmount(
            fee = fee,
            userWalletId = userWallet.walletId,
            sentCurrencyStatus = cryptoCurrencyStatusFlow.value,
            enteredAmount = enteredAmount,
            reduceAmountBy = (uiState.value.amountUM as? AmountState.Data)?.reduceAmountBy.orZero(),
            requote = { reducedAmount ->
                val reducedTransaction = uncompiledTransaction.copy(
                    amount = uncompiledTransaction.amount.copy(value = reducedAmount),
                )
                getTronGaslessFeeUseCase(
                    userWalletId = userWallet.walletId,
                    transactionData = reducedTransaction,
                    feeToken = gaslessFeeToken,
                )
            },
        )
    }

    private suspend fun loadFeeExtended(
        maybeToken: CryptoCurrencyStatus?,
        transferTransaction: TransactionData,
        sentAmount: BigDecimal?,
    ): Either<GetFeeError, TransactionFeeExtended> {
        return if (maybeToken == null) {
            defaultFeeLoader.load(
                userWallet = userWallet,
                network = params.currency.network,
                transactionData = transferTransaction,
                sentAmount = sentAmount,
                sentCurrencyStatus = cryptoCurrencyStatusFlow.value,
            )
        } else {
            getFeeForTokenUseCase(
                transactionData = transferTransaction,
                userWallet = userWallet,
                token = maybeToken.currency,
                sentAmount = sentAmount,
            )
        }
    }

    fun showAlertError() {
        sendConfirmAlertFactory.getGenericErrorState(
            onFailedTxEmailClick = ::onFailedTxEmailClick,
            popBack = router::pop,
        )
    }

    private fun initAppCurrency() {
        modelScope.launch {
            appCurrency = getSelectedAppCurrencyUseCase.invokeSync().getOrElse { AppCurrency.Default }
        }
    }

    private fun initPredefinedValues() {
        val predefinedAmount = params.amount
        val predefinedTxId = params.transactionId
        val predefinedAddress = params.destinationAddress

        predefinedValues = if (predefinedAmount != null && predefinedTxId != null && predefinedAddress != null) {
            PredefinedValues.Content.Deeplink(
                amount = predefinedAmount,
                address = predefinedAddress,
                memo = params.tag,
                transactionId = predefinedTxId,
            )
        } else if (predefinedAddress != null) {
            PredefinedValues.Content.QrCode(
                amount = predefinedAmount,
                address = predefinedAddress,
                memo = params.tag, source = PredefinedValues.Source.MAIN_SCREEN,
            )
        } else {
            PredefinedValues.Empty
        }
    }

    private fun resetPredefinedAmount() {
        // reset predefined amount
        val internalPredefinedValues = predefinedValues
        predefinedValues = when (internalPredefinedValues) {
            is PredefinedValues.Content.QrCode -> internalPredefinedValues.copy(amount = null)
            is PredefinedValues.Content.Deeplink,
            PredefinedValues.Empty,
            -> internalPredefinedValues
        }
    }

    private fun subscribeOnCurrencyStatusUpdates() {
        modelScope.launch {
            getUserWalletUseCase(params.userWalletId).fold(
                ifRight = { wallet ->
                    userWallet = wallet

                    merge(
                        getAccountCurrencyStatusUseCase(userWalletId = params.userWalletId, currency = cryptoCurrency)
                            .map { it.account to it.status },
                        nonPortfolioCurrenciesProvider.observe(
                            userWalletId = params.userWalletId,
                            currency = cryptoCurrency,
                        ),
                    ).onEach { (account, cryptoCurrencyStatus) ->
                        isAccountModeFlow.value = isAccountsModeEnabledUseCase.invokeSync()
                        accountFlow.value = account

                        cryptoCurrencyStatusFlow.value = cryptoCurrencyStatus
                        feeCryptoCurrencyStatusFlow.value = resolveFeeCurrencyStatus(account, cryptoCurrencyStatus)
                    }.flowOn(dispatchers.default)
                        .launchIn(modelScope)
                },
                ifLeft = { error ->
                    TangemLogger.w(error.toString())
                    showAlertError()
                    return@launch
                },
            )
        }
    }

    private suspend fun resolveFeeCurrencyStatus(
        account: Account,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
    ): CryptoCurrencyStatus {
        val resolved = when (account) {
            is Account.Joint -> jointSendDelegate.resolveFeeCurrencyStatus(
                userWalletId = params.userWalletId,
                account = account,
                status = cryptoCurrencyStatus,
            )
            is Account.CryptoPortfolio -> getFeePaidCryptoCurrencyStatusSyncUseCase(
                userWalletId = params.userWalletId,
                cryptoCurrencyStatus = cryptoCurrencyStatus,
            ).getOrNull()
            else -> nonPortfolioCurrenciesProvider.getStatuses(
                userWalletId = params.userWalletId,
                network = cryptoCurrencyStatus.currency.network,
            ).firstOrNull { it.currency is CryptoCurrency.Coin }
        }
        return resolved ?: cryptoCurrencyStatus
    }

    /** Only the first resolved route opens: later balance updates must not pull the user back over the result. */
    private fun subscribeOnStatusForInitialNavigation() {
        combine(
            cryptoCurrencyStatusFlow,
            feeCryptoCurrencyStatusFlow,
        ) { cryptoCurrencyStatus, _ ->
            if (!isAvailableForSend) {
                if (isUnavailableForSend) showAlertError()
                return@combine null
            }
            resolveInitialRoute(cryptoCurrencyStatus)
        }
            .filterNotNull()
            .take(1)
            .onEach { route -> router.replaceAll(route) }
            .launchIn(modelScope)
    }

    private fun resolveInitialRoute(cryptoCurrencyStatus: CryptoCurrencyStatus): CommonSendRoute? {
        return when (predefinedValues) {
            is PredefinedValues.Content.Deeplink -> {
                val deeplink = predefinedValues as PredefinedValues.Content.Deeplink
                if (deeplink.amount.toSendableAmountOrNull() == null) {
                    CommonSendRoute.Amount(isEditMode = false)
                } else {
                    CommonSendRoute.Confirm
                }
            }
            is PredefinedValues.Content.QrCode -> {
                if (!predefinedValues.isFromMainScreenQr) return null
                val amount = (predefinedValues as PredefinedValues.Content.QrCode).amount ?: return null
                if (isPredefinedAmountUnsendable(amount, cryptoCurrencyStatus)) {
                    CommonSendRoute.Amount(isEditMode = false)
                } else {
                    CommonSendRoute.Confirm
                }
            }
            PredefinedValues.Empty -> null
        }
    }

    private fun isPredefinedAmountUnsendable(amount: String, cryptoCurrencyStatus: CryptoCurrencyStatus): Boolean {
        val predefinedAmount = amount.toSendableAmountOrNull() ?: return true
        val balance = cryptoCurrencyStatus.value.amount ?: return false
        return predefinedAmount > balance
    }

    private fun String.toSendableAmountOrNull(): BigDecimal? = parseBigDecimalOrNull()?.takeIf { it.signum() > 0 }

    private fun CryptoCurrencyStatus.hasAvailableStatus(): Boolean = this.value is CryptoCurrencyStatus.Loaded ||
        this.value is CryptoCurrencyStatus.Custom ||
        this.value is CryptoCurrencyStatus.NoQuote

    private fun CryptoCurrencyStatus.hasUnavailableStatus(): Boolean = this.value is CryptoCurrencyStatus.Unreachable ||
        this.value is CryptoCurrencyStatus.NoAmount ||
        this.value is CryptoCurrencyStatus.MissedDerivation ||
        this.value is CryptoCurrencyStatus.NoAccount

    private fun CryptoCurrencyStatus.isAvailableForSend(): Boolean =
        this.hasAvailableStatus() && this.value.isSpendableAmountActual

    private fun CryptoCurrencyStatus.isUnavailableForSend(): Boolean =
        this.hasUnavailableStatus() && this.value.sources.networkSource.isActual()

    private fun subscribeOnBalanceHidden() {
        getBalanceHidingSettingsUseCase()
            .conflate()
            .distinctUntilChanged()
            .onEach {
                isBalanceHiddenFlow.value = it.isBalanceHidden
            }
            .launchIn(modelScope)
            .saveIn(balanceHidingJobHolder)
    }

    private fun subscribeOnQRScannerResult() {
        listenToQrScanningUseCase(SourceType.SEND)
            .getOrElse { emptyFlow() }
            .onEach(::onQrCodeScanned)
            .launchIn(modelScope)
    }

    private fun onQrCodeScanned(address: String) {
        val parsedQrCode = parseQrCodeUseCase(address, cryptoCurrency).getOrNull()
        // Decompose component can be active or inactive depending on its state and navigation stack
        // If it is in inactive state use parameter to pass value to amount component
        val amount = parsedQrCode?.amount
            ?.takeIf { it.signum() > 0 }
            ?.parseBigDecimal(cryptoCurrency.decimals)
        // A scan without an amount must not drop the one a send intent already carries: nothing else supplies it
        val keptAmount = (predefinedValues as? PredefinedValues.Content.QrCode)?.amount
        predefinedValues = PredefinedValues.Content.QrCode(
            amount = amount ?: keptAmount.orEmpty(),
            address = parsedQrCode?.address.orEmpty(),
            memo = parsedQrCode?.memo,
            source = PredefinedValues.Source.SEND_SCREEN,
        )
        // If it is in active state use flow to update value in amount component
        modelScope.launch {
            amount?.let { sendAmountUpdateTrigger.triggerUpdateAmount(it, null) }
        }
    }

    private fun onFailedTxEmailClick(errorMessage: String? = null) {
        saveBlockchainErrorUseCase(
            error = BlockchainErrorInfo(
                errorMessage = errorMessage.orEmpty(),
                networkId = cryptoCurrency.network.id,
                destinationAddress = "",
                tokenSymbol = "",
                amount = "",
                fee = "",
            ),
        )

        modelScope.launch {
            val metaInfo = getWalletMetaInfoUseCase(userWallet.walletId).getOrNull() ?: return@launch
            analyticsEventHandler.send(Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.Send))
            sendFeedbackEmailUseCase(type = FeedbackEmailType.TransactionSendingProblem(walletMetaInfo = metaInfo))
        }
    }

    private fun initialState(): SendUM = SendUM(
        amountUM = AmountState.Empty,
        destinationUM = SendDestinationInitialStateTransformer(
            cryptoCurrency = cryptoCurrency,
        ).transform(DestinationUM.Empty()),
        confirmUM = ConfirmUM.Empty,
        confirmData = null,
        feeSelectorUM = FeeSelectorUM.Loading,
    )
}