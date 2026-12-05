package com.tangem.features.yield.supply.impl.subcomponents.notifications.model

import com.tangem.common.ui.extensions.networkIconResId
import com.tangem.common.ui.notifications.NetworkFeeUnavailableNoticeAnalytics
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.common.ui.notifications.NotificationsFactory.addExceedsBalanceNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addFeeUnreachableNotification
import com.tangem.common.ui.notifications.NotificationsFactory.addHighFeeNotificationIfNoOther
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.event.NetworkFeeUnavailableAnalyticsEvent
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.tokens.GetBalanceNotEnoughForFeeWarningUseCase
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsAction
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsFeatureEntry
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsRequester
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.features.yield.supply.impl.subcomponents.notifications.YieldSupplyNotificationsComponent
import com.tangem.features.yield.supply.impl.subcomponents.notifications.YieldSupplyNotificationsUpdateListener
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.extensions.orZero
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.*

@Suppress("LongParameterList")
@ModelScoped
internal class YieldSupplyNotificationsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val router: Router,
    private val getBalanceNotEnoughForFeeWarningUseCase: GetBalanceNotEnoughForFeeWarningUseCase,
    private val yieldSupplyNotificationsUpdateListener: YieldSupplyNotificationsUpdateListener,
    private val moneyAccountDetailsRequester: MoneyAccountDetailsRequester,
) : Model() {

    private val params: YieldSupplyNotificationsComponent.Params = paramsContainer.require()
    private val networkFeeUnavailableNoticeAnalytics = NetworkFeeUnavailableNoticeAnalytics(
        analyticsEventHandler = analyticsEventHandler,
        source = NetworkFeeUnavailableAnalyticsEvent.Source.Earning,
    )

    val uiState: StateFlow<ImmutableList<NotificationUM>>
        field = MutableStateFlow(persistentListOf())

    init {
        subscribeToNotificationTrigger()
    }

    private fun subscribeToNotificationTrigger() {
        yieldSupplyNotificationsUpdateListener.updateTriggerFlow
            .onEach { data ->
                val cryptoCurrencyStatus = params.cryptoCurrencyStatusFlow.value
                val feeCryptoCurrencyStatus = params.feeCryptoCurrencyStatusFlow.value

                val notifications = buildList {
                    val cryptoCurrencyWarning = getBalanceNotEnoughForFeeWarningUseCase(
                        fee = data.feeValue.orZero(),
                        userWalletId = params.userWalletId,
                        tokenStatus = cryptoCurrencyStatus,
                        feeStatus = feeCryptoCurrencyStatus,
                    ).getOrNull()

                    addExceedsBalanceNotification(
                        cryptoCurrencyWarning = cryptoCurrencyWarning,
                        cryptoCurrencyStatus = cryptoCurrencyStatus,
                        shouldMergeFeeNetworkName = BlockchainUtils.isArbitrum(
                            networkId = cryptoCurrencyStatus.currency.network.rawId,
                        ),
                        onClick = ::openTokenDetails,
                        onAnalyticsEvent = { /*no-op*/ },
                        onResetAnalyticsEvent = { /*no-op*/ },
                    )

                    addFeeUnreachableNotification(
                        tokenStatus = cryptoCurrencyStatus,
                        coinStatus = feeCryptoCurrencyStatus,
                        feeError = data.feeError,
                        onClick = ::openTokenDetails,
                        dustValue = null,
                        onReload = ::onFeeReload,
                    )

                    // An empty fee token already gets the banner from the balance check above
                    val isFeeCurrencyShortShown = any { it is NotificationUM.Error.TokenExceedsBalance }
                    if (data.feeError is GetFeeError.GaslessError.NotEnoughFunds && !isFeeCurrencyShortShown) {
                        add(feeCurrencyCannotCoverNotification(cryptoCurrencyStatus, feeCryptoCurrencyStatus))
                    }

                    addHighFeeNotificationIfNoOther(
                        shouldShowHighFeeNotification = data.shouldShowHighFeeNotification,
                    )
                }.map { notification ->
                    notification.replaceFeeBannerForMoneyAccount(cryptoCurrencyStatus.currency)
                }

                sendAnalytics(notifications, cryptoCurrencyStatus)
                networkFeeUnavailableNoticeAnalytics.onNotificationsUpdated(notifications)

                uiState.update { notifications.toPersistentList() }

                // Business requirement that YieldSupplyHighNetworkFee is not an error and doesn't block the button
                val hasError = notifications.any { it !is NotificationUM.Info.YieldSupplyHighNetworkFee }
                yieldSupplyNotificationsUpdateListener.callbackHasError(hasError)
                yieldSupplyNotificationsUpdateListener.callbackCannotCoverFee(
                    cannotCoverFee = notifications.any { it.isNotEnoughFundsForFee() },
                )
            }.launchIn(modelScope)
    }

    /** A picked fee token short of the fee gives no amount to weigh, so the refusal itself tells it can't cover. */
    private fun feeCurrencyCannotCoverNotification(
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        feeCryptoCurrencyStatus: CryptoCurrencyStatus,
    ): NotificationUM.Error.TokenExceedsBalance {
        val feeCurrency = feeCryptoCurrencyStatus.currency
        return NotificationUM.Error.TokenExceedsBalance(
            networkIconId = feeCurrency.networkIconResId,
            currencyName = cryptoCurrencyStatus.currency.name,
            feeName = feeCurrency.name,
            feeSymbol = feeCurrency.symbol,
            networkName = feeCurrency.network.name,
            onClick = { openTokenDetails(feeCurrency) },
        )
    }

    private fun NotificationUM.replaceFeeBannerForMoneyAccount(currency: CryptoCurrency): NotificationUM {
        if (params.account != AccountKind.Money || this !is NotificationUM.Error.TokenExceedsBalance) return this
        return NotificationUM.Error.YieldSupplyUnableToCoverFee(
            networkIconId = currency.networkIconResId,
            currencyName = currency.name,
            networkName = currency.network.name,
            onClick = {
                params.callback.onDismissRequest()
                router.popTo(MoneyAccountDetailsFeatureEntry::class) { isSuccess ->
                    if (isSuccess) {
                        moneyAccountDetailsRequester.request(params.userWalletId, MoneyAccountDetailsAction.AddFunds)
                    }
                }
            },
        )
    }

    private fun NotificationUM.isNotEnoughFundsForFee(): Boolean {
        return this is NotificationUM.Error.TokenExceedsBalance ||
            this is NotificationUM.Error.YieldSupplyUnableToCoverFee
    }

    private fun sendAnalytics(notifications: List<NotificationUM>, cryptoCurrencyStatus: CryptoCurrencyStatus) {
        val currency = cryptoCurrencyStatus.currency
        if (notifications.any { it.isNotEnoughFundsForFee() }) {
            analyticsEventHandler.send(
                YieldSupplyAnalytics.NoticeNotEnoughFee(
                    token = currency.symbol,
                    blockchain = currency.network.name,
                    balance = AnalyticsParam.TokenBalanceState.fromAmount(cryptoCurrencyStatus.value.amount),
                ),
            )
        }

        if (notifications.any { it is NotificationUM.Info.YieldSupplyHighNetworkFee }) {
            analyticsEventHandler.send(
                YieldSupplyAnalytics.NoticeHighFee(
                    token = currency.symbol,
                    blockchain = currency.network.name,
                ),
            )
        }
    }

    private fun onFeeReload() {
        networkFeeUnavailableNoticeAnalytics.onRetry()
        params.callback.onFeeReload()
    }

    private fun openTokenDetails(cryptoCurrency: CryptoCurrency) {
        // A currency held outside the portfolio (the Money account POL) has no token details screen
        if (params.account.isHeldOutsidePortfolio) return

        router.push(
            TokenDetailsFeatureEntry(
                userWalletId = params.userWalletId,
                currency = cryptoCurrency,
            ),
        )
    }
}