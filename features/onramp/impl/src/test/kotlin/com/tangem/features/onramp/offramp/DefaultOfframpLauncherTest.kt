package com.tangem.features.onramp.offramp

import arrow.core.left
import arrow.core.right
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.offramp.GetOfframpUrlUseCase
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class DefaultOfframpLauncherTest {

    private val getOfframpUrlUseCase: GetOfframpUrlUseCase = mockk()
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val cryptoCurrencyStatus: CryptoCurrencyStatus = mockk()

    private val launcher = DefaultOfframpLauncher(
        getOfframpUrlUseCase = getOfframpUrlUseCase,
        urlOpener = urlOpener,
        analyticsEventHandler = analyticsEventHandler,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(getOfframpUrlUseCase, urlOpener, analyticsEventHandler)
    }

    @Test
    fun `GIVEN url available WHEN launch THEN opens url and sends screen opened`() = runTest {
        // Arrange
        coEvery { getOfframpUrlUseCase(USER_WALLET_ID, cryptoCurrencyStatus, APP_CURRENCY_CODE) } returns URL.right()

        // Act
        launcher.launch(USER_WALLET_ID, cryptoCurrencyStatus, APP_CURRENCY_CODE)

        // Assert
        verifyOrder {
            urlOpener.openUrl(URL)
            analyticsEventHandler.send(OfframpAnalyticsEvent.ScreenOpened)
        }
    }

    @Test
    fun `GIVEN url not available WHEN launch THEN nothing opened or sent`() = runTest {
        // Arrange
        coEvery {
            getOfframpUrlUseCase(USER_WALLET_ID, cryptoCurrencyStatus, APP_CURRENCY_CODE)
        } returns GetOfframpUrlUseCase.Error.UrlNotAvailable.left()

        // Act
        launcher.launch(USER_WALLET_ID, cryptoCurrencyStatus, APP_CURRENCY_CODE)

        // Assert
        verify(exactly = 0) { urlOpener.openUrl(any()) }
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("0011")
        const val APP_CURRENCY_CODE = "USD"
        const val URL = "https://offramp.example/sell"
    }
}