package com.tangem.features.send.feeselector.model

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
import com.tangem.blockchain.common.AmountType
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations.getCoinStatus
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations.getCryptoCurrencyStatus
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.error.isTronActivationRefusal
import com.tangem.domain.transaction.models.AvailableFeeTokens
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.usecase.IsFeeApproximateUseCase
import com.tangem.domain.transaction.usecase.gasless.GetAvailableFeeTokensUseCase
import com.tangem.domain.transaction.usecase.gasless.IsEvmGaslessFeeSupportedForNetwork
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.send.api.analytics.CommonSendAnalyticEvents.NonceInserted
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeNonce
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.features.send.api.subcomponents.feeSelector.params.FeeSelectorParams
import com.tangem.features.send.api.subcomponents.feeSelector.params.SponsoredFeeAvailability
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorCheckReloadListener
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorCheckReloadTrigger
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorReloadListener
import com.tangem.features.send.api.subcomponents.feeSelector.analytics.CommonSendFeeAnalyticEvents
import com.tangem.features.send.api.subcomponents.feeSelector.analytics.CommonSendFeeAnalyticEvents.GasPriceInserter
import com.tangem.features.send.feeselector.model.transformers.FeeItemSelectedTransformer
import com.tangem.features.send.feeselector.model.transformers.FeeSelectorCustomValueChangedTransformer
import com.tangem.features.send.feeselector.model.transformers.FeeSelectorErrorTransformer
import com.tangem.features.send.feeselector.model.transformers.FeeSelectorLoadedTransformer
import com.tangem.features.send.feeselector.model.transformers.FeeSelectorLoadingTransformer
import com.tangem.features.send.feeselector.model.transformers.FeeSelectorNonceChangeTransformer
import com.tangem.features.send.feeselector.model.transformers.FeeSelectorRemoveSuggestedTransformer
import com.tangem.features.send.feeselector.model.transformers.FeeSelectorTokenSelectedTransformer
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.transformer.update
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal

@Suppress("LongParameterList", "LargeClass")
internal class FeeSelectorLogic @AssistedInject constructor(
    @Assisted private val params: FeeSelectorParams,
    @Assisted private val modelScope: CoroutineScope,
    private val isFeeApproximateUseCase: IsFeeApproximateUseCase,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val feeSelectorReloadListener: FeeSelectorReloadListener,
    private val feeSelectorCheckReloadListener: FeeSelectorCheckReloadListener,
    private val feeSelectorCheckReloadTrigger: FeeSelectorCheckReloadTrigger,
    private val feeSelectorAlertFactory: FeeSelectorAlertFactory,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val getAvailableFeeTokensUseCase: GetAvailableFeeTokensUseCase,
    isEvmGaslessFeeSupportedForNetwork: IsEvmGaslessFeeSupportedForNetwork,
) : FeeSelectorIntents {

    private var appCurrency: AppCurrency = AppCurrency.Default

    /**
     * The user's pick between the sponsored fee and the coin, null before any. A quote reload resets the state to
     * [FeeSelectorUM.Loading], which carries no pick, so it is kept here.
     */
    private var isSponsoredFeePicked: Boolean? = params.isSmartGasInitiallyPicked
    private val loadFeeJobHolder = JobHolder()
    val uiState = MutableStateFlow(params.state)

    val isGaslessEnabled = params.onLoadFeeExtended != null &&
        (params.cryptoCurrencyStatus.currency is CryptoCurrency.Token || params.isGaslessForCoinAllowed) &&
        (
            isEvmGaslessFeeSupportedForNetwork(params.feeCryptoCurrencyStatus.currency.network) ||
                params.isTronGaslessSupported &&
                BlockchainUtils.isTron(params.cryptoCurrencyStatus.currency.network.rawId)
            )

    val shouldShowOnlySpeedOption: StateFlow<Boolean>
        field = MutableStateFlow(params.shouldShowOnlySpeedOption)

    init {
        initAppCurrency()
        subscribeOnFeeReloadTriggerUpdates()
        subscribeOnFeeCheckReloadTriggerUpdates()
        subscribeOnFeeLoadingStateTriggerUpdates()
        if (params.onLoadSponsoredFee != null) rememberSponsoredFeePick()
        loadFee()
    }

    private fun rememberSponsoredFeePick() {
        uiState
            .onEach { state ->
                val feeExtraInfo = (state as? FeeSelectorUM.Content)?.feeExtraInfo ?: return@onEach
                if (feeExtraInfo.isFeeTokenSelectedByUser) {
                    isSponsoredFeePicked = feeExtraInfo.sponsoredFee.isSmartGasPickedByUser
                }
            }
            .launchIn(modelScope)
    }

    private fun initAppCurrency() {
        modelScope.launch {
            appCurrency = getSelectedAppCurrencyUseCase.invokeSync().getOrElse { AppCurrency.Default }
        }
    }

    private fun loadFee(isReload: Boolean = false) {
        if (uiState.value is FeeSelectorUM.Error && !isReload) {
            return
        }

        if (uiState.value !is FeeSelectorUM.Content) {
            uiState.update(FeeSelectorLoadingTransformer)
        }

        modelScope.launch {
            callLoadFee()
                .fold(
                    ifLeft = { error -> uiState.update(FeeSelectorErrorTransformer(error)) },
                    ifRight = { fee ->
                        uiState.update(
                            FeeSelectorLoadedTransformer(
                                cryptoCurrencyStatus = params.cryptoCurrencyStatus,
                                feeCryptoCurrencyStatus = fee.feeCurrencyStatusOrNull ?: params.feeCryptoCurrencyStatus,
                                appCurrency = appCurrency,
                                fees = fee,
                                feeStateConfiguration = params.feeStateConfiguration,
                                isFeeApproximate = isFeeApproximate(fee.transactionFee.normal.amount.type),
                                feeSelectorIntents = this@FeeSelectorLogic,
                                shouldDisableCustomFee = params.onDisableCustomFee(),
                            ),
                        )
                    },
                )
        }.saveIn(loadFeeJobHolder)
    }

    private fun isFeeApproximate(amountType: AmountType): Boolean {
        val networkId = params.feeCryptoCurrencyStatus.currency.network.id
        return isFeeApproximateUseCase(networkId = networkId, amountType = amountType)
    }

    override fun onFeeItemSelected(feeItem: FeeItem) {
        if (feeItem is FeeItem.Custom) {
            analyticsEventHandler.send(
                CommonSendFeeAnalyticEvents.CustomFeeButtonClicked(
                    categoryName = params.analyticsCategoryName,
                    blockchain = params.cryptoCurrencyStatus.currency.network.name,
                    token = params.cryptoCurrencyStatus.currency.symbol,
                ),
            )
        }
        uiState.update(FeeItemSelectedTransformer(feeItem))
    }

    override fun onTokenSelected(status: CryptoCurrencyStatus) {
        uiState.update(FeeSelectorTokenSelectedTransformer(status))
        loadFee()
    }

    override fun onSponsoredFeeSelected() {
        val feeExtraInfo = (uiState.value as? FeeSelectorUM.Content)?.feeExtraInfo ?: return
        uiState.update(
            FeeSelectorTokenSelectedTransformer(feeExtraInfo.feeCryptoCurrencyStatus, isSponsoredFee = true),
        )
        loadFee()
    }

    override fun onCustomFeeValueChange(index: Int, value: String) {
        uiState.update(
            FeeSelectorCustomValueChangedTransformer(
                index = index,
                value = value,
                intents = this,
                appCurrency = appCurrency,
                feeCryptoCurrencyStatus = params.feeCryptoCurrencyStatus,
            ),
        )
    }

    override fun onNonceChange(value: String) {
        uiState.update(FeeSelectorNonceChangeTransformer(value = value))
    }

    override fun onDoneClick() {
        val feeSelectorUM = uiState.value as? FeeSelectorUM.Content ?: return
        analyticsEventHandler.send(
            CommonSendFeeAnalyticEvents.SelectedFee(
                categoryName = params.analyticsCategoryName,
                feeType = feeSelectorUM.toAnalyticType(),
                source = params.analyticsSendSource,
                feeToken = feeSelectorUM.feeExtraInfo.feeCryptoCurrencyStatus.currency.symbol,
                blockchain = params.cryptoCurrencyStatus.currency.network.name,
            ),
        )
        val isCustomFeeEdited = feeSelectorUM.selectedFeeItem.fee.amount.value != feeSelectorUM.fees.normal.amount.value
        if (feeSelectorUM.selectedFeeItem is FeeItem.Custom && isCustomFeeEdited) {
            analyticsEventHandler.send(GasPriceInserter(categoryName = params.analyticsCategoryName))
        }
        val nonceField = feeSelectorUM.feeNonce as? FeeNonce.Nonce
        if (nonceField != null && nonceField.nonce != null) {
            analyticsEventHandler.send(
                NonceInserted(
                    categoryName = params.analyticsCategoryName,
                    token = params.feeCryptoCurrencyStatus.currency.symbol,
                    blockchain = params.feeCryptoCurrencyStatus.currency.network.name,
                ),
            )
        }
    }

    private fun subscribeOnFeeReloadTriggerUpdates() {
        feeSelectorReloadListener.reloadTriggerFlow
            .onEach { data ->
                if (data.isRemoveSuggestedFee) {
                    uiState.update(FeeSelectorRemoveSuggestedTransformer)
                }
                loadFee(isReload = true)
            }
            .launchIn(modelScope)
    }

    private fun subscribeOnFeeLoadingStateTriggerUpdates() {
        feeSelectorReloadListener.loadingStateTriggerFlow
            .onEach { uiState.update(FeeSelectorLoadingTransformer) }
            .launchIn(modelScope)
    }

    private fun subscribeOnFeeCheckReloadTriggerUpdates() {
        feeSelectorCheckReloadListener.checkReloadTriggerFlow
            .onEach { checkLoadFee() }
            .launchIn(modelScope)
    }

    private fun checkLoadFee() {
        modelScope.launch {
            callLoadFee().fold(
                ifRight = { newFee ->
                    feeSelectorAlertFactory.getFeeUpdatedAlert(
                        newTransactionFee = newFee.transactionFee,
                        feeSelectorUM = uiState.value,
                        proceedAction = {
                            modelScope.launch {
                                feeSelectorCheckReloadTrigger.callbackCheckResult(true)
                            }
                        },
                        stopAction = {
                            modelScope.launch {
                                feeSelectorCheckReloadTrigger.callbackCheckResult(false)
                            }
                        },
                    )
                },
                ifLeft = { _ ->
                    feeSelectorCheckReloadTrigger.callbackCheckResult(false)
                    feeSelectorAlertFactory.getFeeUnreachableErrorState { loadFee(isReload = true) }
                },
            )
        }
    }

    @Suppress("UnreachableCode")
    private suspend fun callLoadFee(): Either<GetFeeError, LoadedFeeResult> {
        val extended = params.onLoadFeeExtended
        if (extended == null || !isGaslessEnabled) {
            val onLoadSponsoredFee = params.onLoadSponsoredFee
                ?: return params.onLoadFee().map { LoadedFeeResult.Basic(it) }
            return loadSponsorableFee(onLoadSponsoredFee)
        }

        // Only an explicit pick pins the fee token. The state also carries the coin a
        // gasless quote fell back to, and treating that as a choice made the fallback permanent:
        // every later reload took the native branch and the token fee was never quoted again.
        val selectedTokenOrNull = (uiState.value as? FeeSelectorUM.Content)
            ?.feeExtraInfo
            ?.takeIf { it.isFeeTokenSelectedByUser }
            ?.feeCryptoCurrencyStatus

        if (selectedTokenOrNull?.currency is CryptoCurrency.Coin) {
            return params.onLoadFee().flatMap { loadedFee ->
                val feeExtended = TransactionFeeExtended(
                    transactionFee = loadedFee,
                    feeTokenId = selectedTokenOrNull.currency.id,
                    nativeFee = loadedFee,
                )
                populateExtendedFee(feeExtended)
            }
        }

        return extended(selectedTokenOrNull).fold(
            ifLeft = { error ->
                when {
                    error is GetFeeError.GaslessError.NotEnoughFunds -> error.left()
                    error.isTronActivationRefusal() -> error.left()
                    // An unpayable TRX fee would hide that the amount does not fit next to the compensation.
                    error is GetFeeError.GaslessError.TronAllowanceTooHigh && selectedTokenOrNull == null -> {
                        val nativeFee = loadPayableNativeFeeOrNull() ?: return error.left()
                        shouldShowOnlySpeedOption.value = true
                        nativeFee.right()
                    }
                    error is GetFeeError.GaslessError.TronAllowanceTooHigh -> error.left()
                    // Only the automatic choice may fall back to the basic fee. Overriding a token the
                    // user picked explicitly would move the fee to the network coin behind their back,
                    // and the speed-only selector it leaves behind offers no way back to the token.
                    error is GetFeeError.GaslessError && selectedTokenOrNull == null -> {
                        TangemLogger.i("Gasless fee unavailable ($error), falling back to the native fee")
                        shouldShowOnlySpeedOption.value = true
                        params.onLoadFee().map { fee ->
                            LoadedFeeResult.Basic(fee = fee, feeCurrencyStatus = resolveNativeFeeCurrencyStatus())
                        }
                    }
                    else -> error.left()
                }
            },
            ifRight = { fee ->
                shouldShowOnlySpeedOption.value = false
                populateExtendedFee(fee)
            },
        )
    }

    private suspend fun loadPayableNativeFeeOrNull(): LoadedFeeResult.Basic? {
        val nativeFee = params.onLoadFee().getOrNull() ?: return null
        val feeValue = nativeFee.normal.amount.value ?: return null
        val coinStatus = getNativeCoinStatusOrNull() ?: return null
        val nativeBalance = coinStatus.value.amount ?: return null
        if (nativeBalance < feeValue) return null
        return LoadedFeeResult.Basic(fee = nativeFee, feeCurrencyStatus = resolveNativeFeeCurrencyStatus(coinStatus))
    }

    private suspend fun getNativeCoinStatusOrNull(): CryptoCurrencyStatus? {
        return singleAccountStatusListSupplier.getSyncOrNull(params.userWalletId)
            ?.getCoinStatus(params.cryptoCurrencyStatus.currency.network)
            ?.getOrNull()
    }

    /**
     * The swap screen hands over the token a previous gasless fee was paid in, so a native fallback
     * would be labelled and balance-checked as that token.
     */
    private suspend fun resolveNativeFeeCurrencyStatus(
        coinStatus: CryptoCurrencyStatus? = null,
    ): CryptoCurrencyStatus? {
        return params.feeCryptoCurrencyStatus.takeIf { it.currency is CryptoCurrency.Coin }
            ?: coinStatus
            ?: getNativeCoinStatusOrNull()
    }

    private suspend fun loadSponsorableFee(
        onLoadSponsoredFee: suspend (TransactionFee) -> SponsoredFeeAvailability,
    ): Either<GetFeeError, LoadedFeeResult> = params.onLoadFee().map { userPaidFee ->
        val availability = onLoadSponsoredFee(userPaidFee)
        if (availability == SponsoredFeeAvailability.Unavailable) return@map LoadedFeeResult.Basic(userPaidFee)

        val isSmartGasPickedByUser = isSponsoredFeePicked
        val isSponsoredFeeSelected = isSmartGasPickedByUser ?: (availability == SponsoredFeeAvailability.Preferred)
        LoadedFeeResult.Sponsorable(
            fee = if (isSponsoredFeeSelected) userPaidFee.sponsored() else userPaidFee,
            isSponsoredFeeSelected = isSponsoredFeeSelected,
            isSponsoredFeePickedByUser = isSmartGasPickedByUser,
        )
    }

    private fun TransactionFee.sponsored(): TransactionFee =
        TransactionFee.Single(Fee.Common(normal.amount.copy(value = BigDecimal.ZERO)))

    private suspend fun populateExtendedFee(
        fee: TransactionFeeExtended,
    ): Either<GetFeeError, LoadedFeeResult.Extended> = either {
        val selectedToken = getSelectedTokenStatus(fee.feeTokenId).bind()
        val availableTokens = getAvailableFeeTokens(fee.nativeFee?.normal?.amount?.value).fold(
            ifLeft = { error ->
                TangemLogger.e("Failed to get available fee tokens: $error")
                if (selectedToken.currency !is CryptoCurrency.Coin) {
                    raise(error)
                }
                AvailableFeeTokens(tokens = emptyList())
            },
            ifRight = { it },
        )
        LoadedFeeResult.Extended(
            fee = fee,
            selectedToken = selectedToken,
            availableTokens = availableTokens,
        )
    }

    private suspend fun getSelectedTokenStatus(tokenId: CryptoCurrency.ID): Either<GetFeeError, CryptoCurrencyStatus> =
        either {
            if (params.feeCryptoCurrencyStatus.currency.id != tokenId) {
                singleAccountStatusListSupplier.getSyncOrNull(params.userWalletId)
                    .getCryptoCurrencyStatus(currencyId = tokenId, network = null)
                    .getOrNull()
                    ?: params.cryptoCurrencyStatus.takeIf { it.currency.id == tokenId }
                    ?: raise(GetFeeError.DataError(IllegalStateException("No token found for id: $tokenId")))
            } else {
                params.feeCryptoCurrencyStatus
            }
        }

    private suspend fun getAvailableFeeTokens(nativeFeeAmount: BigDecimal?): Either<GetFeeError, AvailableFeeTokens> {
        return either {
            val userWallet = getUserWalletUseCase(params.userWalletId).mapLeft {
                GetFeeError.DataError(IllegalStateException("No wallet found for id: ${params.userWalletId}"))
            }.bind()

            getAvailableFeeTokensUseCase.invoke(
                userWallet = userWallet,
                network = params.cryptoCurrencyStatus.currency.network,
                sentCurrencyStatus = params.cryptoCurrencyStatus,
                nativeFeeAmount = nativeFeeAmount,
                enteringYieldTokenId = (params as? FeeSelectorParams.FeeSelectorDetailsParams)?.enteringYieldTokenId,
            ).bind()
        }
    }

    sealed class LoadedFeeResult {
        data class Extended(
            val fee: TransactionFeeExtended,
            val selectedToken: CryptoCurrencyStatus?,
            val availableTokens: AvailableFeeTokens,
        ) : LoadedFeeResult()

        data class Basic(
            val fee: TransactionFee,
            val feeCurrencyStatus: CryptoCurrencyStatus? = null,
        ) : LoadedFeeResult()

        /**
         * [fee] is zero while the sponsored fee is selected: the sponsor pays it, not the user.
         * [isSponsoredFeePickedByUser] is the user's choice of the sponsored fee over the coin, null when the
         * selection is the default one.
         */
        data class Sponsorable(
            val fee: TransactionFee,
            val isSponsoredFeeSelected: Boolean,
            val isSponsoredFeePickedByUser: Boolean? = null,
        ) : LoadedFeeResult()

        val feeCurrencyStatusOrNull: CryptoCurrencyStatus?
            get() = when (this) {
                is Extended -> selectedToken
                is Basic -> feeCurrencyStatus
                is Sponsorable -> null
            }

        val transactionFee: TransactionFee
            get() = when (this) {
                is Extended -> fee.transactionFee
                is Basic -> fee
                is Sponsorable -> fee
            }
    }

    @AssistedFactory
    interface Factory {
        fun create(params: FeeSelectorParams, modelScope: CoroutineScope): FeeSelectorLogic
    }
}