package com.tangem.features.onramp.selecttoken.model

import arrow.core.right
import com.tangem.common.ui.alerts.DemoModeGuard
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.exchange.RampStateManager
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.features.onramp.OnrampModelTestBase
import com.tangem.features.onramp.selecttoken.OnrampOperationAnalyticsEvent
import com.tangem.features.onramp.selecttoken.OnrampOperationComponent
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest

@OptIn(ExperimentalCoroutinesApi::class)
internal class OnrampOperationModelAnalyticsTest : OnrampModelTestBase() {

    private val rampStateManager: RampStateManager = mockk()
    private val status = mockk<CryptoCurrencyStatus> { every { currency } returns cryptoCurrency }

    @BeforeEach
    fun stubCurrency() {
        every { cryptoCurrency.symbol } returns SYMBOL
    }

    @Test
    fun `GIVEN buy operation WHEN model created THEN buy screen opened is sent`() = runTest {
        // Act
        val model = createModel(params = OnrampOperationComponent.Params.Buy(userWalletId))

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(OnrampOperationAnalyticsEvent.BuyScreenOpened()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN sell operation WHEN model created THEN sell screen opened is sent`() = runTest {
        // Act
        val model = createModel(params = OnrampOperationComponent.Params.Sell(userWalletId))

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(OnrampOperationAnalyticsEvent.SellScreenOpened()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN buy operation WHEN token clicked THEN buy token clicked with symbol is sent`() = runTest {
        // Arrange
        val model = createModel(params = OnrampOperationComponent.Params.Buy(userWalletId))

        // Act
        model.onTokenClick(status)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(OnrampOperationAnalyticsEvent.BuyTokenClicked(currencySymbol = SYMBOL))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN sell operation WHEN token clicked THEN sell token clicked with symbol is sent`() = runTest {
        // Arrange
        val model = createModel(params = OnrampOperationComponent.Params.Sell(userWalletId))

        // Act
        model.onTokenClick(status)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(OnrampOperationAnalyticsEvent.SellTokenClicked(currencySymbol = SYMBOL))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN available hot token WHEN clicked THEN hot token clicked with symbol is sent`() = runTest {
        // Arrange
        coEvery { rampStateManager.availableForBuy(any(), cryptoCurrency) } returns ScenarioUnavailabilityReason.None
        val model = createModel(params = OnrampOperationComponent.Params.Buy(userWalletId))

        // Act
        model.onHotTokenClick(status)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(OnrampOperationAnalyticsEvent.HotTokenClicked(currencySymbol = SYMBOL))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN unavailable hot token WHEN clicked THEN hot token clicked is not sent`() = runTest {
        // Arrange
        coEvery {
            rampStateManager.availableForBuy(any(), cryptoCurrency)
        } returns ScenarioUnavailabilityReason.BuyUnavailable(cryptoCurrencyName = SYMBOL)
        val model = createModel(params = OnrampOperationComponent.Params.Buy(userWalletId))

        // Act
        model.onHotTokenClick(status)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(ofType<OnrampOperationAnalyticsEvent.HotTokenClicked>()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN operation WHEN back clicked THEN close with the operation source is sent`(
        closeModel: CloseModel,
    ) = runTest {
        // Arrange
        val model = createModel(params = closeModel.createParams(userWalletId))

        // Act
        model.state.value.onBackClick()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(OnrampOperationAnalyticsEvent.ButtonClose(source = closeModel.source))
        }
        verify(exactly = 1) { router.pop() }
        model.onDestroy()
    }

    private fun TestScope.createModel(params: OnrampOperationComponent.Params): OnrampOperationModel {
        val wallet = mockk<UserWallet>(relaxed = true) { every { walletId } returns userWalletId }
        return OnrampOperationModel(
            paramsContainer = MutableParamsContainer(params),
            getWalletsUseCase = mockk<GetWalletsUseCase> { every { invokeSync() } returns listOf(wallet) },
            dispatchers = testDispatchers(),
            router = router,
            analyticsEventHandler = analyticsEventHandler,
            getSelectedAppCurrencyUseCase = mockk { coEvery { invokeSync() } returns AppCurrency.Default.right() },
            offrampLauncher = mockk(relaxed = true),
            demoModeGuard = DemoModeGuard(
                isDemoCardUseCase = mockk(relaxed = true),
                uiMessageSender = mockk(relaxed = true),
            ),
            rampStateManager = rampStateManager,
        )
    }

    data class CloseModel(
        val source: AnalyticsParam.ScreensSources,
        val createParams: (UserWalletId) -> OnrampOperationComponent.Params,
    ) {
        override fun toString() = source.name
    }

    companion object {
        private const val SYMBOL = "BTC"

        @JvmStatic
        fun provideTestModels() = listOf(
            CloseModel(AnalyticsParam.ScreensSources.Buy) { OnrampOperationComponent.Params.Buy(it) },
            CloseModel(AnalyticsParam.ScreensSources.Sell) { OnrampOperationComponent.Params.Sell(it) },
        )
    }
}