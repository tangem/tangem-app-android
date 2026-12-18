package com.tangem.feature.swap.model

import com.tangem.common.TangemSiteUrlBuilder
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.common.ui.notifications.NotificationsFactory.addDustWarningNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addExistentialWarningNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addFeeUnreachableNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addReserveAmountErrorNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addTransactionLimitErrorNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addValidateTransactionNotifications
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.utils.parseBigDecimal
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.swap.models.PriceImpactWarning
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.AssetRequirementsCondition
import com.tangem.domain.transaction.usecase.gasless.IsEvmGaslessFeeSupportedForNetwork
import com.tangem.feature.swap.domain.ResolvedFlow
import com.tangem.feature.swap.domain.models.ExpressDataError
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.ui.PermissionDataState
import com.tangem.feature.swap.domain.models.ui.PriceImpact
import com.tangem.feature.swap.domain.models.ui.SwapFee
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.domain.quoteFlow
import com.tangem.feature.swap.models.PredictionTopUpLimits
import com.tangem.feature.swap.models.UiActions
import com.tangem.feature.swap.models.states.SwapNotificationUM
import com.tangem.feature.swap.models.warningFor
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.lib.crypto.BlockchainUtils.getTezosThreshold
import com.tangem.lib.crypto.BlockchainUtils.isTezos
import com.tangem.utils.Provider
import com.tangem.utils.extensions.isZero
import com.tangem.utils.extensions.orZero
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import java.math.BigDecimal

@Suppress("LargeClass")
internal class SwapNotificationsFactory(
    private val actions: UiActions,
    private val isEvmGaslessFeeSupportedForNetwork: IsEvmGaslessFeeSupportedForNetwork,
    private val appCurrencyProvider: Provider<AppCurrency> = Provider { AppCurrency.Default },
    private val predictionTopUpLimitsProvider: Provider<PredictionTopUpLimits?> = Provider { null },
    private val isLiquidityWordingProvider: Provider<Boolean> = Provider { false },
    private val isMaxFeeCoverageEnabled: Provider<Boolean> = Provider { false },
) {

    fun getGeneralErrorStateNotifications(
        message: TextReference?,
        onClick: () -> Unit,
    ): ImmutableList<NotificationUM> {
        return persistentListOf(
            SwapNotificationUM.Error.GenericError(
                subtitle = message,
                onConfirmClick = onClick,
            ),
        )
    }

    fun getErrorStateNotification(
        expressError: ExpressError,
        onRetryClick: () -> Unit,
    ): ImmutableList<NotificationUM> {
        return persistentListOf(
            SwapNotificationUM.Warning.ExpressErrorWarning(
                expressError = expressError,
                onConfirmClick = onRetryClick,
            ),
        )
    }

    fun getSwapNotSupportedNotifications(): ImmutableList<NotificationUM> {
        return persistentListOf(
            SwapNotificationUM.Warning.SwapNotSupported,
        )
    }

    fun getDestinationRequirementNotifications(
        requirement: AssetRequirementsCondition,
        onAssociateClick: () -> Unit,
    ): ImmutableList<NotificationUM> {
        val notification = when (requirement) {
            is AssetRequirementsCondition.RequiredTrustline ->
                SwapNotificationUM.Warning.TokenTrustlineRequired(onAssociateClick)
            else ->
                SwapNotificationUM.Warning.TokenAssociationRequired(onAssociateClick)
        }
        return persistentListOf(notification)
    }

    @Suppress("LongParameterList")
    fun getQuotesErrorStateNotifications(
        expressDataError: ExpressDataError,
        fromStatus: CryptoCurrencyStatus,
        balanceStatus: SwapBalanceStatus,
        swapFee: SwapFee?,
        enteredAmount: BigDecimal?,
        quoteFlow: ResolvedFlow?,
        isMinimumMissedByFee: Boolean,
    ): ImmutableList<NotificationUM> {
        return buildList {
            add(
                getWarningForError(
                    expressDataError = expressDataError,
                    fromToken = fromStatus.currency,
                    onRetryClick = actions.onRetryClick,
                    isMinimumMissedByFee = isMinimumMissedByFee,
                ),
            )
            if (balanceStatus is SwapBalanceStatus.FeeAdjustedAmount && swapFee != null) {
                feeCoverageNotification(
                    fromStatus = fromStatus,
                    adjustedAmount = balanceStatus.adjustedAmount.value,
                    enteredAmount = enteredAmount,
                    quoteFlow = quoteFlow,
                    swapFee = swapFee,
                )?.let(::add)
            }
        }.toPersistentList()
    }

    fun getApprovalInProgressStateNotification(
        notifications: ImmutableList<NotificationUM>,
    ): ImmutableList<NotificationUM> {
        val updatedNotifications = notifications
            .filterNot { it is SwapNotificationUM.Info.PermissionNeeded }
            .toMutableList()

        updatedNotifications.add(0, SwapNotificationUM.Error.ApprovalInProgressWarning)

        return updatedNotifications.toPersistentList()
    }

    fun getConfirmationStateNotifications(
        quoteModel: SwapState.QuotesLoadedState,
        feeCryptoCurrencyStatus: CryptoCurrencyStatus?,
        swapFee: SwapFee?,
        feeError: GetFeeError?,
        isFeeCurrencyInStack: Boolean,
        isHighNetworkFee: Boolean = false,
        lowSlippage: TextReference? = null,
        enteredAmount: BigDecimal? = null,
    ): ImmutableList<NotificationUM> {
        val warnings = buildList {
            maybeAddPredictionTopUpLimitWarning(quoteModel)
            maybeAddRegionRestrictionError(quoteModel)
            maybeAddFeeErrorNotification(feeCryptoCurrencyStatus, quoteModel, feeError)
            maybeAddRentExemptionError(quoteModel)
            maybeAddDomainWarnings(quoteModel, feeCryptoCurrencyStatus, swapFee)
            maybeAddNeedReserveToCreateAccountWarning(quoteModel)
            maybeAddPermissionNeededWarning(quoteModel)
            maybeAddNetworkFeeCoverageWarning(quoteModel, swapFee, enteredAmount)
            maybeAddUnableCoverFeeWarning(
                quoteModel = quoteModel,
                feeCryptoCurrencyStatus = feeCryptoCurrencyStatus,
                swapFee = swapFee,
                isFeeCurrencyInStack = isFeeCurrencyInStack,
            )
            maybeAddTransactionInProgressWarning(quoteModel)
            maybeAddPriceImpactNotification(quoteModel.priceImpact)
            maybeAddHighNetworkFeeWarning(isHighNetworkFee)
            maybeAddLowSlippageWarning(lowSlippage, actions.onSlippageClick)
        }
        return warnings.toPersistentList()
    }

    private fun MutableList<NotificationUM>.maybeAddPredictionTopUpLimitWarning(
        quoteModel: SwapState.QuotesLoadedState,
    ) {
        val warning = predictionTopUpLimitsProvider()?.warningFor(quoteModel.toTokenInfo.tokenAmount.value)
        if (warning != null) add(warning)
    }

    private fun MutableList<NotificationUM>.maybeAddHighNetworkFeeWarning(isHighNetworkFee: Boolean) {
        if (isHighNetworkFee) {
            add(NotificationUM.Warning.HighNetworkFee)
        }
    }

    @Suppress("CanBeNonNullable")
    private fun MutableList<NotificationUM>.maybeAddLowSlippageWarning(
        lowSlippage: TextReference?,
        onClick: () -> Unit,
    ) {
        if (lowSlippage != null) add(SwapNotificationUM.Warning.LowSlippage(lowSlippage, onClick))
    }

    private fun MutableList<NotificationUM>.maybeAddRegionRestrictionError(quoteModel: SwapState.QuotesLoadedState) {
        if (quoteModel.isRestricted) {
            add(SwapNotificationUM.Error.RegionalRestriction)
        }
    }

    private fun MutableList<NotificationUM>.maybeAddRentExemptionError(quoteModel: SwapState.QuotesLoadedState) {
        quoteModel.currencyCheck?.rentWarning?.let {
            add(NotificationUM.Solana.RentInfo(it))
        }
    }

    private fun MutableList<NotificationUM>.maybeAddTransactionInProgressWarning(
        quoteModel: SwapState.QuotesLoadedState,
    ) {
        if (quoteModel.permissionState is PermissionDataState.PermissionLoading) {
            add(SwapNotificationUM.Error.ApprovalInProgressWarning)
        } else if (quoteModel.preparedSwapConfigState.hasOutgoingTransaction) {
            val fromCurrency = quoteModel.fromTokenInfo.swapCurrencyStatus.currency
            add(
                SwapNotificationUM.Error.TransactionInProgressWarning(
                    currencySymbol = fromCurrency.network.currencySymbol,
                ),
            )
        }
    }

    private fun MutableList<NotificationUM>.maybeAddPriceImpactNotification(priceImpact: PriceImpact) {
        val notification = when (val warning = priceImpact.warningOrNull(isLiquidityWordingProvider())) {
            is PriceImpactWarning.Moderate -> SwapNotificationUM.Warning.HighPriceImpact(warning)
            is PriceImpactWarning.Severe -> SwapNotificationUM.Warning.TradeTooHigh(warning)
            null -> return
        }

        add(notification)
    }

    private fun MutableList<NotificationUM>.maybeAddDomainWarnings(
        quoteModel: SwapState.QuotesLoadedState,
        feeCryptoCurrencyStatus: CryptoCurrencyStatus?,
        swapFee: SwapFee?,
    ) {
        val swapCurrencyStatus = quoteModel.fromTokenInfo.swapCurrencyStatus
        val balanceStatus = quoteModel.preparedSwapConfigState.balanceStatus
        val amount = quoteModel.fromTokenInfo.tokenAmount
        val amountToRequest = (balanceStatus as? SwapBalanceStatus.FeeAdjustedAmount)?.adjustedAmount ?: amount
        val feeValue = swapFee?.fee?.amount?.value.orZero()
        val isCardano = BlockchainUtils.isCardano(swapCurrencyStatus.currency.network.rawId)
        // blockchain specific

        addExistentialWarningNotification(
            existentialDeposit = quoteModel.currencyCheck?.existentialDeposit,
            feeAmount = feeValue,
            sendingAmount = amountToRequest.value,
            cryptoCurrencyStatus = swapCurrencyStatus.status,
            onReduceClick = { reduceBy, reduceByDiff, _ ->
                actions.onReduceByAmount(
                    // use in swap notification amountToRequest because fee is already subtracted
                    amountToRequest.copy(value = amountToRequest.value.minus(reduceByDiff)),
                    reduceBy,
                )
            },
        )
        addValidateTransactionNotifications(
            dustValue = quoteModel.currencyCheck?.dustValue.orZero(),
            validationError = quoteModel.validationResult,
            cryptoCurrency = swapCurrencyStatus.currency,
            minAdaValue = quoteModel.minAdaValue,
            onReduceClick = { reduceTo, _ ->
                actions.onReduceToAmount(amount.copy(value = reduceTo))
            },
        )
        if (!isCardano && !feeValue.isZero()) {
            addDustWarningNotification(
                dustValue = quoteModel.currencyCheck?.dustValue,
                feeValue = feeValue,
                sendingAmount = amountToRequest.value,
                cryptoCurrencyStatus = swapCurrencyStatus.status,
                feeCurrencyStatus = feeCryptoCurrencyStatus,
            )
        }
        addReserveAmountErrorNotification(
            reserveAmount = quoteModel.currencyCheck?.reserveAmount,
            sendingAmount = amountToRequest.value,
            cryptoCurrency = swapCurrencyStatus.currency,
            feeCryptoCurrency = feeCryptoCurrencyStatus?.currency,
            isAccountFunded = true, // consider the account is funded on the provider side
            hasRequiredTrustline = false,
        )
        addReduceAmountNotification(
            cryptoCurrencyStatus = swapCurrencyStatus.status,
            fromAmount = quoteModel.fromTokenInfo.tokenAmount,
            onReduceByAmount = actions.onReduceByAmount,
        )
        addTransactionLimitErrorNotification(
            currencyCheck = quoteModel.currencyCheck,
            sendingAmount = amountToRequest.value,
            cryptoCurrencyStatus = swapCurrencyStatus.status,
            feeCurrencyStatus = feeCryptoCurrencyStatus,
            feeValue = feeValue,
            onReduceClick = { reduceTo, _ ->
                actions.onReduceToAmount(amountToRequest.copy(value = reduceTo))
            },
        )
    }

    private fun MutableList<NotificationUM>.maybeAddNeedReserveToCreateAccountWarning(
        quoteModel: SwapState.QuotesLoadedState,
    ) {
        val status = quoteModel.toTokenInfo.swapCurrencyStatus.status.value
        if (status is CryptoCurrencyStatus.NoAccount) {
            val amount = quoteModel.toTokenInfo.tokenAmount.value
            val amountToCreateAccount = status.amountToCreateAccount
            val currencyTo = quoteModel.toTokenInfo.swapCurrencyStatus.currency
            if (amount < amountToCreateAccount) {
                add(
                    SwapNotificationUM.Warning.NeedReserveToCreateAccount(
                        receiveAmount = status.amountToCreateAccount.parseBigDecimal(currencyTo.decimals),
                        receiveToken = currencyTo.symbol,
                    ),
                )
            }
        }
    }

    private fun MutableList<NotificationUM>.maybeAddPermissionNeededWarning(quoteModel: SwapState.QuotesLoadedState) {
        // The fee coin cannot cover the approve fee — maybeAddUnableCoverFeeWarning shows the
        // insufficient-fee error instead, and the approve prompt must not be offered.
        if (quoteModel.preparedSwapConfigState.balanceStatus is SwapBalanceStatus.InsufficientFee) return
        if (quoteModel.permissionState is PermissionDataState.PermissionRequired) {
            add(
                SwapNotificationUM.Info.PermissionNeeded(
                    onApproveClick = actions.onApproveClick,
                    onLearnMoreClick = { actions.onLinkClick(TangemSiteUrlBuilder.HELP_CENTER_SWAP_URL) },
                ),
            )
        }
    }

    @Suppress("CanBeNonNullable")
    private fun MutableList<NotificationUM>.maybeAddNetworkFeeCoverageWarning(
        quoteModel: SwapState.QuotesLoadedState,
        swapFee: SwapFee?,
        enteredAmount: BigDecimal?,
    ) {
        when (val balanceStatus = quoteModel.preparedSwapConfigState.balanceStatus) {
            is SwapBalanceStatus.FeeAdjustedAmount -> {
                if (swapFee == null) return
                if (!needShowNetworkFeeCoverageWarningShow(quoteModel)) return
                feeCoverageNotification(
                    fromStatus = quoteModel.fromTokenInfo.swapCurrencyStatus.status,
                    adjustedAmount = balanceStatus.adjustedAmount.value,
                    enteredAmount = enteredAmount,
                    quoteFlow = quoteModel.quoteFlow,
                    swapFee = swapFee,
                )?.let(::add)
            }
            else -> Unit
        }
    }

    /**
     * A CEX-like cut names what the entered amount was actually cut by, which is less than the fee below Max. A DEX cut
     * includes headroom, so it names the fee instead. `null` when nothing was cut.
     */
    private fun feeCoverageNotification(
        fromStatus: CryptoCurrencyStatus,
        adjustedAmount: BigDecimal,
        enteredAmount: BigDecimal?,
        quoteFlow: ResolvedFlow?,
        swapFee: SwapFee,
    ): NotificationUM.Warning.FeeCoverageNotification? {
        if (!isMaxFeeCoverageEnabled() || enteredAmount == null) return formatFeeCoverageNotification(swapFee)
        val reducedBy = enteredAmount - adjustedAmount
        if (reducedBy.signum() <= 0) return null
        return if (quoteFlow == ResolvedFlow.CexLike) {
            formatAmountCutNotification(fromStatus, reducedBy)
        } else {
            formatFeeCoverageNotification(swapFee)
        }
    }

    /** The amount the entered one was actually cut by, which can differ from the current fee once that moved. */
    private fun formatAmountCutNotification(
        fromStatus: CryptoCurrencyStatus,
        reducedBy: BigDecimal,
    ): NotificationUM.Warning.FeeCoverageNotification {
        val cryptoAmount = reducedBy.format {
            crypto(symbol = fromStatus.currency.symbol, decimals = fromStatus.currency.decimals)
        }
        val appCurrency = appCurrencyProvider()
        val fiatAmount = fromStatus.value.fiatRate?.multiply(reducedBy).format {
            fiat(fiatCurrencyCode = appCurrency.code, fiatCurrencySymbol = appCurrency.symbol)
        }
        return NotificationUM.Warning.FeeCoverageNotification(cryptoAmount = cryptoAmount, fiatAmount = fiatAmount)
    }

    private fun formatFeeCoverageNotification(swapFee: SwapFee): NotificationUM.Warning.FeeCoverageNotification {
        val feeAmount = swapFee.fee.amount
        // fee.amount already includes the bridge fee (folded in SwapFeeFactory); no re-add.
        val totalFeeValue = feeAmount.value ?: BigDecimal.ZERO
        val cryptoAmount = totalFeeValue.format {
            crypto(symbol = feeAmount.currencySymbol, decimals = feeAmount.decimals)
        }
        val appCurrency = appCurrencyProvider()
        val fiatRate = swapFee.selectedFeeToken.value.fiatRate
        val fiatAmount = fiatRate?.multiply(totalFeeValue).format {
            fiat(fiatCurrencyCode = appCurrency.code, fiatCurrencySymbol = appCurrency.symbol)
        }
        return NotificationUM.Warning.FeeCoverageNotification(
            cryptoAmount = cryptoAmount,
            fiatAmount = fiatAmount,
        )
    }

    @Suppress("CyclomaticComplexMethod", "CanBeNonNullable")
    private fun MutableList<NotificationUM>.maybeAddUnableCoverFeeWarning(
        quoteModel: SwapState.QuotesLoadedState,
        feeCryptoCurrencyStatus: CryptoCurrencyStatus?,
        swapFee: SwapFee?,
        isFeeCurrencyInStack: Boolean,
    ) {
        if (feeCryptoCurrencyStatus == null) return
        val fromSwapCurrency = quoteModel.fromTokenInfo.swapCurrencyStatus
        val fromCurrency = fromSwapCurrency.currency
        val balanceStatus = quoteModel.preparedSwapConfigState.balanceStatus
        val insufficientFee = balanceStatus as? SwapBalanceStatus.InsufficientFee
        val isPermissionResolved = quoteModel.permissionState !is PermissionDataState.PermissionLoading

        val isNotEnoughFee = insufficientFee != null

        // Suppress only while the gasless selector has not resolved a fee token yet — until then the
        // balance status still reflects the native coin and warning about it would be premature. Once
        // [swapFee] is known it names the token that actually pays, so an insufficient balance is final
        // and must be surfaced. On networks without gasless support the warning always shows.
        val isFeeTokenUnresolved = swapFee == null &&
            isEvmGaslessFeeSupportedForNetwork(fromCurrency.network) && quoteModel.quoteFlow == ResolvedFlow.CexLike
        if (isPermissionResolved && !isFeeTokenUnresolved && isNotEnoughFee) {
            add(
                if (fromCurrency.id == feeCryptoCurrencyStatus.currency.id) {
                    SwapNotificationUM.Error.InsufficientFunds
                } else {
                    SwapNotificationUM.Error.UnableToCoverFeeWarning(
                        fromToken = fromCurrency,
                        feeCurrency = feeCryptoCurrencyStatus.currency,
                        currencyName = insufficientFee.feeCurrencyName ?: fromCurrency.network.name,
                        currencySymbol = insufficientFee.feeCurrencySymbol ?: fromCurrency.network.currencySymbol,
                        onConfirmClick = if (isFeeCurrencyInStack) {
                            null
                        } else {
                            { actions.openTokenDetailsScreen(feeCryptoCurrencyStatus.currency) }
                        },
                    )
                },
            )
        }
    }

    private fun MutableList<NotificationUM>.maybeAddFeeErrorNotification(
        feeCryptoCurrencyStatus: CryptoCurrencyStatus?,
        quoteModel: SwapState.QuotesLoadedState,
        feeError: GetFeeError?,
    ) {
        // A restricted DEX quote has no exchange-data to estimate the fee from, and the swap can't run anyway.
        if (quoteModel.isRestricted) return
        val isFeeErrorShown = when (quoteModel.permissionState) {
            is PermissionDataState.Empty -> true
            is PermissionDataState.PermissionSettings ->
                quoteModel.fromTokenInfo.swapCurrencyStatus.account is Account.Money
            else -> false
        }
        if (feeError == null || feeCryptoCurrencyStatus == null || !isFeeErrorShown) return

        when (feeError) {
            is GetFeeError.GaslessError.TronAllowanceTooHigh -> add(
                feeError.toReapprovalNotification(quoteModel.fromTokenInfo.swapCurrencyStatus.currency),
            )
            is GetFeeError.BlockchainErrors.TooLargeSolanaTransactionError -> {
                add(
                    getWarningForError(
                        expressDataError = ExpressDataError.TooLargeSolanaTransactionError(),
                        fromToken = quoteModel.fromTokenInfo.swapCurrencyStatus.currency,
                        onRetryClick = actions.onRetryClick,
                    ),
                )
            }
            is GetFeeError.DataError -> {
                val error = feeError.cause
                if (error is ExpressDataError) {
                    addAll(
                        getQuotesErrorStateNotifications(
                            expressDataError = error,
                            fromStatus = quoteModel.fromTokenInfo.swapCurrencyStatus.status,
                            balanceStatus = quoteModel.preparedSwapConfigState.balanceStatus,
                            swapFee = null,
                            enteredAmount = null,
                            quoteFlow = null,
                            isMinimumMissedByFee = false,
                        ),
                    )
                } else {
                    addFeeUnreachableNotification(
                        tokenStatus = quoteModel.fromTokenInfo.swapCurrencyStatus.status,
                        coinStatus = feeCryptoCurrencyStatus,
                        feeError = feeError,
                        dustValue = quoteModel.currencyCheck?.dustValue,
                        onReload = actions.onRetryClick,
                        onClick = actions.openTokenDetailsScreen,
                    )
                }
            }
            else -> addFeeUnreachableNotification(
                tokenStatus = quoteModel.fromTokenInfo.swapCurrencyStatus.status,
                coinStatus = feeCryptoCurrencyStatus,
                feeError = feeError,
                dustValue = quoteModel.currencyCheck?.dustValue,
                onReload = actions.onRetryClick,
                onClick = actions.openTokenDetailsScreen,
            )
        }
    }

    private fun GetFeeError.GaslessError.TronAllowanceTooHigh.toReapprovalNotification(
        fromCurrency: CryptoCurrency,
    ): NotificationUM {
        val reapproval = reapproval ?: return NotificationUM.Error.TotalExceedsBalance
        val leaveAmount = (balance - reapproval.amount).format { crypto(fromCurrency) }
        return SwapNotificationUM.Error.TronReapprovalRequired(
            leaveAmount = leaveAmount,
            onConfirmClick = { actions.onTronReapproveClick(reapproval.spenderAddress, reapproval.amount) },
        )
    }

    private fun MutableList<NotificationUM>.addReduceAmountNotification(
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        fromAmount: SwapAmount,
        onReduceByAmount: (SwapAmount, BigDecimal) -> Unit,
    ) {
        val isTezos = isTezos(cryptoCurrencyStatus.currency.network.rawId)
        val balance = cryptoCurrencyStatus.value.amount ?: BigDecimal.ZERO
        val threshold = getTezosThreshold()
        val isTotalBalance = fromAmount.value >= balance && balance > threshold
        if (isTezos && isTotalBalance) {
            add(
                SwapNotificationUM.Warning.ReduceAmount(
                    currencyName = cryptoCurrencyStatus.currency.name,
                    amount = threshold.toPlainString(),
                    onConfirmClick = {
                        val patchedAmount = fromAmount.copy(
                            value = fromAmount.value - threshold,
                        )
                        onReduceByAmount(patchedAmount, threshold)
                    },
                ),
            )
        }
    }

    private fun getWarningForError(
        expressDataError: ExpressDataError,
        fromToken: CryptoCurrency,
        onRetryClick: () -> Unit,
        isMinimumMissedByFee: Boolean = false,
    ): NotificationUM {
        return when (expressDataError) {
            is ExpressDataError.ExchangeTooSmallAmountError -> SwapNotificationUM.Error.MinimalAmountError(
                amount = expressDataError.amount.value.format {
                    crypto(fromToken.symbol, fromToken.decimals)
                },
                isMissedByFee = isMinimumMissedByFee,
            )
            is ExpressDataError.ExchangeTooBigAmountError -> SwapNotificationUM.Error.MaximumAmountError(
                expressDataError.amount.value.format {
                    crypto(fromToken.symbol, fromToken.decimals)
                },
            )
            else -> {
                val expressError = expressDataError.toExpressError()
                SwapNotificationUM.Warning.ExpressErrorWarning(
                    expressError = expressError,
                    onConfirmClick = onRetryClick,
                )
            }
        }
    }

    private fun needShowNetworkFeeCoverageWarningShow(quoteModel: SwapState.QuotesLoadedState): Boolean {
        return quoteModel.currencyCheck?.existentialDeposit == null
    }
}

@Deprecated("Remove with ExpressDataError")
@Suppress("CyclomaticComplexMethod")
internal fun ExpressDataError.toExpressError(): ExpressError = when (this) {
    is ExpressDataError.BadRequest -> ExpressError.BadRequest(code)
    is ExpressDataError.SwapsAreUnavailableNowError -> ExpressError.Forbidden(code)
    is ExpressDataError.ExchangeProviderNotFoundError -> ExpressError.ProviderNotFoundError(code)
    is ExpressDataError.ExchangeProviderNotActiveError -> ExpressError.ProviderNotActiveError(code)
    is ExpressDataError.ExchangeProviderNotAvailableError -> ExpressError.ProviderNotAvailableError(code)
    is ExpressDataError.ExchangeProviderProviderInternalError -> ExpressError.ProviderInternalError(code)
    is ExpressDataError.ExchangeNotPossibleError -> ExpressError.ExchangeNotPossibleError(code)
    is ExpressDataError.ExchangeInvalidAmountError -> ExpressError.InvalidAmountError(code)
    is ExpressDataError.ExchangeNotEnoughBalanceError -> ExpressError.NotEnoughBalanceError(code)
    is ExpressDataError.ExchangeNotEnoughBalanceForGasFeeError -> ExpressError.NotEnoughBalanceForGasFeeError(code)
    is ExpressDataError.ExchangeInvalidAddressError -> ExpressError.InvalidAddressError(code)
    is ExpressDataError.ExchangeProviderAddressBannedByAmlError ->
        ExpressError.ExchangeProviderAddressBannedByAmlError(code)
    is ExpressDataError.ExchangeTooSmallAmountError -> ExpressError.AmountError.TooSmallError(code, amount.value)
    is ExpressDataError.ExchangeTooBigAmountError -> ExpressError.AmountError.TooBigError(code, amount.value)
    is ExpressDataError.ExchangeNotEnoughAllowanceError -> ExpressError.AmountError.NotEnoughAllowanceError(
        code = code,
        amount = currentAllowance,
    )
    is ExpressDataError.ExchangeInvalidFromDecimalsError -> ExpressError.InvalidFromDecimalsError(
        code = code,
        receivedFromDecimals = receivedFromDecimals,
        expressFromDecimals = expressFromDecimals,
    )
    is ExpressDataError.ProviderDifferentAmountError -> ExpressError.ProviderDifferentAmountError(
        code = code,
        fromAmount = fromAmount,
        fromProviderAmount = fromProviderAmount,
        decimals = decimals,
    )
    is ExpressDataError.InvalidSignatureError -> ExpressError.InvalidSignatureError(code)
    is ExpressDataError.InvalidRequestIdError -> ExpressError.InvalidRequestIdError(code)
    is ExpressDataError.InvalidPayoutAddressError -> ExpressError.InvalidPayoutAddressError(code)
    is ExpressDataError.UnknownErrorWithCode -> ExpressError.InternalError(code)
    is ExpressDataError.UnknownError -> ExpressError.UnknownError()
    is ExpressDataError.TooLargeSolanaTransactionError -> ExpressError.TooLargeSolanaTransactionError()
    is ExpressDataError.DexActiveSupplyError -> ExpressError.DexActiveSupplyError()
}