package com.tangem.features.yield.supply.impl.subcomponents.notifications.model

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.extensions.networkIconResId
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.event.NetworkFeeUnavailableAnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.tokens.GetBalanceNotEnoughForFeeWarningUseCase
import com.tangem.domain.tokens.model.warnings.CryptoCurrencyWarning
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsAction
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsFeatureEntry
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsRequester
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.features.yield.supply.impl.subcomponents.YieldSupplyActionModelTestBase
import com.tangem.features.yield.supply.impl.subcomponents.notifications.YieldSupplyNotificationsComponent
import com.tangem.features.yield.supply.impl.subcomponents.notifications.YieldSupplyNotificationsUpdateListener
import com.tangem.features.yield.supply.impl.subcomponents.notifications.entity.YieldSupplyNotificationData
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
internal class YieldSupplyNotificationsModelTest : YieldSupplyActionModelTestBase() {

    private val router: Router = mockk(relaxed = true)
    private val getBalanceNotEnoughForFeeWarningUseCase: GetBalanceNotEnoughForFeeWarningUseCase = mockk()
    private val updateListener: YieldSupplyNotificationsUpdateListener = mockk(relaxed = true)
    private val moneyAccountDetailsRequester: MoneyAccountDetailsRequester = mockk(relaxed = true)
    private val callback: YieldSupplyNotificationsComponent.ModelCallback = mockk(relaxed = true)
    private val updates = MutableSharedFlow<YieldSupplyNotificationData>()

    private val usdc: CryptoCurrency.Token = token().copy(
        id = CryptoCurrency.ID(
            prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
            body = CryptoCurrency.ID.Body.NetworkId("ethereum"),
            suffix = CryptoCurrency.ID.Suffix.RawID("usd-coin"),
        ),
        name = "USD Coin",
        symbol = "USDC",
        contractAddress = "0xUSDC",
    )

    @BeforeEach
    fun setUp() {
        clearMocks(router, getBalanceNotEnoughForFeeWarningUseCase, updateListener, moneyAccountDetailsRequester)
        clearMocks(callback)
        every { updateListener.updateTriggerFlow } returns updates
        coEvery { getBalanceNotEnoughForFeeWarningUseCase(any(), any(), any(), any()) } returns null.right()
    }

    @Test
    fun `GIVEN picked fee token is short WHEN not enough funds THEN cannot cover banner and analytics sent`() =
        runTest {
            // Arrange
            val model = createModel(feeStatus = statusOf(usdc))

            // Act
            updates.emit(
                YieldSupplyNotificationData(feeValue = null, feeError = GetFeeError.GaslessError.NotEnoughFunds),
            )
            advanceUntilIdle()

            // Assert
            val notification = model.uiState.value.single() as NotificationUM.Error.TokenExceedsBalance
            assertThat(notification.copy(onClick = null)).isEqualTo(
                NotificationUM.Error.TokenExceedsBalance(
                    networkIconId = usdc.networkIconResId,
                    currencyName = "TEST_TOKEN",
                    feeName = "USD Coin",
                    feeSymbol = "USDC",
                    networkName = "Ethereum",
                ),
            )
            verify(exactly = 1) {
                analytics.send(
                    YieldSupplyAnalytics.NoticeNotEnoughFee(
                        token = "TTK",
                        blockchain = "Ethereum",
                        balance = AnalyticsParam.TokenBalanceState.Full,
                    ),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN picked fee token is empty WHEN not enough funds THEN a single cannot cover banner`() = runTest {
        // Arrange
        coEvery { getBalanceNotEnoughForFeeWarningUseCase(any(), any(), any(), any()) } returns
            CryptoCurrencyWarning.BalanceNotEnoughForFee(tokenCurrency = token, coinCurrency = usdc).right()
        val model = createModel(feeStatus = statusOf(usdc))

        // Act
        updates.emit(YieldSupplyNotificationData(feeValue = null, feeError = GetFeeError.GaslessError.NotEnoughFunds))
        advanceUntilIdle()

        // Assert
        val notification = model.uiState.value.single() as NotificationUM.Error.TokenExceedsBalance
        assertThat(notification.copy(onClick = null)).isEqualTo(
            NotificationUM.Error.TokenExceedsBalance(
                networkIconId = usdc.networkIconResId,
                currencyName = "TEST_TOKEN",
                feeName = "USD Coin",
                feeSymbol = "USDC",
                networkName = "USD Coin",
            ),
        )
        verify(exactly = 1) { analytics.send(ofType<YieldSupplyAnalytics.NoticeNotEnoughFee>()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN fee unreachable WHEN unknown error THEN no cannot cover banner nor analytics`() = runTest {
        // Arrange
        val model = createModel(feeStatus = statusOf(usdc))

        // Act
        updates.emit(YieldSupplyNotificationData(feeValue = null, feeError = GetFeeError.UnknownError))
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.none { it is NotificationUM.Error.TokenExceedsBalance }).isTrue()
        verify(exactly = 0) { analytics.send(ofType<YieldSupplyAnalytics.NoticeNotEnoughFee>()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a portfolio flow WHEN the fee banner is tapped THEN the fee token screen opens`() = runTest {
        // Arrange
        val model = createModelWithFeeBanner(account = AccountKind.Portfolio)

        // Act
        model.clickFeeBanner()

        // Assert
        verify(exactly = 1) {
            router.push(TokenDetailsFeatureEntry(userWalletId = userWalletId, currency = usdc), any())
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a Money flow WHEN fee currency is short THEN unable to cover banner names the token`() = runTest {
        // Arrange & Act
        val model = createModelWithFeeBanner(account = AccountKind.Money)

        // Assert
        val notification = model.uiState.value.single() as NotificationUM.Error.YieldSupplyUnableToCoverFee
        assertThat(notification).isEqualTo(
            NotificationUM.Error.YieldSupplyUnableToCoverFee(
                networkIconId = token.networkIconResId,
                currencyName = "TEST_TOKEN",
                networkName = "Ethereum",
                onClick = notification.onClick,
            ),
        )
        verify(exactly = 1) {
            analytics.send(
                YieldSupplyAnalytics.NoticeNotEnoughFee(
                    token = "TTK",
                    blockchain = "Ethereum",
                    balance = AnalyticsParam.TokenBalanceState.Full,
                ),
            )
        }
        coVerify(exactly = 1) { updateListener.callbackHasError(true) }
        coVerify(exactly = 1) { updateListener.callbackCannotCoverFee(true) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a Money flow WHEN the fee banner is tapped THEN back to Money account and add funds requested`() =
        runTest {
            // Arrange
            every { router.popTo(MoneyAccountDetailsFeatureEntry::class, any()) } answers {
                secondArg<(Boolean) -> Unit>().invoke(true)
            }
            val model = createModelWithFeeBanner(account = AccountKind.Money)

            // Act
            model.clickMoneyFeeBanner()

            // Assert
            verifyOrder {
                callback.onDismissRequest()
                router.popTo(MoneyAccountDetailsFeatureEntry::class, any())
                moneyAccountDetailsRequester.request(userWalletId, MoneyAccountDetailsAction.AddFunds)
            }
            verify(exactly = 0) { router.push(any(), any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN Money account not in stack WHEN the fee banner is tapped THEN add funds not requested`() = runTest {
        // Arrange
        every { router.popTo(MoneyAccountDetailsFeatureEntry::class, any()) } answers {
            secondArg<(Boolean) -> Unit>().invoke(false)
        }
        val model = createModelWithFeeBanner(account = AccountKind.Money)

        // Act
        model.clickMoneyFeeBanner()

        // Assert
        verify(exactly = 0) { moneyAccountDetailsRequester.request(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN fee unreachable banner WHEN retry tapped and banner shown again THEN event sent again`() = runTest {
        // Arrange
        val model = createModel(feeStatus = statusOf(usdc))
        updates.emit(YieldSupplyNotificationData(feeValue = null, feeError = GetFeeError.UnknownError))
        advanceUntilIdle()

        // Act
        model.clickFeeRetry()
        updates.emit(YieldSupplyNotificationData(feeValue = null, feeError = GetFeeError.UnknownError))
        advanceUntilIdle()

        // Assert
        verify(exactly = 2) {
            analytics.send(NetworkFeeUnavailableAnalyticsEvent(NetworkFeeUnavailableAnalyticsEvent.Source.Earning))
        }
        verify(exactly = 1) { callback.onFeeReload() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN fee unreachable banner WHEN notifications rebuilt without retry THEN event sent once`() = runTest {
        // Arrange
        val model = createModel(feeStatus = statusOf(usdc))

        // Act
        repeat(2) {
            updates.emit(YieldSupplyNotificationData(feeValue = null, feeError = GetFeeError.UnknownError))
            advanceUntilIdle()
        }

        // Assert
        verify(exactly = 1) {
            analytics.send(NetworkFeeUnavailableAnalyticsEvent(NetworkFeeUnavailableAnalyticsEvent.Source.Earning))
        }
        model.onDestroy()
    }

    private suspend fun TestScope.createModelWithFeeBanner(account: AccountKind): YieldSupplyNotificationsModel {
        coEvery { getBalanceNotEnoughForFeeWarningUseCase(any(), any(), any(), any()) } returns
            CryptoCurrencyWarning.BalanceNotEnoughForFee(tokenCurrency = token, coinCurrency = usdc).right()
        val model = createModel(feeStatus = statusOf(usdc), account = account)
        updates.emit(YieldSupplyNotificationData(feeValue = null, feeError = GetFeeError.GaslessError.NotEnoughFunds))
        advanceUntilIdle()
        return model
    }

    private fun YieldSupplyNotificationsModel.clickFeeBanner() {
        val notification = uiState.value.single() as NotificationUM.Error.TokenExceedsBalance
        notification.onClick?.invoke()
    }

    private fun YieldSupplyNotificationsModel.clickFeeRetry() {
        val notification = uiState.value.filterIsInstance<NotificationUM.Warning.NetworkFeeUnreachable>().single()
        notification.onRefresh()
    }

    private fun YieldSupplyNotificationsModel.clickMoneyFeeBanner() {
        val notification = uiState.value.single() as NotificationUM.Error.YieldSupplyUnableToCoverFee
        notification.onClick()
    }

    private fun TestScope.createModel(
        feeStatus: CryptoCurrencyStatus,
        account: AccountKind = AccountKind.Portfolio,
    ): YieldSupplyNotificationsModel {
        val model = YieldSupplyNotificationsModel(
            paramsContainer = MutableParamsContainer(
                YieldSupplyNotificationsComponent.Params(
                    userWalletId = userWalletId,
                    cryptoCurrencyStatusFlow = cryptoCurrencyStatusFlow,
                    feeCryptoCurrencyStatusFlow = MutableStateFlow(feeStatus),
                    account = account,
                    callback = callback,
                ),
            ),
            dispatchers = createTestingCoroutineDispatcherProvider(),
            analyticsEventHandler = analytics,
            router = router,
            getBalanceNotEnoughForFeeWarningUseCase = getBalanceNotEnoughForFeeWarningUseCase,
            yieldSupplyNotificationsUpdateListener = updateListener,
            moneyAccountDetailsRequester = moneyAccountDetailsRequester,
        )
        advanceUntilIdle()
        return model
    }
}