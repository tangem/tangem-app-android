package com.tangem.features.yield.supply.impl.subcomponents.startearning.model

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import arrow.core.right
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyEnterCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.unwrapYieldModuleUpgrade
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.common.ui.cosign.CosignRequestBannerUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.account.status.usecase.GetFeePaidCryptoCurrencyStatusSyncUseCase
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.isHotWallet
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.YieldModuleSameTokenRule
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.isGasless
import com.tangem.domain.transaction.usecase.gasless.EstimateFeeForGaslessBatchUseCase
import com.tangem.domain.transaction.usecase.gasless.IsEvmGaslessFeeSupportedForNetwork
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.yield.supply.YieldSupplyRepository
import com.tangem.domain.yield.supply.models.YieldSupplyFee
import com.tangem.domain.yield.supply.models.YieldSupplyMaxFee
import com.tangem.domain.yield.supply.models.YieldSupplyPendingStatus
import com.tangem.domain.yield.supply.usecase.*
import com.tangem.features.send.api.subcomponents.feeSelector.callbacks.FeeSelectorModelCallback
import com.tangem.features.send.api.subcomponents.feeSelector.params.FeeSelectorParams
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.features.yield.supply.impl.R
import com.tangem.features.yield.supply.impl.common.YieldSupplyAlertFactory
import com.tangem.features.yield.supply.impl.common.YieldSupplyCurrencyStatusResolver
import com.tangem.features.yield.supply.impl.common.YieldSupplyFeeCurrencyChoice
import com.tangem.features.yield.supply.impl.common.YieldSupplyFeeLoads
import com.tangem.features.yield.supply.impl.common.YieldSupplySmartGas
import com.tangem.features.yield.supply.impl.common.YieldSupplySmartGasFee
import com.tangem.features.yield.supply.impl.common.YieldSupplyTxHistoryUpdater
import com.tangem.features.yield.supply.impl.common.toPickedFeeCurrencyError
import com.tangem.features.yield.supply.impl.common.entity.YieldSupplyActionUM
import com.tangem.features.yield.supply.impl.common.entity.YieldSupplyFeeUM
import com.tangem.features.yield.supply.impl.common.entity.transformer.YieldSupplyTransactionInProgressTransformer
import com.tangem.features.yield.supply.impl.common.entity.transformer.YieldSupplyTransactionReadyTransformer
import com.tangem.features.yield.supply.impl.common.createYieldSupplyFeeSelectorParams
import com.tangem.features.yield.supply.impl.common.feeAssetType
import com.tangem.features.yield.supply.impl.common.joint.YieldSupplyJointRequestDelegate
import com.tangem.features.yield.supply.impl.common.joint.YieldSupplyJointFee
import com.tangem.features.yield.supply.impl.common.joint.YieldSupplyJointSwitch
import com.tangem.features.yield.supply.impl.subcomponents.notifications.YieldSupplyNotificationsComponent
import com.tangem.features.yield.supply.impl.subcomponents.notifications.YieldSupplyNotificationsUpdateTrigger
import com.tangem.features.yield.supply.impl.subcomponents.notifications.entity.YieldSupplyNotificationData
import com.tangem.features.yield.supply.impl.subcomponents.startearning.YieldSupplyStartEarningComponent
import com.tangem.features.yield.supply.impl.subcomponents.startearning.model.transformers.YieldSupplyStartEarningFeeContentTransformer
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.extensions.orZero
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.transformer.update
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import kotlin.properties.Delegates

@Suppress("LongParameterList", "LargeClass")
@ModelScoped
internal class YieldSupplyStartEarningModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val analytics: AnalyticsEventHandler,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val currencyStatusResolver: YieldSupplyCurrencyStatusResolver,
    private val getFeePaidCryptoCurrencyStatusSyncUseCase: GetFeePaidCryptoCurrencyStatusSyncUseCase,
    private val yieldSupplyStartEarningUseCase: YieldSupplyStartEarningUseCase,
    private val yieldSupplyEstimateEnterFeeUseCase: YieldSupplyEstimateEnterFeeUseCase,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val yieldSupplyNotificationsUpdateTrigger: YieldSupplyNotificationsUpdateTrigger,
    private val yieldSupplyAlertFactory: YieldSupplyAlertFactory,
    private val yieldSupplyMinAmountUseCase: YieldSupplyMinAmountUseCase,
    private val yieldSupplyGetMaxFeeUseCase: YieldSupplyGetMaxFeeUseCase,
    private val yieldSupplyGetCurrentFeeUseCase: YieldSupplyGetCurrentFeeUseCase,
    private val yieldSupplyRepository: YieldSupplyRepository,
    private val yieldSupplyPendingTracker: YieldSupplyPendingTracker,
    private val appsFlyerRepository: AppsFlyerRepository,
    private val estimateFeeForGaslessBatchUseCase: EstimateFeeForGaslessBatchUseCase,
    private val yieldSupplyApplyEnterAmountUseCase: YieldSupplyApplyEnterAmountUseCase,
    private val yieldSupplySmartGas: YieldSupplySmartGas,
    isEvmGaslessFeeSupportedForNetwork: IsEvmGaslessFeeSupportedForNetwork,
    private val yieldSupplyTxHistoryUpdater: YieldSupplyTxHistoryUpdater,
    val jointRequestDelegate: YieldSupplyJointRequestDelegate,
) : Model(), YieldSupplyNotificationsComponent.ModelCallback {

    private val params: YieldSupplyStartEarningComponent.Params = paramsContainer.require()

    private val cryptoCurrency = params.cryptoCurrency
    private val userWalletId = params.userWalletId
    private var minAmount: BigDecimal by Delegates.notNull()
    var userWallet: UserWallet by Delegates.notNull()

    val cryptoCurrencyStatusFlow: StateFlow<CryptoCurrencyStatus>
        field = MutableStateFlow(
            CryptoCurrencyStatus(
                currency = cryptoCurrency,
                value = CryptoCurrencyStatus.Loading,
            ),
        )
    val feeCryptoCurrencyStatusFlow: StateFlow<CryptoCurrencyStatus>
        field = MutableStateFlow(
            CryptoCurrencyStatus(
                currency = cryptoCurrency,
                value = CryptoCurrencyStatus.Loading,
            ),
        )

    val uiState: StateFlow<YieldSupplyActionUM>
        field: MutableStateFlow<YieldSupplyActionUM> = MutableStateFlow(
            YieldSupplyActionUM(
                title = resourceReference(R.string.yield_module_start_earning),
                subtitle = resourceReference(
                    R.string.yield_module_start_earning_sheet_description,
                    wrappedList(cryptoCurrency.symbol),
                ),
                footer = resourceReference(
                    R.string.yield_module_start_earning_sheet_next_deposits_v2,
                    wrappedList(cryptoCurrency.symbol),
                ),
                footerLink = resourceReference(R.string.yield_module_start_earning_sheet_fee_policy),
                currencyIconState = CryptoCurrencyToIconStateConverter().convert(params.cryptoCurrency),
                yieldSupplyFeeUM = YieldSupplyFeeUM.Loading,
                isPrimaryButtonEnabled = false,
                isTransactionSending = false,
                isHoldToConfirmEnabled = false,
            ),
        )

    private val cryptoCurrencyStatus
        get() = cryptoCurrencyStatusFlow.value
    private var nativeFeeCurrencyStatus: CryptoCurrencyStatus = feeCryptoCurrencyStatusFlow.value
    private var appCurrency = AppCurrency.Default
    private val feeLoads = YieldSupplyFeeLoads()
    private var pickedFeeCurrencyStatus: CryptoCurrencyStatus? = null
    private var feeCurrencyChoice: YieldSupplyFeeCurrencyChoice? = null
    private var hiddenFeeTokenId: CryptoCurrency.ID? = null

    /** A joint account creates a request for signatures instead of sending the transaction itself */
    val isJointRequest = jointRequestDelegate.isRequired(cryptoCurrency)
    val jointBanner: StateFlow<CosignRequestBannerUM?> = observeJointBanner()
    private var jointFee: YieldSupplyJointFee? = null
    private val isSmartGasNetwork = isEvmGaslessFeeSupportedForNetwork(cryptoCurrency.network)

    init {
        analytics.send(
            YieldSupplyAnalytics.StartEarningScreen(
                token = params.cryptoCurrency.symbol,
                blockchain = params.cryptoCurrency.network.name,
            ),
        )
        modelScope.launch {
            appCurrency = getSelectedAppCurrencyUseCase.invokeSync().getOrElse { AppCurrency.Default }
            subscribeOnCurrencyStatusUpdates()
            subscribeOnNotificationsErrors()
        }
    }

    private fun isHeldOutsidePortfolio(): Boolean {
        return params.account.isHeldOutsidePortfolio
    }

    private suspend fun calculateMinAmount(cryptoCurrencyStatus: CryptoCurrencyStatus): BigDecimal {
        return yieldSupplyMinAmountUseCase(
            userWalletId = userWalletId,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            isHeldOutsidePortfolio = isHeldOutsidePortfolio(),
        ).getOrElse { BigDecimal.ZERO }
    }

    private suspend fun onLoadFee(load: Int, isJointRequestRebuilt: Boolean = false) {
        if (cryptoCurrencyStatus.value is CryptoCurrencyStatus.Loading || uiState.value.isTransactionSending) return
        if (!feeLoads.takeOver(load, currentCoroutineContext().job)) return

        uiState.update {
            it.copy(yieldSupplyFeeUM = YieldSupplyFeeUM.Loading)
        }

        val isHeldOutsidePortfolio = isHeldOutsidePortfolio()
        val maxFee = yieldSupplyGetMaxFeeUseCase(
            userWalletId = userWalletId,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            isHeldOutsidePortfolio = isHeldOutsidePortfolio,
        ).getOrNull()
        val estimatedFee = yieldSupplyGetCurrentFeeUseCase(
            userWalletId = userWalletId,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            isHeldOutsidePortfolio = isHeldOutsidePortfolio,
        ).getOrNull()

        if (estimatedFee == null || maxFee == null) {
            showFeeUnknownError()
            return
        }

        if (isJointRequest) {
            loadJointRequestFee(maxFee = maxFee, estimatedFee = estimatedFee, isRebuilt = isJointRequestRebuilt)
            return
        }

        val transactionListData = yieldSupplyStartEarningUseCase(
            userWalletId = userWalletId,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            maxNetworkFee = maxFee.tokenMaxFee,
        ).getOrNull()

        if (transactionListData == null) {
            showFeeUnknownError()
            return
        }

        yieldSupplyEstimateEnterFeeUseCase.invoke(
            userWallet = userWallet,
            cryptoCurrency = nativeFeeCurrencyStatus.currency,
            transactionDataList = transactionListData,
        ).fold(
            ifLeft = { feeError ->
                feeCryptoCurrencyStatusFlow.update { nativeFeeCurrencyStatus }
                yieldSupplyNotificationsUpdateTrigger.triggerUpdate(
                    data = YieldSupplyNotificationData(
                        feeValue = null,
                        feeError = feeError,
                    ),
                )
                uiState.update {
                    it.copy(yieldSupplyFeeUM = YieldSupplyFeeUM.Error)
                }
            },
            ifRight = { updatedTransactionList ->
                onEnterFeeEstimated(updatedTransactionList, maxFee, estimatedFee)
            },
        )
    }

    private suspend fun onEnterFeeEstimated(
        updatedTransactionList: List<TransactionData.Uncompiled>,
        maxFee: YieldSupplyMaxFee,
        estimatedFee: YieldSupplyFee,
    ) {
        val hiddenTokenId = resolveHiddenFeeTokenId(updatedTransactionList)
        hiddenFeeTokenId = hiddenTokenId
        if (hiddenTokenId != null && pickedFeeCurrencyStatus?.currency?.id == hiddenTokenId) {
            pickedFeeCurrencyStatus = null
        }
        updateFeeCurrencySelectable()
        val smartGasFee = resolveSmartGasFee(updatedTransactionList).getOrElse { error ->
            showPickedFeeCurrencyError(
                calls = updatedTransactionList,
                error = error,
                maxFee = maxFee,
                estimatedFee = estimatedFee,
            )
            return
        }
        val feeSum = smartGasFee?.feeAmount ?: updatedTransactionList.sumOf {
            it.fee?.amount?.value.orZero()
        }
        feeCryptoCurrencyStatusFlow.update { smartGasFee?.feeTokenStatus ?: nativeFeeCurrencyStatus }
        feeCurrencyChoice = YieldSupplyFeeCurrencyChoice(
            calls = updatedTransactionList,
            feeCurrencyId = feeCryptoCurrencyStatusFlow.value.currency.id,
            gaslessFee = smartGasFee?.fee,
            hiddenFeeTokenId = hiddenFeeTokenId,
        )

        uiState.update(
            YieldSupplyStartEarningFeeContentTransformer(
                cryptoCurrencyStatus = cryptoCurrencyStatusFlow.value,
                feeCryptoCurrencyStatus = feeCryptoCurrencyStatusFlow.value,
                appCurrency = appCurrency,
                updatedTransactionList = smartGasFee?.transactions ?: updatedTransactionList,
                feeValue = feeSum,
                maxNetworkFee = maxFee,
                estimatedFeeValueInTokenCurrency = estimatedFee.value,
                minAmount = minAmount,
                gaslessFee = smartGasFee?.fee,
            ),
        )
        yieldSupplyNotificationsUpdateTrigger.triggerUpdate(
            data = YieldSupplyNotificationData(
                feeValue = feeSum,
                feeError = null,
                shouldShowHighFeeNotification = estimatedFee.isHighFee,
            ),
        )
    }

    private suspend fun resolveSmartGasFee(
        calls: List<TransactionData.Uncompiled>,
    ): Either<GetFeeError, YieldSupplySmartGasFee?> {
        val pickedStatus = getFeeCurrencyStatus() ?: return resolveAutoSmartGasFee(calls).right()
        return resolvePickedSmartGasFee(pickedStatus, calls)
    }

    private fun getFeeCurrencyStatus(): CryptoCurrencyStatus? {
        return pickedFeeCurrencyStatus ?: cryptoCurrencyStatus.takeIf { isHeldOutsidePortfolio() && isSmartGasNetwork }
    }

    /** A picked currency is kept even when it can't pay: the fee shows the error instead of moving elsewhere. */
    private suspend fun resolvePickedSmartGasFee(
        pickedStatus: CryptoCurrencyStatus,
        calls: List<TransactionData.Uncompiled>,
    ): Either<GetFeeError, YieldSupplySmartGasFee?> = either {
        if (pickedStatus.currency is CryptoCurrency.Coin) return@either null

        val fee = estimateFeeForGaslessBatchUseCase(
            userWallet = userWallet,
            operationTokenStatus = cryptoCurrencyStatus,
            calls = calls,
            sameTokenRule = YieldModuleSameTokenRule.Enter,
            feeCurrencyStatus = pickedStatus,
        ).bind()?.takeIf { it.isGasless } ?: raise(GetFeeError.UnknownError)
        val feeAmount = fee.feeAmount() ?: raise(GetFeeError.UnknownError)

        if (fee.feeTokenId != cryptoCurrency.id) {
            return@either otherTokenSmartGasFee(fee, feeAmount, calls) ?: raise(GetFeeError.UnknownError)
        }

        val transactions = yieldSupplyApplyEnterAmountUseCase(
            userWalletId = userWalletId,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            calls = calls,
            feeAmount = feeAmount,
        ).getOrElse { error ->
            TangemLogger.e("Yield Mode enter can't leave the picked Smart Gas fee on the wallet", error)
            raise(GetFeeError.GaslessError.NotEnoughFunds)
        }
        YieldSupplySmartGasFee(
            fee = fee,
            feeTokenStatus = cryptoCurrencyStatus,
            feeAmount = feeAmount,
            transactions = transactions,
        )
    }

    /**
     * Returns null — and the native fee stays — whenever Smart Gas can't pay: the native coin covers the batch, the
     * fee token isn't in the portfolio, or the enter can't leave a same-token fee on the wallet and no other token
     * can pay.
     */
    private suspend fun resolveAutoSmartGasFee(calls: List<TransactionData.Uncompiled>): YieldSupplySmartGasFee? {
        val operationTokenStatus = cryptoCurrencyStatus
        val fee = estimateSmartGasFee(calls, isOperationTokenExcluded = false) ?: return null
        val feeAmount = fee.feeAmount() ?: return null

        if (fee.feeTokenId != cryptoCurrency.id) return otherTokenSmartGasFee(fee, feeAmount, calls)

        val transactions = yieldSupplyApplyEnterAmountUseCase(
            userWalletId = userWalletId,
            cryptoCurrencyStatus = operationTokenStatus,
            calls = calls,
            feeAmount = feeAmount,
        ).getOrElse { error ->
            TangemLogger.e("Yield Mode enter can't leave the Smart Gas fee on the wallet", error)
            val otherTokenFee = estimateSmartGasFee(calls, isOperationTokenExcluded = true) ?: return null
            if (otherTokenFee.feeTokenId == cryptoCurrency.id) return null
            val otherTokenFeeAmount = otherTokenFee.feeAmount() ?: return null
            return otherTokenSmartGasFee(otherTokenFee, otherTokenFeeAmount, calls)
        }
        return YieldSupplySmartGasFee(
            fee = fee,
            feeTokenStatus = operationTokenStatus,
            feeAmount = feeAmount,
            transactions = transactions,
        )
    }

    /** Returns only a token-paid fee: null when the estimate fails, the network isn't gasless or the coin pays. */
    private suspend fun estimateSmartGasFee(
        calls: List<TransactionData.Uncompiled>,
        isOperationTokenExcluded: Boolean,
    ): TransactionFeeExtended? {
        val fee = estimateFeeForGaslessBatchUseCase(
            userWallet = userWallet,
            operationTokenStatus = cryptoCurrencyStatus,
            calls = calls,
            sameTokenRule = YieldModuleSameTokenRule.Enter,
            isOperationTokenExcluded = isOperationTokenExcluded,
        ).getOrElse { error ->
            TangemLogger.e("Yield Mode Smart Gas fee estimate failed: $error")
            return null
        }
        return fee?.takeIf { it.isGasless }
    }

    private fun TransactionFeeExtended.feeAmount(): BigDecimal? {
        return transactionFee.normal.amount.value
            ?: null.also { TangemLogger.e("Yield Mode Smart Gas fee has no amount") }
    }

    private suspend fun otherTokenSmartGasFee(
        fee: TransactionFeeExtended,
        feeAmount: BigDecimal,
        calls: List<TransactionData.Uncompiled>,
    ): YieldSupplySmartGasFee? {
        val feeTokenStatus = yieldSupplySmartGas.getFeeTokenStatus(
            userWalletId = userWalletId,
            feeTokenId = fee.feeTokenId,
            network = cryptoCurrency.network,
            account = params.account,
        )
        if (feeTokenStatus == null) {
            TangemLogger.e("Yield Mode Smart Gas fee token ${fee.feeTokenId} is not in the ${params.account} account")
            return null
        }
        return YieldSupplySmartGasFee(
            fee = fee,
            feeTokenStatus = feeTokenStatus,
            feeAmount = feeAmount,
            transactions = calls,
        )
    }

    /**
     * As on iOS, the entered token is offered for the fee only when its module takes an enter amount; whether the
     * balance then covers the fee is shown once it is picked. Returns the entered token's id when it must be hidden.
     */
    private suspend fun resolveHiddenFeeTokenId(calls: List<TransactionData.Uncompiled>): CryptoCurrency.ID? {
        val token = cryptoCurrency as? CryptoCurrency.Token ?: return null
        if (!isSmartGasNetwork) return null
        val isSupported = yieldSupplyApplyEnterAmountUseCase.supportsEnterAmount(
            userWalletId = userWalletId,
            token = token,
            calls = calls,
        )
        return token.id.takeUnless { isSupported }
    }

    private suspend fun updateFeeCurrencySelectable() {
        val isSelectable = isSmartGasNetwork && yieldSupplySmartGas.hasFeeCurrencyChoice(
            userWallet = userWallet,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            hiddenFeeTokenId = hiddenFeeTokenId,
        )
        uiState.update { it.copy(isFeeCurrencySelectable = isSelectable) }
    }

    fun createFeeSelectorParams(callback: FeeSelectorModelCallback): FeeSelectorParams.FeeSelectorDetailsParams? {
        jointFee?.let { joint ->
            return createYieldSupplyFeeSelectorParams(
                userWalletId = userWalletId,
                shownFee = joint.extended,
                nativeFee = joint.extended.nativeFee ?: joint.extended.transactionFee,
                cryptoCurrencyStatus = cryptoCurrencyStatus,
                nativeFeeCurrencyStatus = joint.feeCoinStatus,
                callback = callback,
            )
        }

        return feeCurrencyChoice?.toFeeSelectorParams(
            userWalletId = userWalletId,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            nativeFeeCurrencyStatus = nativeFeeCurrencyStatus,
            callback = callback,
        )
    }

    fun onFeeCurrencyPicked(feeCurrencyStatus: CryptoCurrencyStatus) {
        pickedFeeCurrencyStatus = feeCurrencyStatus
        onFeeReload()
    }

    fun onClick() {
        val yieldSupplyFeeUM = uiState.value.yieldSupplyFeeUM as? YieldSupplyFeeUM.Content ?: return
        if (yieldSupplyFeeUM.isNonNativeFeeWithoutGaslessQuote()) return
        val feeCurrency = yieldSupplyFeeUM.feeCurrency ?: feeCryptoCurrencyStatusFlow.value.currency
        analytics.send(
            YieldSupplyAnalytics.ButtonStartEarning(
                token = params.cryptoCurrency.symbol,
                blockchain = params.cryptoCurrency.network.name,
            ),
        )

        uiState.update(YieldSupplyTransactionInProgressTransformer)
        if (isJointRequest) {
            createJointRequest()
            return
        }

        modelScope.launch(dispatchers.default) {
            yieldSupplySmartGas.sendTransactions(
                userWallet = userWallet,
                network = cryptoCurrency.network,
                yieldSupplyFeeUM = yieldSupplyFeeUM,
            ).fold(
                ifLeft = { error ->
                    TangemLogger.e(error.toString())
                    uiState.update(YieldSupplyTransactionReadyTransformer)
                    analytics.send(
                        YieldSupplyAnalytics.EarnErrors(
                            action = YieldSupplyAnalytics.Action.Start,
                            errorDescription = error.getAnalyticsDescription(),
                        ),
                    )
                    yieldSupplyAlertFactory.getSendTransactionErrorState(
                        error = error,
                        popBack = params.callback::onBackClick,
                        onFailedTxEmailClick = { errorMessage ->
                            modelScope.launch(dispatchers.default) {
                                yieldSupplyAlertFactory.onFailedTxEmailClick(
                                    userWallet = userWallet,
                                    cryptoCurrency = cryptoCurrency,
                                    errorMessage = errorMessage,
                                )
                            }
                        },
                    )
                },
                ifRight = { txsData ->
                    onStartEarningTransactionSuccess(yieldSupplyFeeUM, feeCurrency, txsData)
                },
            )
        }
    }

    /** The fee shown for a token that can't pay it: sending without a gasless quote would charge the native coin. */
    private fun YieldSupplyFeeUM.Content.isNonNativeFeeWithoutGaslessQuote(): Boolean {
        return gaslessFee == null && feeCurrency != null && feeCurrency != nativeFeeCurrencyStatus.currency
    }

    private suspend fun onStartEarningTransactionSuccess(
        yieldSupplyFeeUM: YieldSupplyFeeUM.Content,
        feeCurrency: CryptoCurrency,
        txsData: List<String>,
    ) {
        yieldSupplyRepository.saveTokenProtocolPendingStatus(
            userWalletId = userWalletId,
            cryptoCurrency = cryptoCurrency,
            yieldSupplyPendingStatus = YieldSupplyPendingStatus.Enter(txsData),
        )
        val event = AnalyticsParam.TxSentFrom.Earning(
            blockchain = cryptoCurrency.network.name,
            token = cryptoCurrency.symbol,
            feeType = AnalyticsParam.FeeType.Normal,
            feeToken = feeCurrency.symbol,
            feeAssetType = yieldSupplyFeeUM.feeAssetType(feeCurrency),
        )
        analytics.send(
            YieldSupplyAnalytics.FundsEarned(
                blockchain = cryptoCurrency.network.name,
                token = cryptoCurrency.symbol,
                referralId = appsFlyerRepository.getConversionData()?.refcode,
            ),
        )
        // A Smart Gas batch goes on-chain as one meta-transaction.
        val sentTransactionsCount = if (yieldSupplyFeeUM.gaslessFee != null) {
            1
        } else {
            yieldSupplyFeeUM.transactionDataList.size
        }
        repeat(sentTransactionsCount) {
            analytics.send(
                Basic.TransactionSent(
                    sentFrom = event,
                    memoType = Basic.TransactionSent.MemoType.Null,
                    isCustomToken = cryptoCurrency.isCustom,
                    isCustomFeeToken = feeCurrency.isCustom,
                ),
            )
        }

        // Auto top-up enrolment is deliberately NOT sent here. It dispatches the relayer, which performs the
        // same deposit as our own enter transaction, so announcing it before ours has settled makes the two
        // race and the loser reverts with ZeroAmount(). The tracker sends it once the outcome is known — or
        // straight away when this batch carries no deposit, since then there is nothing to race.
        val address = cryptoCurrencyStatus.value.networkAddress?.defaultAddress?.value
        val depositContext = address?.let { ownerAddress ->
            YieldSupplyPendingTracker.DepositContext(
                ownerAddress = ownerAddress,
                enterTransactionHash = enterTransactionHash(yieldSupplyFeeUM, txsData),
            )
        }

        modelScope.launch {
            yieldSupplyPendingTracker.addPending(
                userWalletId = userWalletId,
                cryptoCurrency = cryptoCurrency,
                txIds = txsData,
                depositContext = depositContext,
                isHeldOutsidePortfolio = isHeldOutsidePortfolio(),
            )
            yieldSupplyTxHistoryUpdater.scheduleUpdates(userWalletId, cryptoCurrency, txsData)
            params.callback.onTransactionSent()
        }
    }

    private fun enterTransactionHash(yieldSupplyFeeUM: YieldSupplyFeeUM.Content, txHashes: List<String>): String? {
        if (yieldSupplyFeeUM.gaslessFee != null) return txHashes.singleOrNull()

        val index = yieldSupplyFeeUM.transactionDataList.indexOfFirst { transactionData ->
            val callData = (transactionData.extras as? EthereumTransactionExtras)?.callData
                ?.unwrapYieldModuleUpgrade()
            callData is EthereumYieldSupplyEnterCallData
        }

        return txHashes.getOrNull(index)
    }

    private fun subscribeOnCurrencyStatusUpdates() {
        modelScope.launch {
            getUserWalletUseCase(userWalletId).fold(
                ifRight = { wallet ->
                    userWallet = wallet
                    uiState.update {
                        it.copy(
                            isHoldToConfirmEnabled = wallet.isHotWallet,
                        )
                    }
                    getCurrenciesStatusUpdates()
                },
                ifLeft = { error ->
                    TangemLogger.w(error.toString())
                    showAlertError()
                },
            )
        }
    }

    private fun subscribeOnNotificationsErrors() {
        yieldSupplyNotificationsUpdateTrigger.hasErrorFlow
            .onEach { hasError ->
                uiState.update {
                    it.copy(isPrimaryButtonEnabled = !hasError)
                }
            }.launchIn(modelScope)
    }

    override fun onFeeReload() {
        val load = feeLoads.start()
        modelScope.launch { onLoadFee(load) }
    }

    override fun onDismissRequest() {
        params.callback.onBackClick()
    }

    private fun getCurrenciesStatusUpdates() {
        currencyStatusResolver.observe(
            userWalletId = params.userWalletId,
            currency = cryptoCurrency,
            account = params.account,
        )
            .distinctUntilChanged()
            .onEach { maybeCryptoCurrency ->
                maybeCryptoCurrency.fold(
                    ifSome = { cryptoCurrencyStatus ->
                        onDataLoaded(
                            currencyStatus = cryptoCurrencyStatus,
                            feeCurrencyStatus = getFeePaidCryptoCurrencyStatusSyncUseCase(
                                userWalletId = userWalletId,
                                cryptoCurrencyStatus = cryptoCurrencyStatus,
                                isHeldOutsidePortfolio = isHeldOutsidePortfolio(),
                            ).getOrNull() ?: cryptoCurrencyStatus,
                        )
                    },
                    ifEmpty = {
                        TangemLogger.w("Unable to get crypto currency status: ${cryptoCurrency.id}")
                        showAlertError()
                    },
                )
            }
            .launchIn(modelScope)
    }

    private fun onDataLoaded(currencyStatus: CryptoCurrencyStatus, feeCurrencyStatus: CryptoCurrencyStatus) {
        cryptoCurrencyStatusFlow.update { currencyStatus }
        nativeFeeCurrencyStatus = feeCurrencyStatus

        val load = feeLoads.start()
        modelScope.launch {
            val calculatedMinAmount = calculateMinAmount(currencyStatus)
            if (feeLoads.isSuperseded(load)) return@launch
            minAmount = calculatedMinAmount
            onLoadFee(load)
        }
    }

    private fun showAlertError() {
        yieldSupplyAlertFactory.getGenericErrorState(
            onFailedTxEmailClick = {
                modelScope.launch(dispatchers.default) {
                    yieldSupplyAlertFactory.onFailedTxEmailClick(
                        userWallet,
                        cryptoCurrency,
                        null,
                    )
                }
            },
            popBack = params.callback::onBackClick,
        )
    }

    private suspend fun showPickedFeeCurrencyError(
        calls: List<TransactionData.Uncompiled>,
        error: GetFeeError,
        maxFee: YieldSupplyMaxFee,
        estimatedFee: YieldSupplyFee,
    ) {
        val pickedStatus = getFeeCurrencyStatus() ?: nativeFeeCurrencyStatus
        TangemLogger.e("Yield Mode enter fee in the picked ${pickedStatus.currency.symbol} failed: $error")
        feeCurrencyChoice = YieldSupplyFeeCurrencyChoice(
            calls = calls,
            feeCurrencyId = pickedStatus.currency.id,
            gaslessFee = null,
            hiddenFeeTokenId = hiddenFeeTokenId,
        )
        feeCryptoCurrencyStatusFlow.update { pickedStatus }
        val shownError = error.toPickedFeeCurrencyError()
        val enterFeeInPickedToken = enterFeeInPickedToken(pickedStatus, calls)
            .takeIf { shownError == GetFeeError.GaslessError.NotEnoughFunds }
        if (enterFeeInPickedToken == null) {
            uiState.update { it.copy(yieldSupplyFeeUM = YieldSupplyFeeUM.Error) }
        } else {
            uiState.update(
                YieldSupplyStartEarningFeeContentTransformer(
                    cryptoCurrencyStatus = cryptoCurrencyStatusFlow.value,
                    feeCryptoCurrencyStatus = pickedStatus,
                    appCurrency = appCurrency,
                    updatedTransactionList = calls,
                    feeValue = enterFeeInPickedToken,
                    maxNetworkFee = maxFee,
                    estimatedFeeValueInTokenCurrency = estimatedFee.value,
                    minAmount = minAmount,
                ),
            )
        }
        yieldSupplyNotificationsUpdateTrigger.triggerUpdate(
            data = YieldSupplyNotificationData(feeValue = null, feeError = shownError),
        )
    }

    /**
     * A gasless estimate can't price a fee the token can't pay (its fee-transfer probe reverts), so the native fee of
     * the enter flow — static gas when its simulation can't price enter — is shown converted into the picked token.
     */
    private fun enterFeeInPickedToken(
        pickedStatus: CryptoCurrencyStatus,
        calls: List<TransactionData.Uncompiled>,
    ): BigDecimal? {
        val pickedToken = pickedStatus.currency as? CryptoCurrency.Token ?: return null
        val nativeFiatRate = nativeFeeCurrencyStatus.value.fiatRate ?: return null
        val tokenFiatRate = pickedStatus.value.fiatRate?.takeIf { it.signum() > 0 } ?: return null
        val nativeFee = calls.sumOf { it.fee?.amount?.value.orZero() }
        return nativeFee.multiply(nativeFiatRate).divide(tokenFiatRate, pickedToken.decimals, RoundingMode.UP)
    }

    private fun observeJointBanner(): StateFlow<CosignRequestBannerUM?> {
        val token = cryptoCurrency as? CryptoCurrency.Token
        if (token == null || !isJointRequest) return MutableStateFlow(null)

        return jointRequestDelegate
            .banner(userWalletId = userWalletId, token = token, switch = YieldSupplyJointSwitch.Enable)
            .stateIn(scope = modelScope, started = SharingStarted.Eagerly, initialValue = null)
    }

    private suspend fun loadJointRequestFee(
        maxFee: YieldSupplyMaxFee,
        estimatedFee: YieldSupplyFee,
        isRebuilt: Boolean,
    ) {
        val loaded = jointRequestDelegate.loadFee(
            userWalletId = userWalletId,
            switch = YieldSupplyJointSwitch.Enable,
            tokenStatus = cryptoCurrencyStatus,
            maxNetworkFee = maxFee.tokenMaxFee.movePointRight(cryptoCurrency.decimals).toBigInteger(),
            pickedFeeCurrencyStatus = pickedFeeCurrencyStatus,
            isRebuilt = isRebuilt,
        )
        val fee = loaded.getOrNull()
        jointFee = fee
        if (fee == null) {
            feeCryptoCurrencyStatusFlow.update { pickedFeeCurrencyStatus ?: nativeFeeCurrencyStatus }
            uiState.update { it.copy(yieldSupplyFeeUM = YieldSupplyFeeUM.Error) }
            jointRequestDelegate.notifyAboutFee(loaded)
            return
        }

        nativeFeeCurrencyStatus = fee.feeCoinStatus
        updateFeeCurrencySelectable()
        feeCryptoCurrencyStatusFlow.update { fee.feeCurrencyStatus }
        uiState.update(
            YieldSupplyStartEarningFeeContentTransformer(
                cryptoCurrencyStatus = cryptoCurrencyStatusFlow.value,
                feeCryptoCurrencyStatus = fee.feeCurrencyStatus,
                appCurrency = appCurrency,
                updatedTransactionList = emptyList(),
                feeValue = fee.feeValue,
                maxNetworkFee = maxFee,
                estimatedFeeValueInTokenCurrency = estimatedFee.value,
                minAmount = minAmount,
                gaslessFee = fee.tokenFee,
            ),
        )
        // The notifications check the fee against the fee currency, so they hear of the fee once it is taken
        jointRequestDelegate.notifyAboutFee(loaded, isProcessorFeeHigh = estimatedFee.isHighFee)
    }

    private fun createJointRequest() {
        val fee = jointFee?.takeIf(YieldSupplyJointFee::isCovered)
        if (fee == null) {
            uiState.update(YieldSupplyTransactionReadyTransformer)
            return
        }

        jointRequestDelegate.create(
            scope = modelScope,
            userWallet = userWallet,
            switch = YieldSupplyJointSwitch.Enable,
            tokenStatus = cryptoCurrencyStatus,
            fee = fee,
            onCreated = params.callback::onTransactionSent,
            onNotCreated = { uiState.update(YieldSupplyTransactionReadyTransformer) },
            onStateMoved = ::onJointRequestStateMoved,
        )
    }

    private fun onJointRequestStateMoved() {
        val load = feeLoads.start()
        modelScope.launch { onLoadFee(load = load, isJointRequestRebuilt = true) }
    }

    private suspend fun showFeeUnknownError() {
        feeCryptoCurrencyStatusFlow.update { nativeFeeCurrencyStatus }
        uiState.update {
            it.copy(yieldSupplyFeeUM = YieldSupplyFeeUM.Error)
        }
        yieldSupplyNotificationsUpdateTrigger.triggerUpdate(
            data = YieldSupplyNotificationData(
                feeValue = null,
                feeError = GetFeeError.UnknownError,
            ),
        )
    }
}