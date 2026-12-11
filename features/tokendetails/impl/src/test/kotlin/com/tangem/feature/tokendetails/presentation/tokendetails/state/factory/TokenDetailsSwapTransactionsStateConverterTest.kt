package com.tangem.feature.tokendetails.presentation.tokendetails.state.factory

import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.tokens.model.analytics.TokenExchangeAnalyticsEvent
import com.tangem.feature.swap.domain.models.domain.ExchangeStatus
import com.tangem.feature.swap.domain.models.domain.ExchangeStatusModel
import com.tangem.feature.swap.domain.models.domain.SavedSwapTransactionListModel
import com.tangem.feature.swap.domain.models.domain.SavedSwapTransactionModel
import com.tangem.feature.tokendetails.presentation.tokendetails.model.ExpressTransactionsClickIntents
import com.tangem.feature.tokendetails.presentation.tokendetails.state.components.ExchangeStatusNotification
import com.tangem.feature.tokendetails.presentation.tokendetails.state.factory.express.MockExpressTransactionFactory.createExchange
import com.tangem.feature.tokendetails.presentation.tokendetails.state.factory.express.MockExpressTransactionFactory.createProvider
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.MockAccounts
import com.tangem.utils.Provider
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.joda.time.DateTime
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TokenDetailsSwapTransactionsStateConverterTest {

    private val clickIntents: ExpressTransactionsClickIntents = mockk(relaxUnitFun = true)
    private val analyticsEventsHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    private val currencyFactory = MockCryptoCurrencyFactory()
    private val cryptoCurrency = currencyFactory.ethereum

    private val converter = TokenDetailsSwapTransactionsStateConverter(
        clickIntents = clickIntents,
        cryptoCurrency = cryptoCurrency,
        analyticsEventsHandler = analyticsEventsHandler,
        appCurrencyProvider = Provider { AppCurrency.Default },
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(clickIntents, analyticsEventsHandler)
    }

    @Test
    fun `GIVEN saved swap WHEN go to provider clicked in status THEN go to provider status sent`() {
        // Arrange
        val exchange = converter.convert(
            savedTransactions = listOf(createSavedSwapTransactionList()),
            accountStatuses = emptyMap(),
        ).single()

        // Act
        exchange.info.onGoToProviderClick(EXTERNAL_URL)

        // Assert
        verify(exactly = 1) {
            analyticsEventsHandler.send(TokenExchangeAnalyticsEvent.GoToProviderStatus(cryptoCurrency.symbol))
        }
        verify(exactly = 1) { clickIntents.onGoToProviderClick(EXTERNAL_URL) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN status with provider notification WHEN notification button clicked THEN go to provider event sent`(
        model: NotificationClickModel,
    ) {
        // Arrange
        val notification = converter.updateTxStatus(
            tx = createExchange(activeStatus = ExchangeStatus.New),
            statusModel = model.statusModel,
        ).notification as ExchangeStatusNotification.CommonNotification

        // Act
        requireNotNull(notification.messageUM.secondaryButton).onClick()

        // Assert
        verify(exactly = 1) { analyticsEventsHandler.send(model.expected) }
        verify(exactly = 1) { analyticsEventsHandler.send(any()) }
        verify(exactly = 1) { clickIntents.onGoToProviderClick(EXTERNAL_URL) }
    }

    @Test
    fun `GIVEN status without notification WHEN updateTxStatus THEN nothing sent`() {
        // Act
        val actual = converter.updateTxStatus(
            tx = createExchange(activeStatus = ExchangeStatus.New),
            statusModel = createStatusModel(status = ExchangeStatus.Exchanging),
        )

        // Assert
        assertThat(actual.notification).isNull()
        verify(exactly = 0) { analyticsEventsHandler.send(any()) }
    }

    private fun provideTestModels() = listOf(
        NotificationClickModel(
            statusModel = createStatusModel(status = ExchangeStatus.Failed),
            expected = TokenExchangeAnalyticsEvent.GoToProviderFail(cryptoCurrency.symbol),
        ),
        NotificationClickModel(
            statusModel = createStatusModel(status = ExchangeStatus.TxFailed),
            expected = TokenExchangeAnalyticsEvent.GoToProviderFail(cryptoCurrency.symbol),
        ),
        NotificationClickModel(
            statusModel = createStatusModel(status = ExchangeStatus.Verifying),
            expected = TokenExchangeAnalyticsEvent.GoToProviderKYC(cryptoCurrency.symbol),
        ),
        NotificationClickModel(
            statusModel = createStatusModel(
                status = ExchangeStatus.Exchanging,
                createdAt = DateTime.now().minusHours(1),
            ),
            expected = TokenExchangeAnalyticsEvent.GoToProviderLongTime(cryptoCurrency.symbol),
        ),
    )

    private fun createStatusModel(status: ExchangeStatus, createdAt: DateTime? = null) = ExchangeStatusModel(
        providerId = "changenow",
        status = status,
        txId = TX_ID,
        txExternalUrl = EXTERNAL_URL,
        createdAt = createdAt,
    )

    private fun createSavedSwapTransactionList() = SavedSwapTransactionListModel(
        fromUserWalletId = MockAccounts.userWalletId.stringValue,
        toUserWalletId = MockAccounts.userWalletId.stringValue,
        fromCryptoCurrencyId = cryptoCurrency.id.value,
        toCryptoCurrencyId = currencyFactory.bitcoin.id.value,
        fromCryptoCurrency = cryptoCurrency,
        toCryptoCurrency = currencyFactory.bitcoin,
        fromAccount = null,
        toAccount = null,
        transactions = listOf(
            SavedSwapTransactionModel(
                txId = TX_ID,
                timestamp = TIMESTAMP,
                fromCryptoAmount = BigDecimal.ONE,
                toCryptoAmount = BigDecimal("0.05"),
                provider = createProvider(),
                status = createStatusModel(status = ExchangeStatus.Exchanging),
            ),
        ),
    )

    internal data class NotificationClickModel(
        val statusModel: ExchangeStatusModel,
        val expected: AnalyticsEvent,
    )

    private companion object {
        const val TX_ID = "tx_id"
        const val EXTERNAL_URL = "https://provider.example/tx/1"
        const val TIMESTAMP = 1_700_000_000_000L
    }
}