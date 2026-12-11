package com.tangem.feature.tokendetails.presentation.tokendetails.state.factory

import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.ui.expressStatus.state.ExpressLinkUM
import com.tangem.common.ui.notifications.ExpressNotificationsUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.onramp.model.OnrampCurrency
import com.tangem.domain.onramp.model.OnrampStatus
import com.tangem.domain.onramp.model.cache.OnrampTransaction
import com.tangem.domain.tokens.model.analytics.TokenOnrampAnalyticsEvent
import com.tangem.feature.tokendetails.presentation.tokendetails.model.ExpressTransactionsClickIntents
import com.tangem.test.mock.MockAccounts
import com.tangem.utils.Provider
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TokenDetailsOnrampTransactionStateConverterTest {

    private val clickIntents: ExpressTransactionsClickIntents = mockk(relaxUnitFun = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    private val cryptoCurrency = MockCryptoCurrencyFactory().ethereum

    private val converter = TokenDetailsOnrampTransactionStateConverter(
        clickIntents = clickIntents,
        cryptoCurrency = cryptoCurrency,
        cryptoCurrencyStatusProvider = Provider<CryptoCurrencyStatus?> { null },
        appCurrencyProvider = Provider { AppCurrency.Default },
        analyticsEventHandler = analyticsEventHandler,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(clickIntents, analyticsEventHandler)
    }

    @Test
    fun `GIVEN onramp WHEN go to provider clicked in info THEN go to provider sent`() {
        // Arrange
        val onramp = converter.convert(createTransaction(status = OnrampStatus.Status.Sending))

        // Act
        onramp.info.onGoToProviderClick(EXTERNAL_URL)

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(TokenOnrampAnalyticsEvent.GoToProvider()) }
        verify(exactly = 1) { clickIntents.onGoToProviderClick(EXTERNAL_URL) }
    }

    @Test
    fun `GIVEN onramp with external url WHEN status link clicked THEN go to provider sent`() {
        // Arrange
        val onramp = converter.convert(createTransaction(status = OnrampStatus.Status.Sending))
        val link = onramp.info.status.link as ExpressLinkUM.Content

        // Act
        link.onClick()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(TokenOnrampAnalyticsEvent.GoToProvider()) }
        verify(exactly = 1) { clickIntents.onGoToProviderClick(EXTERNAL_URL) }
    }

    @Test
    fun `GIVEN verifying onramp WHEN verification notice button clicked THEN go to provider sent`() {
        // Arrange
        val onramp = converter.convert(createTransaction(status = OnrampStatus.Status.Verifying))
        val notification = onramp.info.notification as ExpressNotificationsUM.NeedVerification
        clearMocks(analyticsEventHandler)

        // Act
        requireNotNull(notification.onGoToProviderClick).invoke()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(TokenOnrampAnalyticsEvent.GoToProvider()) }
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
        verify(exactly = 1) { clickIntents.onGoToProviderClick(EXTERNAL_URL) }
    }

    @Test
    fun `GIVEN failed onramp WHEN failure notice button clicked THEN go to provider sent`() {
        // Arrange
        val onramp = converter.convert(createTransaction(status = OnrampStatus.Status.Failed))
        val notification = onramp.info.notification as ExpressNotificationsUM.FailedByProvider
        clearMocks(analyticsEventHandler)

        // Act
        requireNotNull(notification.onGoToProviderClick).invoke()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(TokenOnrampAnalyticsEvent.GoToProvider()) }
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
        verify(exactly = 1) { clickIntents.onGoToProviderClick(EXTERNAL_URL) }
    }

    @Test
    fun `GIVEN verifying onramp WHEN convert THEN notice KYC sent`() {
        // Act
        converter.convert(createTransaction(status = OnrampStatus.Status.Verifying))

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                TokenOnrampAnalyticsEvent.NoticeKYC(tokenSymbol = cryptoCurrency.symbol, provider = PROVIDER_NAME),
            )
        }
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
    }

    @ParameterizedTest
    @EnumSource(value = OnrampStatus.Status::class, names = ["Verifying"], mode = EnumSource.Mode.EXCLUDE)
    fun `GIVEN not verifying onramp WHEN convert THEN notice KYC not sent`(status: OnrampStatus.Status) {
        // Act
        converter.convert(createTransaction(status = status))

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(ofType<TokenOnrampAnalyticsEvent.NoticeKYC>()) }
    }

    private fun createTransaction(status: OnrampStatus.Status) = OnrampTransaction(
        txId = "onramp_tx",
        userWalletId = MockAccounts.userWalletId,
        fromAmount = BigDecimal("100"),
        fromCurrency = OnrampCurrency(name = "US Dollar", code = "USD", image = null, precision = 2, unit = "$"),
        toAmount = BigDecimal("0.05"),
        toCurrencyId = cryptoCurrency.id.value,
        status = status,
        externalTxUrl = EXTERNAL_URL,
        externalTxId = "external_id",
        timestamp = TIMESTAMP,
        providerName = PROVIDER_NAME,
        providerImageUrl = "",
        providerType = "onramp",
        redirectUrl = "",
        paymentMethod = "card",
        residency = "US",
    )

    private companion object {
        const val PROVIDER_NAME = "Mercuryo"
        const val EXTERNAL_URL = "https://provider.example/onramp/1"
        const val TIMESTAMP = 1_700_000_000_000L
    }
}