package com.tangem.features.send.send.confirm.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import android.os.SystemClock
import androidx.compose.runtime.Stable
import arrow.core.getOrElse
import com.tangem.blockchain.common.AmountType
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.ui.amountScreen.converters.AmountReduceByTransformer
import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.common.ui.backup.BackupErrorWarningSender
import com.tangem.common.ui.navigationButtons.NavigationButton
import com.tangem.common.ui.userwallet.ext.walletInterationIcon
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.account.status.usecase.ManageCryptoCurrenciesUseCase
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SaveBlockchainErrorUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.BlockchainErrorInfo
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.usecase.CreateJointOperationUseCase.SubmitResult
import com.tangem.domain.mcp.models.analytics.McpIntentAnalyticsEvent
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.isHotWallet
import com.tangem.domain.tangempay.usecase.recents.RecordTokenTransferFromSendUseCase
import com.tangem.domain.quotes.IsHighNetworkFeeUseCase
import com.tangem.domain.settings.IsSendTapHelpEnabledUseCase
import com.tangem.domain.settings.NeverShowTapHelpUseCase
import com.tangem.domain.tokens.IsAmountSubtractAvailableUseCase
import com.tangem.domain.tokens.repository.CurrenciesRepository
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.isGasless
import com.tangem.domain.transaction.usecase.CreateTransferTransactionUseCase
import com.tangem.domain.transaction.usecase.ReportSendIntentHashUseCase
import com.tangem.domain.transaction.usecase.SendTransactionUseCase
import com.tangem.domain.transaction.usecase.gasless.CreateAndSendGaslessTransactionUseCase
import com.tangem.domain.txhistory.usecase.GetExplorerTransactionUrlUseCase
import com.tangem.domain.utils.convertToSdkAmount
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.BlockaidSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ErrorSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.JointAccountError
import com.tangem.features.jointaccount.analytics.JointBlockaidAnalyticsSender
import com.tangem.features.jointaccount.blockaid.JointBlockaidSheetKind
import com.tangem.common.ui.blockaid.BlockaidSheetUM
import com.tangem.features.send.api.analytics.CommonSendAnalyticEvents
import com.tangem.features.send.api.analytics.CommonSendAnalyticEvents.SendScreenSource
import com.tangem.features.send.api.subcomponents.amount.SendAmountReduceTrigger
import com.tangem.features.send.api.subcomponents.destination.entity.DestinationUM
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorCheckReloadListener
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorCheckReloadTrigger
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorReloadTrigger
import com.tangem.features.send.api.subcomponents.feeSelector.callbacks.FeeSelectorModelCallback
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeNonce
import com.tangem.features.send.api.subcomponents.feeSelector.params.FeeSelectorParams.FeeStateConfiguration
import com.tangem.features.send.api.subcomponents.feeSelector.utils.FeeCalculationUtils.checkAndCalculateSubtractedAmount
import com.tangem.features.send.api.subcomponents.notifications.SendNotificationsComponent
import com.tangem.features.send.api.subcomponents.notifications.SendNotificationsComponent.Params.NotificationData
import com.tangem.features.send.api.subcomponents.notifications.SendNotificationsUpdateListener
import com.tangem.features.send.api.subcomponents.notifications.SendNotificationsUpdateTrigger
import com.tangem.features.send.common.CommonSendRoute
import com.tangem.features.send.common.SendBalanceUpdater
import com.tangem.features.send.common.SendConfirmAlertFactory
import com.tangem.features.send.common.ui.state.ConfirmUM
import com.tangem.features.send.common.ui.state.SendSignaturesUM
import com.tangem.features.send.impl.R
import com.tangem.features.send.mcp.model.sendIntentReportErrorCode
import com.tangem.features.send.send.analytics.SendAnalyticHelper
import com.tangem.features.send.send.confirm.SendConfirmComponent
import com.tangem.features.send.send.confirm.model.transformers.*
import com.tangem.features.send.send.joint.JointSendDelegate
import com.tangem.features.send.send.ui.state.SendUM
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.extensions.orZero
import com.tangem.utils.extensions.stripZeroPlainString
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.transformer.update
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM as FeeSelectorUMRedesigned

@Suppress("LongParameterList", "LargeClass")
@Stable
@ModelScoped
internal class SendConfirmModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val router: Router,
    private val isSendTapHelpEnabledUseCase: IsSendTapHelpEnabledUseCase,
    private val neverShowTapHelpUseCase: NeverShowTapHelpUseCase,
    private val createTransferTransactionUseCase: CreateTransferTransactionUseCase,
    private val sendTransactionUseCase: SendTransactionUseCase,
    private val saveBlockchainErrorUseCase: SaveBlockchainErrorUseCase,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val getExplorerTransactionUrlUseCase: GetExplorerTransactionUrlUseCase,
    private val isAmountSubtractAvailableUseCase: IsAmountSubtractAvailableUseCase,
    private val feeSelectorCheckReloadListener: FeeSelectorCheckReloadListener,
    private val feeSelectorCheckReloadTrigger: FeeSelectorCheckReloadTrigger,
    private val notificationsUpdateTrigger: SendNotificationsUpdateTrigger,
    private val notificationsUpdateListener: SendNotificationsUpdateListener,
    private val alertFactory: SendConfirmAlertFactory,
    private val backupErrorWarningSender: BackupErrorWarningSender,
    private val sendAnalyticHelper: SendAnalyticHelper,
    private val urlOpener: UrlOpener,
    private val shareManager: ShareManager,
    private val feeSelectorReloadTrigger: FeeSelectorReloadTrigger,
    private val sendAmountReduceTrigger: SendAmountReduceTrigger,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val manageCryptoCurrenciesUseCase: ManageCryptoCurrenciesUseCase,
    private val currenciesRepository: CurrenciesRepository,
    private val createAndSendGaslessTransactionUseCase: CreateAndSendGaslessTransactionUseCase,
    private val isHighNetworkFeeUseCase: IsHighNetworkFeeUseCase,
    private val jointSendDelegate: JointSendDelegate,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
    private val blockaidAnalyticsSender: JointBlockaidAnalyticsSender,
    private val recordTokenTransferFromSendUseCase: RecordTokenTransferFromSendUseCase,
    private val reportSendIntentHashUseCase: ReportSendIntentHashUseCase,
    sendBalanceUpdaterFactory: SendBalanceUpdater.Factory,
    private val appScope: AppCoroutineScope,
) : Model(), SendConfirmClickIntents, FeeSelectorModelCallback, SendNotificationsComponent.ModelCallback {

    private val params: SendConfirmComponent.Params = paramsContainer.require()

    private val analyticsCategoryName = params.analyticsCategoryName
    private val userWallet = params.userWallet
    private val jointAccount = params.accountFlow.value as? Account.Joint
    private val appCurrency = params.appCurrency
    private val cryptoCurrencyStatus = params.cryptoCurrencyStatus
    private val cryptoCurrency = cryptoCurrencyStatus.currency

    private val sendBalanceUpdater = sendBalanceUpdaterFactory.create(cryptoCurrency, userWallet)

    private val _uiState = MutableStateFlow(params.state)
    val uiState = _uiState.asStateFlow()

    val isBalanceHiddenFlow: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val amountState
        get() = uiState.value.amountUM as? AmountState.Data
    private val destinationUM
        get() = uiState.value.destinationUM as? DestinationUM.Content
    private val feeUMV2
        get() = uiState.value.feeSelectorUM as? FeeSelectorUMRedesigned.Content

    val confirmData: ConfirmData
        get() = ConfirmData(
            enteredAmount = amountState?.amountTextField?.cryptoAmount?.value,
            enteredMemo = destinationUM?.memoTextField?.value,
            reduceAmountBy = amountState?.reduceAmountBy.orZero(),
            isIgnoreReduce = amountState?.isIgnoreReduce == true,
            enteredDestination = destinationUM?.addressTextField?.actualAddress,
            fee = feeUMV2?.selectedFeeItem?.fee,
            feeError = (uiState.value.feeSelectorUM as? FeeSelectorUMRedesigned.Error)?.error,
        )

    val jointBlockaidNavigation = SlotNavigation<JointBlockaidSheetKind>()

    private var pendingJointOperation: PendingJointOperation? = null

    private var shownJointBlockaidSheet: JointBlockaidSheetKind? = null

    private var sendIdleTimer: Long = 0L
    private var isAmountSubtractAvailable = false
    internal var feeStateConfiguration: FeeStateConfiguration = FeeStateConfiguration.None

    init {
        updateAmountSubtractAvailability()
        subscribeOnNotificationsUpdateTrigger()
        subscribeOnCheckFeeResultUpdates()
        initialState()
        subscribeOnBalanceHidden()
        subscribeOnTapHelpUpdates()
    }

    /**
     * Applies the fields editable outside Confirm (amount, destination) from the parent's [state].
     * Confirm-local fields (confirmUM, feeSelectorUM) must be kept — the parent's copies of them
     * stay stale until a successful send.
     */
    fun updateEditedState(state: SendUM) {
        _uiState.update { current ->
            current.copy(
                amountUM = state.amountUM.takeUnless { it is AmountState.Empty } ?: current.amountUM,
                destinationUM = state.destinationUM
                    .takeIf { it is DestinationUM.Content && it.isInitialized }
                    ?: current.destinationUM,
            )
        }
        onFeeReload()
        updateConfirmNotifications()
    }

    fun onAmountResult(amountUM: AmountState) {
        _uiState.update { it.copy(amountUM = amountUM) }
        updateConfirmNotifications()
    }

    fun onDestinationResult(destinationUM: DestinationUM) {
        val previousAddress = this.destinationUM?.addressTextField?.actualAddress
        _uiState.update { it.copy(destinationUM = destinationUM) }
        updateConfirmNotifications()
        val content = destinationUM as? DestinationUM.Content ?: return
        if (!content.isInitialized) return
        params.callback.onDestinationResult(destinationUM)
        if (content.addressTextField.actualAddress != previousAddress) onFeeReload()
    }

    override fun onFeeReload() {
        modelScope.launch {
            feeSelectorReloadTrigger.triggerUpdate()
        }
    }

    override fun onAmountReduceTo(reduceTo: BigDecimal) {
        modelScope.launch {
            sendAmountReduceTrigger.triggerReduceTo(reduceTo)
        }
    }

    override fun onAmountReduceBy(reduceBy: BigDecimal, reduceByDiff: BigDecimal) {
        modelScope.launch {
            sendAmountReduceTrigger.triggerReduceBy(
                AmountReduceByTransformer.ReduceByData(
                    reduceAmountBy = reduceBy,
                    reduceAmountByDiff = reduceByDiff,
                ),
            )
        }
    }

    override fun onAmountIgnore() {
        modelScope.launch {
            sendAmountReduceTrigger.triggerIgnoreReduce()
        }
    }

    override fun showEditDestination() {
        modelScope.launch {
            neverShowTapHelpUseCase()
            analyticsEventHandler.send(
                CommonSendAnalyticEvents.ScreenReopened(
                    categoryName = analyticsCategoryName,
                    source = SendScreenSource.Address,
                ),
            )
            router.push(CommonSendRoute.Destination(isEditMode = true))
        }
    }

    override fun showEditAmount() {
        modelScope.launch {
            neverShowTapHelpUseCase()
            analyticsEventHandler.send(
                CommonSendAnalyticEvents.ScreenReopened(
                    categoryName = analyticsCategoryName,
                    source = SendScreenSource.Amount,
                ),
            )
            router.push(CommonSendRoute.Amount(isEditMode = true))
        }
    }

    override fun onSendClick() {
        backupErrorWarningSender.forAddress(
            scope = modelScope,
            address = { confirmData.enteredDestination },
            onProceed = if (jointAccount != null) ::createJointOperation else ::startSending,
        )
    }

    private fun createJointOperation() {
        val account = jointAccount ?: return
        val amountValue = amountState?.amountTextField?.cryptoAmount?.value ?: return
        val feeValue = confirmData.fee?.amount?.value ?: return
        _uiState.update(SendConfirmSendingStateTransformer(isSending = true))

        // The Safe never takes the fee out of the amount by itself, so what the confirm step showed as subtracted
        // has to be subtracted here, the same way the regular send does before building its transaction
        val feeCurrencyStatus = getCurrencyStatusForFeePayment()
        val sendingAmount = checkAndCalculateSubtractedAmount(
            isAmountSubtractAvailable = isAmountSubtractAvailable,
            cryptoCurrencyStatus = feeCurrencyStatus,
            amountValue = amountValue,
            feeValue = feeValue,
            reduceAmountBy = confirmData.reduceAmountBy.orZero(),
        )
        modelScope.launch {
            if (ensureWalletLinkedUseCase(userWallet)) {
                prepareJointOperation(account = account, amount = sendingAmount, feeStatus = feeCurrencyStatus)
            } else {
                _uiState.update(SendConfirmSendingStateTransformer(isSending = false))
            }
        }
    }

    private suspend fun prepareJointOperation(
        account: Account.Joint,
        amount: BigDecimal,
        feeStatus: CryptoCurrencyStatus,
    ) {
        val feeToken = feeStatus.currency
        jointSendDelegate
            .prepareOperation(
                account = account,
                // The fee was estimated over the status of the moment, so the operation is built over it as well:
                // the one the screen opened with may no longer say whether the token is in Yield Mode
                currencyStatus = params.cryptoCurrencyStatusFlow.value,
                amount = amount,
                destinationUM = uiState.value.destinationUM,
                feeTokenStatus = feeStatus.takeIf { isFeeInSmartGasToken() },
            )
            .fold(
                ifLeft = { error ->
                    if (error is JointOperationCreateError.AlreadyCreated) {
                        onJointOperationCreated(account = account, feeToken = feeToken)
                    } else {
                        showJointOperationError(error)
                    }
                },
                ifRight = { prepared -> onJointOperationPrepared(prepared = prepared, feeToken = feeToken) },
            )
    }

    private suspend fun onJointOperationPrepared(prepared: PreparedJointOperation.Creation, feeToken: CryptoCurrency) {
        blockaidAnalyticsSender.sendCheck(
            source = BlockaidSource.CreateOperation,
            verdict = prepared.verdict,
            blockchain = cryptoCurrency.network.name,
        )
        when (val kind = JointBlockaidSheetKind.of(prepared.verdict)) {
            null -> submitJointOperation(prepared = prepared, feeToken = feeToken)
            JointBlockaidSheetKind.RISKY -> {
                pendingJointOperation = PendingJointOperation(prepared = prepared, feeToken = feeToken)
                showJointBlockaidSheet(kind = kind)
            }
            JointBlockaidSheetKind.MALICIOUS -> showJointBlockaidSheet(kind = kind)
        }
    }

    private suspend fun submitJointOperation(prepared: PreparedJointOperation.Creation, feeToken: CryptoCurrency) {
        jointSendDelegate
            .submitOperation(prepared = prepared)
            .fold(
                ifLeft = ::showJointOperationError,
                ifRight = { result ->
                    when (result) {
                        SubmitResult.Created -> onJointOperationCreated(prepared.account, feeToken)
                        is SubmitResult.Rebuilt -> onJointOperationPrepared(result.prepared, feeToken)
                    }
                },
            )
    }

    private fun onJointOperationCreated(account: Account.Joint, feeToken: CryptoCurrency) {
        sendJointOperationCreatedAnalytics(account = account, feeToken = feeToken)
        _uiState.update(SendConfirmJointOperationCreatedTransformer(createdAt = System.currentTimeMillis()))
        params.callback.onResult(uiState.value)
        params.onSendTransaction()
    }

    private fun showJointBlockaidSheet(kind: JointBlockaidSheetKind) {
        blockaidAnalyticsSender.sendSheetShown(
            source = BlockaidSource.CreateOperation,
            kind = kind,
            blockchain = cryptoCurrency.network.name,
        )
        shownJointBlockaidSheet = kind
        jointBlockaidNavigation.activate(kind)
    }

    fun restoreJointBlockaidSheet() {
        shownJointBlockaidSheet?.let(jointBlockaidNavigation::activate)
    }

    fun jointBlockaidSheetUM(kind: JointBlockaidSheetKind): BlockaidSheetUM = when (kind) {
        JointBlockaidSheetKind.RISKY -> BlockaidSheetUM.risky(
            primaryButton = BlockaidSheetUM.ButtonUM(
                text = resourceReference(R.string.joint_blockaid_create_anyway),
                hasTangemIcon = userWallet is UserWallet.Cold,
                onClick = ::onCreateAnywayClick,
            ),
            secondaryButton = BlockaidSheetUM.ButtonUM(
                text = resourceReference(R.string.common_cancel),
                onClick = ::closeJointBlockaidSheet,
            ),
            onClose = ::closeJointBlockaidSheet,
        )
        JointBlockaidSheetKind.MALICIOUS -> BlockaidSheetUM.malicious(
            primaryButton = BlockaidSheetUM.ButtonUM(
                text = resourceReference(R.string.common_got_it),
                onClick = ::closeJointBlockaidSheet,
            ),
            onClose = ::closeJointBlockaidSheet,
        )
    }

    private fun onCreateAnywayClick() {
        val pending = pendingJointOperation ?: return
        pendingJointOperation = null
        dismissJointBlockaidSheet()
        blockaidAnalyticsSender.sendSignAnyway(
            source = BlockaidSource.CreateOperation,
            blockchain = cryptoCurrency.network.name,
        )
        modelScope.launch { submitJointOperation(prepared = pending.prepared, feeToken = pending.feeToken) }
    }

    private fun closeJointBlockaidSheet() {
        pendingJointOperation = null
        dismissJointBlockaidSheet()
        _uiState.update(SendConfirmSendingStateTransformer(isSending = false))
    }

    private fun dismissJointBlockaidSheet() {
        shownJointBlockaidSheet = null
        jointBlockaidNavigation.dismiss()
    }

    private fun sendJointOperationCreatedAnalytics(account: Account.Joint, feeToken: CryptoCurrency) {
        val sendUM = uiState.value
        val signaturesUM = (sendUM.confirmUM as? ConfirmUM.Content)?.signaturesUM
        if (signaturesUM == null) {
            TangemLogger.e("Send confirm: no joint composition on the confirm step, the success events are not sent")
            return
        }
        // The success screen replaces this step right away and cancels modelScope
        appScope.launch(dispatchers.default) {
            sendAnalyticHelper.sendSuccessAnalytics(
                cryptoCurrency = cryptoCurrency,
                sendUM = sendUM,
                feeToken = feeToken,
                account = account,
                jointComposition = AnalyticsParam.JointComposition(
                    membersCount = signaturesUM.membersCount,
                    threshold = signaturesUM.threshold,
                ),
            )
        }
    }

    private fun showJointOperationError(error: JointOperationCreateError) {
        _uiState.update(SendConfirmSendingStateTransformer(isSending = false))
        sendJointOperationError(error)
        when (error) {
            is JointOperationCreateError.UserCancelled,
            is JointOperationCreateError.AlreadyCreated,
            -> Unit
            is JointOperationCreateError.SlotBusy -> alertFactory.getJointSlotBusyState()
            is JointOperationCreateError.AccountNotReady -> alertFactory.getJointAccountNotReadyState()
            is JointOperationCreateError.NetworkStateMoved,
            is JointOperationCreateError.RefundReceiverMoved,
            -> alertFactory.getJointNetworkStateMovedState()
            is JointOperationCreateError.Malicious -> showJointBlockaidSheet(kind = JointBlockaidSheetKind.MALICIOUS)
            is JointOperationCreateError.CompositionMismatch -> {
                TangemLogger.e("Unable to create the joint operation: $error")
                alertFactory.getJointSendBlockedState(onSupportClick = { onFailedTxEmailClick(error.toString()) })
            }
            is JointOperationCreateError.Failed -> {
                TangemLogger.e("Unable to create the joint operation", error.cause)
                alertFactory.getGenericErrorState(
                    onFailedTxEmailClick = { onFailedTxEmailClick(error.cause.localizedMessage.orEmpty()) },
                )
            }
            is JointOperationCreateError.InvalidPayload,
            is JointOperationCreateError.YieldStateReached,
            is JointOperationCreateError.YieldStateMoved,
            -> {
                TangemLogger.e("Unable to create the joint operation: $error")
                alertFactory.getGenericErrorState(onFailedTxEmailClick = { onFailedTxEmailClick(error.toString()) })
            }
        }
    }

    private fun sendJointOperationError(error: JointOperationCreateError) {
        val analyticsEvent = when (error) {
            is JointOperationCreateError.UserCancelled,
            is JointOperationCreateError.Malicious,
            is JointOperationCreateError.AlreadyCreated,
            -> return
            is JointOperationCreateError.Failed -> JointAccountError(
                source = ErrorSource.CreateOperation,
                cause = error.cause,
            )
            else -> JointAccountError(source = ErrorSource.CreateOperation, errorMessage = error.toString())
        }
        analyticsEventHandler.send(analyticsEvent)
    }

    private fun startSending() {
        _uiState.update(SendConfirmSendingStateTransformer(isSending = true))
        if (SystemClock.elapsedRealtime() - sendIdleTimer < CHECK_FEE_UPDATE_DELAY) {
            verifyAndSendTransaction()
        } else {
            modelScope.launch {
                feeSelectorCheckReloadTrigger.triggerCheckUpdate()
            }
        }
    }

    override fun onExploreClick() {
        val confirmUM = uiState.value.confirmUM as? ConfirmUM.Success ?: return
        analyticsEventHandler.send(CommonSendAnalyticEvents.ExploreButtonClicked(analyticsCategoryName))
        urlOpener.openUrl(confirmUM.txUrl)
    }

    override fun onShareClick() {
        val confirmUM = uiState.value.confirmUM as? ConfirmUM.Success ?: return
        analyticsEventHandler.send(CommonSendAnalyticEvents.ShareButtonClicked(analyticsCategoryName))
        shareManager.shareText(confirmUM.txUrl)
    }

    override fun onFailedTxEmailClick(errorMessage: String) {
        val amountValue = amountState?.amountTextField?.cryptoAmount?.value
        val feeValue = confirmData.fee?.amount?.value

        val receivingAmount = if (amountValue != null && feeValue != null) {
            checkAndCalculateSubtractedAmount(
                isAmountSubtractAvailable = isAmountSubtractAvailable,
                cryptoCurrencyStatus = cryptoCurrencyStatus,
                amountValue = confirmData.enteredAmount.orZero(),
                feeValue = feeValue,
                reduceAmountBy = confirmData.reduceAmountBy,
            )
        } else {
            null
        }

        val amount = receivingAmount?.convertToSdkAmount(cryptoCurrencyStatus)

        saveBlockchainErrorUseCase(
            error = BlockchainErrorInfo(
                errorMessage = errorMessage,
                networkId = cryptoCurrency.network.id,
                destinationAddress = confirmData.enteredDestination.orEmpty(),
                tokenSymbol = if (amount?.type is AmountType.Token) {
                    amount.currencySymbol
                } else {
                    ""
                },
                amount = amount?.value?.stripZeroPlainString() ?: "unknown",
                fee = feeValue?.convertToSdkAmount(cryptoCurrencyStatus)
                    ?.value?.stripZeroPlainString() ?: "unknown",
            ),
        )

        modelScope.launch {
            val metaInfo = getWalletMetaInfoUseCase.invoke(userWallet.walletId).getOrNull() ?: return@launch
            analyticsEventHandler.send(Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.Send))
            sendFeedbackEmailUseCase(type = FeedbackEmailType.TransactionSendingProblem(walletMetaInfo = metaInfo))
        }
    }

    fun onBackClick() {
        analyticsEventHandler.send(
            CommonSendAnalyticEvents.CloseButtonClicked(
                categoryName = analyticsCategoryName,
                source = SendScreenSource.Confirm,
                isFromSummary = true,
                isValid = uiState.value.confirmUM.isPrimaryButtonEnabled,
            ),
        )
    }

    private fun initialState() {
        val confirmUM = uiState.value.confirmUM

        modelScope.launch {
            val isShowTapHelp = jointAccount == null && isSendTapHelpEnabledUseCase.invokeSync().getOrElse { false }
            if (confirmUM is ConfirmUM.Empty) {
                val signaturesUM = if (jointAccount != null) {
                    loadSignaturesUM(account = jointAccount) ?: return@launch
                } else {
                    null
                }
                _uiState.update { state ->
                    state.copy(
                        confirmUM = SendConfirmInitialStateTransformer(
                            isShowTapHelp = isShowTapHelp,
                            walletName = stringReference(userWallet.name),
                            signaturesUM = signaturesUM,
                        ).transform(uiState.value.confirmUM),
                        confirmData = confirmData,
                    )
                }
                updateConfirmNotifications()
            }
        }
    }

    private suspend fun loadSignaturesUM(account: Account.Joint): SendSignaturesUM? {
        val jointAccount = jointSendDelegate.findJointAccount(userWalletId = userWallet.walletId, account = account)
        if (jointAccount == null) {
            TangemLogger.e("Send confirm: the joint account ${account.accountId.value} is not in the store")
            alertFactory.getGenericErrorState(
                onFailedTxEmailClick = { onFailedTxEmailClick("") },
                popBack = router::pop,
            )
            return null
        }
        return SendSignaturesUM(
            threshold = jointAccount.threshold,
            membersCount = jointAccount.membersCount,
            isFirstOperation = !jointSendDelegate.isSafeDeployed(
                userWalletId = userWallet.walletId,
                network = cryptoCurrencyStatus.currency.network,
            ),
        )
    }

    /** The fee of a Safe operation is a single figure, so there is nothing to tap and change */
    private fun subscribeOnTapHelpUpdates() {
        if (jointAccount != null) return
        isSendTapHelpEnabledUseCase().getOrNull()
            ?.onEach { showTapHelp ->
                _uiState.update { state ->
                    val confirmUM = state.confirmUM as? ConfirmUM.Content
                    state.copy(confirmUM = confirmUM?.copy(isShowTapHelp = showTapHelp) ?: state.confirmUM)
                }
            }?.launchIn(modelScope)
    }

    private fun subscribeOnNotificationsUpdateTrigger() {
        notificationsUpdateListener.hasErrorFlow
            .onEach { hasError ->
                _uiState.update { state ->
                    val feeUM = state.feeSelectorUM as? FeeSelectorUMRedesigned.Content
                    state.copy(
                        confirmUM = (state.confirmUM as? ConfirmUM.Content)?.copy(
                            isPrimaryButtonEnabled = !hasError && feeUM != null,
                        ) ?: state.confirmUM,
                    )
                }
            }
            .launchIn(modelScope)
    }

    private fun stopSending() {
        _uiState.update(SendConfirmSendingStateTransformer(isSending = false))
    }

    private fun verifyAndSendTransaction() {
        val amountValue = amountState?.amountTextField?.cryptoAmount?.value ?: return stopSending()
        // A blank recipient is deliberately not filtered out here: it is rejected while the transaction is built,
        // so it surfaces as the regular error alert.
        val destination = destinationUM?.addressTextField?.actualAddress ?: return stopSending()
        val memo = destinationUM?.memoTextField?.value
        val fee = feeUMV2?.selectedFeeItem?.fee
        val nonce = (feeUMV2?.feeNonce as? FeeNonce.Nonce)?.nonce
        val feeValue = fee?.amount?.value ?: return stopSending()

        val receivingAmount = checkAndCalculateSubtractedAmount(
            isAmountSubtractAvailable = isAmountSubtractAvailable,
            cryptoCurrencyStatus = getCurrencyStatusForFeePayment(),
            amountValue = amountValue,
            feeValue = feeValue,
            reduceAmountBy = confirmData.reduceAmountBy.orZero(),
        )

        // Taken before the transaction is built: a yield-supply send is rewritten to a zero amount sent to the
        // yield module, which is not what the user transferred.
        val transfer = SentTransfer(
            amount = receivingAmount,
            recipient = destination,
            memo = confirmData.enteredMemo,
            decimals = cryptoCurrency.decimals,
            networkRawId = cryptoCurrency.network.rawId,
            enteredRecipient = destinationUM?.addressTextField?.value,
        )

        modelScope.launch {
            createTransferTransactionUseCase(
                amount = receivingAmount.convertToSdkAmount(cryptoCurrencyStatus),
                fee = fee,
                memo = memo,
                nonce = nonce,
                destination = destination,
                userWalletId = userWallet.walletId,
                network = cryptoCurrency.network,
            ).fold(
                ifLeft = { error ->
                    TangemLogger.e("Error", error)
                    _uiState.update(SendConfirmSendingStateTransformer(isSending = false))
                    alertFactory.getGenericErrorState(
                        onFailedTxEmailClick = {
                            onFailedTxEmailClick(error.localizedMessage.orEmpty())
                        },
                    )
                },
                ifRight = { txData ->
                    sendTransaction(txData, transfer)
                },
            )
        }
    }

    private suspend fun sendTransaction(txData: TransactionData.Uncompiled, transfer: SentTransfer) {
        val feeExtended = feeUMV2?.feeExtraInfo?.transactionFeeExtended
        val feeToken = getCurrencyStatusForFeePayment().currency

        val result = if (feeExtended?.isGasless == true) {
            createAndSendGaslessTransactionUseCase(
                userWallet = userWallet,
                transactionData = txData,
                fee = feeExtended,
            )
        } else {
            sendTransactionUseCase(
                txData = txData,
                userWallet = userWallet,
                network = cryptoCurrency.network,
            )
        }

        _uiState.update(SendConfirmSendingStateTransformer(isSending = false))

        result.fold(
            ifLeft = { error ->
                if (error is SendTransactionError.GaslessFeeIncreased) onFeeReload()
                alertFactory.getSendTransactionErrorState(
                    error = error,
                    popBack = params.onCloseFlow,
                    onFailedTxEmailClick = ::onFailedTxEmailClick,
                )
                analyticsEventHandler.send(
                    CommonSendAnalyticEvents.TransactionError(
                        categoryName = analyticsCategoryName,
                        token = cryptoCurrency.symbol,
                        blockchain = cryptoCurrency.network.name,
                        errorCode = error.getAnalyticsDescription(),
                    ),
                )
            },
            ifRight = { txHash ->
                updateTransactionStatus(txData, txHash)
                reportIntentHashIfNeeded(transfer = transfer, txHash = txHash.ifEmpty { txData.hash.orEmpty() })
                addTokenToWalletIfNeeded()
                sendBalanceUpdater.scheduleUpdates()
                val sentUM = uiState.value
                val sentAccount = params.accountFlow.value
                // The success screen replaces this step right away and cancels modelScope
                appScope.launch(dispatchers.default) {
                    sendAnalyticHelper.sendSuccessAnalytics(
                        cryptoCurrency = cryptoCurrency,
                        sendUM = sentUM,
                        account = sentAccount,
                        feeToken = feeToken,
                    )
                    recordTokenTransferFromSendUseCase(
                        userWalletId = userWallet.walletId,
                        sourceAccount = sentAccount,
                        currency = cryptoCurrency,
                        destinationAddress = confirmData.enteredDestination.orEmpty(),
                    )
                }
                params.callback.onResult(uiState.value)
                params.onSendTransaction()
            },
        )
    }

    private fun reportIntentHashIfNeeded(transfer: SentTransfer, txHash: String) {
        val intent = params.intent ?: return
        if (txHash.isEmpty()) {
            TangemLogger.e("No transaction hash to report for send intent ${intent.id}")
            analyticsEventHandler.send(
                McpIntentAnalyticsEvent.IntentReportFailed(intentId = intent.id, errorCode = NO_TX_HASH_ERROR_CODE),
            )
            return
        }
        val completedEvent = McpIntentAnalyticsEvent.IntentCompleted(
            intentId = intent.id,
            blockchain = cryptoCurrency.network.name,
            token = cryptoCurrency.symbol,
            isModified = intent.isModifiedBy(transfer),
        )

        appScope.launch {
            reportSendIntentHashUseCase(intentId = intent.id, txHash = txHash)
                .onRight { analyticsEventHandler.send(completedEvent) }
                .onLeft { error ->
                    TangemLogger.e("Gave up reporting the hash of send intent ${intent.id}", error)
                    analyticsEventHandler.send(
                        McpIntentAnalyticsEvent.IntentReportFailed(
                            intentId = intent.id,
                            errorCode = sendIntentReportErrorCode(error),
                        ),
                    )
                }
        }
    }

    private fun isFeeInSmartGasToken(): Boolean =
        feeUMV2?.feeExtraInfo?.transactionFeeExtended?.transactionFee?.normal is Fee.Ethereum.TokenCurrency

    private fun getCurrencyStatusForFeePayment(): CryptoCurrencyStatus {
        val feeExtended = feeUMV2?.feeExtraInfo?.transactionFeeExtended
        // A joint send pays in a Smart Gas token through the Safe, not through a relayer, so it is not gasless
        val isFeeInToken = feeExtended?.isGasless == true || isFeeInSmartGasToken()
        return if (isFeeInToken) {
            feeUMV2?.feeExtraInfo?.feeCryptoCurrencyStatus ?: cryptoCurrencyStatus
        } else {
            params.feeCryptoCurrencyStatus
        }
    }

    private fun addTokenToWalletIfNeeded() {
        if (cryptoCurrency !is CryptoCurrency.Token) return
        val wallets = destinationUM?.wallets ?: return

        // EVM chains share the same address across networks, so matching by address alone can resolve a destination
        // on a different chain. Adding the token there would store this chain's contract address under that network.
        val receivingUserWallet = wallets
            .firstOrNull { recipient ->
                recipient.address == confirmData.enteredDestination &&
                    recipient.network?.rawId == cryptoCurrency.network.rawId
            }
            ?: return

        val network = receivingUserWallet.network ?: return

        modelScope.launch(dispatchers.default) {
            val accountId = receivingUserWallet.accountId ?: return@launch

            val tokenToAdd = currenciesRepository.createTokenCurrency(cryptoCurrency, network)
            manageCryptoCurrenciesUseCase(accountId = accountId, add = tokenToAdd)
                .onLeft { TangemLogger.e("Error", it) }
        }
    }

    private fun updateTransactionStatus(txData: TransactionData.Uncompiled, txHash: String) {
        val txUrl = getExplorerTransactionUrlUseCase(
            txHash = txHash.ifEmpty { txData.hash.orEmpty() },
            currency = cryptoCurrency,
        ).getOrNull().orEmpty()
        _uiState.update(SendConfirmSentStateTransformer(txData, txUrl))
    }

    private fun subscribeOnCheckFeeResultUpdates() {
        feeSelectorCheckReloadListener.checkReloadResultFlow.onEach { isFeeResultSuccess ->
            sendIdleTimer = SystemClock.elapsedRealtime()
            if (isFeeResultSuccess) {
                _uiState.update(SendConfirmSendingStateTransformer(isSending = true))
                verifyAndSendTransaction()
            } else {
                _uiState.update(SendConfirmSendingStateTransformer(isSending = false))
            }
        }.launchIn(modelScope)
    }

    private fun subscribeOnBalanceHidden() {
        getBalanceHidingSettingsUseCase()
            .conflate()
            .distinctUntilChanged()
            .onEach { balanceHidingSettings ->
                isBalanceHiddenFlow.update { balanceHidingSettings.isBalanceHidden }
            }
            .launchIn(modelScope)
    }

    private fun updateConfirmNotifications() {
        modelScope.launch {
            val feeCryptoCurrencyStatus = getCurrencyStatusForFeePayment()
            notificationsUpdateTrigger.triggerUpdate(
                data = NotificationData(
                    destinationAddress = confirmData.enteredDestination.orEmpty(),
                    memo = confirmData.enteredMemo,
                    amountValue = confirmData.enteredAmount.orZero(),
                    reduceAmountBy = confirmData.reduceAmountBy.orZero(),
                    isIgnoreReduce = confirmData.isIgnoreReduce,
                    fee = confirmData.fee,
                    feeError = confirmData.feeError,
                    feeCryptoCurrencyStatus = feeCryptoCurrencyStatus,
                ),
            )
            val isHighNetworkFee = isHighNetworkFee(feeCryptoCurrencyStatus.currency)
            val balance = cryptoCurrencyStatus.value.amount.orZero()
            val feeValue = confirmData.fee?.amount?.value.orZero()
            val isTotalSendingMoreThanBalance = confirmData.enteredAmount.orZero() + feeValue > balance
            val isFeeSubtractedFromAmount = isAmountSubtractAvailable && isTotalSendingMoreThanBalance
            // Fee alone can't be covered by the balance → nothing can be sent, footer must show $0.
            val isFeeExceedingBalance = isAmountSubtractAvailable && feeValue > balance

            _uiState.update { state ->
                state.copy(
                    confirmUM = SendConfirmationNotificationsTransformerV2(
                        feeSelectorUM = uiState.value.feeSelectorUM,
                        amountUM = uiState.value.amountUM,
                        analyticsEventHandler = analyticsEventHandler,
                        cryptoCurrency = cryptoCurrencyStatus.currency,
                        appCurrency = appCurrency,
                        analyticsCategoryName = params.analyticsCategoryName,
                        isHighNetworkFee = isHighNetworkFee,
                        isFeeSubtractedFromAmount = isFeeSubtractedFromAmount,
                        isFeeExceedingBalance = isFeeExceedingBalance,
                    ).transform(uiState.value.confirmUM),
                )
            }
        }
    }

    private suspend fun isHighNetworkFee(feeCurrency: CryptoCurrency): Boolean {
        val feeAmount = confirmData.fee?.amount?.value ?: return false
        return isHighNetworkFeeUseCase(feeCurrency, feeAmount)
    }

    fun primaryButtonUM(confirmUM: ConfirmUM): NavigationButton {
        val isContent = confirmUM is ConfirmUM.Content
        val isReadyToSend = isContent && !confirmUM.isSending
        val isHoldToConfirm = userWallet.isHotWallet && isContent
        return NavigationButton(
            textReference = getPrimaryButtonText(confirmUM, isHoldToConfirm),
            iconRes = walletInterationIcon(userWallet),
            isIconVisible = isReadyToSend && !isHoldToConfirm,
            isEnabled = confirmUM.isPrimaryButtonEnabled,
            isHapticClick = isReadyToSend,
            isHoldToConfirm = isHoldToConfirm,
            onClick = {
                when (confirmUM) {
                    is ConfirmUM.Success -> params.onCloseFlow()
                    is ConfirmUM.Content -> if (confirmUM.isSending) {
                        return@NavigationButton
                    } else {
                        onSendClick()
                    }
                    else -> return@NavigationButton
                }
            },
        )
    }

    private fun getPrimaryButtonText(confirmUM: ConfirmUM, isHoldToConfirm: Boolean): TextReference {
        return when {
            isHoldToConfirm && jointAccount != null -> resourceReference(R.string.joint_account_send_create_request)
            isHoldToConfirm -> resourceReference(R.string.common_send)
            confirmUM is ConfirmUM.Success -> resourceReference(R.string.common_close)
            confirmUM is ConfirmUM.Content && confirmUM.isSending -> resourceReference(R.string.send_sending)
            jointAccount != null -> resourceReference(R.string.joint_account_send_create_request)
            else -> resourceReference(R.string.common_send)
        }
    }

    override fun onFeeResult(feeSelectorUM: FeeSelectorUMRedesigned) {
        sendIdleTimer = SystemClock.elapsedRealtime()
        _uiState.update { it.copy(feeSelectorUM = feeSelectorUM) }
        updateAmountSubtractAvailability()
        updateConfirmNotifications()
    }

    private fun updateAmountSubtractAvailability() {
        modelScope.launch {
            val feeExtended = feeUMV2?.feeExtraInfo?.transactionFeeExtended
            isAmountSubtractAvailable = isAmountSubtractAvailableUseCase(
                userWalletId = userWallet.walletId,
                currency = cryptoCurrency,
                maybeGaslessFee = feeExtended?.let { it.feeTokenId to it.transactionFee.normal },
            ).getOrElse { false }
        }
    }

    private companion object {
        const val CHECK_FEE_UPDATE_DELAY = 10_000L
        const val NO_TX_HASH_ERROR_CODE = "no_hash"
    }
}

private data class PendingJointOperation(
    val prepared: PreparedJointOperation.Creation,
    val feeToken: CryptoCurrency,
)