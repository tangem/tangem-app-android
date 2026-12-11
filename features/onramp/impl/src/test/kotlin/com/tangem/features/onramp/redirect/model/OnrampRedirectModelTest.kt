package com.tangem.features.onramp.redirect.model

import arrow.core.left
import arrow.core.right
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.onramp.GetOnrampRedirectUrlUseCase
import com.tangem.domain.onramp.analytics.OnrampAnalyticsEvent
import com.tangem.domain.onramp.model.OnrampProviderWithQuote
import com.tangem.domain.onramp.model.cache.OnrampTransaction
import com.tangem.domain.onramp.model.error.OnrampError
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.features.onramp.redirect.OnrampRedirectComponent
import com.tangem.features.onramp.success.OnrampSuccessScreenListener
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class OnrampRedirectModelTest {

    private val userWalletId = UserWalletId(stringValue = "0011")
    private val successTrigger = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    private val onBack: () -> Unit = mockk(relaxed = true)
    private val onSuccess: (String) -> Unit = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val getOnrampRedirectUrlUseCase: GetOnrampRedirectUrlUseCase = mockk()
    private val cryptoCurrency: CryptoCurrency = mockk(relaxed = true) { every { symbol } returns "BTC" }
    private val quote: OnrampProviderWithQuote.Data = mockk(relaxed = true) {
        every { provider.id } returns "mercuryo"
        every { provider.info.name } returns "Mercuryo"
        every { paymentMethod.name } returns "Card"
    }

    @Test
    fun `GIVEN redirected to provider WHEN purchase succeeds THEN host opens success for the transaction`() = runTest {
        // Arrange
        val model = createModel()
        model.latestOnrampTransaction = mockk<OnrampTransaction> { every { txId } returns TX_ID }

        // Act
        successTrigger.emit(true)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { onSuccess(TX_ID) }
        verify(exactly = 0) { onBack() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN redirected to provider WHEN purchase is not completed THEN redirect screen is closed`() = runTest {
        // Arrange
        val model = createModel()
        model.latestOnrampTransaction = mockk<OnrampTransaction> { every { txId } returns TX_ID }

        // Act
        successTrigger.emit(false)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { onBack() }
        verify(exactly = 0) { onSuccess(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no redirect yet WHEN success arrives THEN redirect screen is closed without success`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        successTrigger.emit(true)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { onBack() }
        verify(exactly = 0) { onSuccess(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN redirect url request fails WHEN redirect requested THEN errors event sent with provider`() = runTest {
        // Arrange
        coEvery { getOnrampRedirectUrlUseCase(any(), any(), any(), any()) } returns
            OnrampError.DataError(code = "500", description = "boom").left()
        val model = createModel()

        // Act
        model.getRedirectUrl(isSystemInDarkTheme = false)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                OnrampAnalyticsEvent.Errors(
                    tokenSymbol = "BTC",
                    errorCode = "500",
                    providerName = "Mercuryo",
                    paymentMethod = "Card",
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN redirect url received WHEN redirect requested THEN no analytics sent`() = runTest {
        // Arrange
        coEvery { getOnrampRedirectUrlUseCase(any(), any(), any(), any()) } returns
            mockk<OnrampTransaction>(relaxed = true).right()
        val model = createModel()

        // Act
        model.getRedirectUrl(isSystemInDarkTheme = false)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
        model.onDestroy()
    }

    private fun TestScope.createModel(): OnrampRedirectModel {
        val userWallet: UserWallet = mockk(relaxed = true) { every { walletId } returns userWalletId }
        val getWalletsUseCase: GetWalletsUseCase = mockk { every { invokeSync() } returns listOf(userWallet) }
        val successListener: OnrampSuccessScreenListener = mockk {
            every { onrampSuccessTriggerFlow } returns successTrigger
        }

        return OnrampRedirectModel(
            dispatchers = createTestingCoroutineDispatcherProvider(),
            urlOpener = mockk(relaxed = true),
            getOnrampRedirectUrlUseCase = getOnrampRedirectUrlUseCase,
            messageSender = mockk(relaxed = true),
            analyticsEventHandler = analyticsEventHandler,
            onrampSuccessScreenListener = successListener,
            getAppThemeModeUseCase = mockk { every { this@mockk.invoke() } returns emptyFlow() },
            router = mockk(relaxed = true),
            appTxHistoryFetcher = mockk(relaxed = true),
            paramsContainer = MutableParamsContainer(
                OnrampRedirectComponent.Params(
                    userWalletId = userWalletId,
                    onBack = onBack,
                    onSuccess = onSuccess,
                    cryptoCurrency = cryptoCurrency,
                    onrampProviderWithQuote = quote,
                ),
            ),
            getWalletsUseCase = getWalletsUseCase,
        ).also { advanceUntilIdle() }
    }

    private companion object {
        const val TX_ID = "tx_id"
    }
}