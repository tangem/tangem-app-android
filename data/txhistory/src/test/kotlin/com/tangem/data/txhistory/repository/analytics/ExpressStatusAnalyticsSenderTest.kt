package com.tangem.data.txhistory.repository.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.datasource.local.converter.toEntity
import com.tangem.domain.express.models.ExpressExchangeStatus
import com.tangem.domain.express.models.ExpressOnrampStatus
import com.tangem.domain.tokens.model.analytics.ExpressAnalyticsStatus
import com.tangem.domain.tokens.model.analytics.TokenExchangeAnalyticsEvent
import com.tangem.domain.tokens.model.analytics.TokenOnrampAnalyticsEvent
import com.tangem.grow.datasource.express.models.response.ExchangeItemResponse
import com.tangem.grow.datasource.onramp.models.response.OnrampItemResponse
import com.tangem.store.datasource.txhistory.db.dao.ExpressHistoryDao
import com.tangem.store.datasource.txhistory.db.dao.TokenInfoDao
import com.tangem.store.datasource.txhistory.db.entity.express.ExpressExchangeEntity
import com.tangem.store.datasource.txhistory.db.entity.express.ExpressOnrampEntity
import com.tangem.store.datasource.txhistory.db.entity.express.ExpressProviderEntity
import com.tangem.store.datasource.txhistory.db.entity.express.TokenInfoEntity
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class ExpressStatusAnalyticsSenderTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val expressHistoryDao: ExpressHistoryDao = mockk()
    private val tokenInfoDao: TokenInfoDao = mockk()

    private val sender = ExpressStatusAnalyticsSender(
        analyticsEventHandler = analyticsEventHandler,
        expressHistoryDao = expressHistoryDao,
        tokenInfoDao = tokenInfoDao,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler, expressHistoryDao, tokenInfoDao)
        every { expressHistoryDao.getProvidersById() } returns flowOf(
            mapOf(
                ONRAMP_PROVIDER_ID to createProvider(id = ONRAMP_PROVIDER_ID, name = "Mercuryo"),
                EXCHANGE_PROVIDER_ID to createProvider(id = EXCHANGE_PROVIDER_ID, name = "ChangeNOW"),
            ),
        )
        coEvery { tokenInfoDao.getCached(any(), any(), any()) } returns listOf(
            TokenInfoEntity(
                networkId = "ethereum",
                contractAddress = "0xdac17f958d2ee523a2206206994597c13d831ec7",
                coinId = "tether",
                name = "Tether",
                symbol = "USDT",
                decimals = 6,
                updatedAt = 0,
            ),
        )
    }

    @Nested
    inner class SendOnrampStatusChanges {

        @Test
        fun `GIVEN a stored coin onramp WHEN its status changes THEN the onramp status is sent`() = runTest {
            // Arrange
            val onramp = createOnramp(status = "finished")

            // Act
            sender.sendOnrampStatusChanges(
                previousStatuses = mapOf(ONRAMP_TX_ID to "sending"),
                onramps = listOf(onramp),
                isNewDealReported = false,
            )

            // Assert
            val expected = TokenOnrampAnalyticsEvent.OnrampStatusChanged(
                tokenSymbol = "BTC",
                status = ExpressAnalyticsStatus.Done,
                provider = "Mercuryo",
                fiatCurrency = "USD",
            )
            verify(exactly = 1) { analyticsEventHandler.send(expected) }
        }

        @Test
        fun `GIVEN a stored token onramp WHEN its status changes THEN the cached token symbol is sent`() = runTest {
            // Arrange
            val onramp = createOnramp(
                status = "verifying",
                toNetwork = "ethereum",
                toContract = "0xdAC17F958D2ee523a2206206994597C13D831ec7",
            )

            // Act
            sender.sendOnrampStatusChanges(
                previousStatuses = mapOf(ONRAMP_TX_ID to "paid"),
                onramps = listOf(onramp),
                isNewDealReported = false,
            )

            // Assert
            val expected = TokenOnrampAnalyticsEvent.OnrampStatusChanged(
                tokenSymbol = "USDT",
                status = ExpressAnalyticsStatus.KYC,
                provider = "Mercuryo",
                fiatCurrency = "USD",
            )
            verify(exactly = 1) { analyticsEventHandler.send(expected) }
        }

        @Test
        fun `GIVEN a raw change inside one bucket WHEN sendOnrampStatusChanges THEN it is still sent`() = runTest {
            // Arrange
            val onramp = createOnramp(status = "sending")

            // Act
            sender.sendOnrampStatusChanges(
                previousStatuses = mapOf(ONRAMP_TX_ID to "paid"),
                onramps = listOf(onramp),
                isNewDealReported = false,
            )

            // Assert
            val expected = TokenOnrampAnalyticsEvent.OnrampStatusChanged(
                tokenSymbol = "BTC",
                status = ExpressAnalyticsStatus.InProgress,
                provider = "Mercuryo",
                fiatCurrency = "USD",
            )
            verify(exactly = 1) { analyticsEventHandler.send(expected) }
        }

        @Test
        fun `GIVEN the same stored status WHEN sendOnrampStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendOnrampStatusChanges(
                previousStatuses = mapOf(ONRAMP_TX_ID to "finished"),
                onramps = listOf(createOnramp(status = "finished")),
                isNewDealReported = false,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN no stored row from a history page WHEN sendOnrampStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendOnrampStatusChanges(
                previousStatuses = emptyMap(),
                onramps = listOf(createOnramp()),
                isNewDealReported = false,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN a new deal read by id WHEN sendOnrampStatusChanges THEN its first status is sent`() = runTest {
            // Act
            sender.sendOnrampStatusChanges(
                previousStatuses = emptyMap(),
                onramps = listOf(createOnramp(status = "waiting-for-payment")),
                isNewDealReported = true,
            )

            // Assert
            val expected = TokenOnrampAnalyticsEvent.OnrampStatusChanged(
                tokenSymbol = "BTC",
                status = ExpressAnalyticsStatus.InProgress,
                provider = "Mercuryo",
                fiatCurrency = "USD",
            )
            verify(exactly = 1) { analyticsEventHandler.send(expected) }
        }

        @Test
        fun `GIVEN a new deal read by id still created WHEN sendOnrampStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendOnrampStatusChanges(
                previousStatuses = emptyMap(),
                onramps = listOf(createOnramp(status = "created")),
                isNewDealReported = true,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN an unknown new status WHEN sendOnrampStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendOnrampStatusChanges(
                previousStatuses = mapOf(ONRAMP_TX_ID to "sending"),
                onramps = listOf(createOnramp(status = "brand-new-status")),
                isNewDealReported = false,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN an unknown provider WHEN sendOnrampStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendOnrampStatusChanges(
                previousStatuses = mapOf(ONRAMP_TX_ID to "sending"),
                onramps = listOf(createOnramp(status = "finished", providerId = "unknown-provider")),
                isNewDealReported = false,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN a token missing from the cache WHEN sendOnrampStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendOnrampStatusChanges(
                previousStatuses = mapOf(ONRAMP_TX_ID to "sending"),
                onramps = listOf(createOnramp(status = "finished", toNetwork = "ethereum", toContract = "0xunknown")),
                isNewDealReported = false,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN the providers read fails WHEN sendOnrampStatusChanges THEN the failure does not escape`() = runTest {
            // Arrange
            every { expressHistoryDao.getProvidersById() } throws IllegalStateException("db closed")

            // Act
            val thrown = runCatching {
                sender.sendOnrampStatusChanges(
                    previousStatuses = mapOf(ONRAMP_TX_ID to "sending"),
                    onramps = listOf(createOnramp(status = "finished")),
                    isNewDealReported = false,
                )
            }.exceptionOrNull()

            // Assert
            assertThat(thrown).isNull()
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }
    }

    @Nested
    inner class SendExchangeStatusChanges {

        @Test
        fun `GIVEN a stored swap WHEN its bucket changes THEN the swap status is sent with the from-leg symbol`() =
            runTest {
                // Arrange
                val exchange = createExchange(status = "finished")

                // Act
                sender.sendExchangeStatusChanges(
                    previousStatuses = mapOf(EXCHANGE_TX_ID to "exchanging"),
                    exchanges = listOf(exchange),
                    isNewDealReported = false,
                )

                // Assert
                val expected = TokenExchangeAnalyticsEvent.CexTxStatusChanged(
                    token = "ETH",
                    status = ExpressAnalyticsStatus.Done,
                    provider = "ChangeNOW",
                )
                verify(exactly = 1) { analyticsEventHandler.send(expected) }
            }

        @Test
        fun `GIVEN a raw change inside one bucket WHEN sendExchangeStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendExchangeStatusChanges(
                previousStatuses = mapOf(EXCHANGE_TX_ID to "confirming"),
                exchanges = listOf(createExchange(status = "exchanging")),
                isNewDealReported = false,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN no stored row from a history page WHEN sendExchangeStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendExchangeStatusChanges(
                previousStatuses = emptyMap(),
                exchanges = listOf(createExchange()),
                isNewDealReported = false,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN a new deal read by id WHEN sendExchangeStatusChanges THEN its first status is sent`() = runTest {
            // Act
            sender.sendExchangeStatusChanges(
                previousStatuses = emptyMap(),
                exchanges = listOf(createExchange(status = "waiting")),
                isNewDealReported = true,
            )

            // Assert
            val expected = TokenExchangeAnalyticsEvent.CexTxStatusChanged(
                token = "ETH",
                status = ExpressAnalyticsStatus.InProgress,
                provider = "ChangeNOW",
            )
            verify(exactly = 1) { analyticsEventHandler.send(expected) }
        }

        @Test
        fun `GIVEN a swap turning paused WHEN sendExchangeStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendExchangeStatusChanges(
                previousStatuses = mapOf(EXCHANGE_TX_ID to "exchanging"),
                exchanges = listOf(createExchange(status = "paused")),
                isNewDealReported = false,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN a swap paid with a token WHEN its bucket changes THEN the cached token symbol is sent`() = runTest {
            // Act
            sender.sendExchangeStatusChanges(
                previousStatuses = mapOf(EXCHANGE_TX_ID to "exchanging"),
                exchanges = listOf(
                    createExchange(status = "failed", fromContract = "0xdAC17F958D2ee523a2206206994597C13D831ec7"),
                ),
                isNewDealReported = false,
            )

            // Assert
            val expected = TokenExchangeAnalyticsEvent.CexTxStatusChanged(
                token = "USDT",
                status = ExpressAnalyticsStatus.Fail,
                provider = "ChangeNOW",
            )
            verify(exactly = 1) { analyticsEventHandler.send(expected) }
        }

        @Test
        fun `GIVEN two swaps and only one changed WHEN sendExchangeStatusChanges THEN only the changed one is sent`() =
            runTest {
                // Act
                sender.sendExchangeStatusChanges(
                    previousStatuses = mapOf(EXCHANGE_TX_ID to "exchanging", OTHER_EXCHANGE_TX_ID to "finished"),
                    exchanges = listOf(
                        createExchange(status = "refunded"),
                        createExchange(status = "finished", txId = OTHER_EXCHANGE_TX_ID),
                    ),
                    isNewDealReported = false,
                )

                // Assert
                val expected = TokenExchangeAnalyticsEvent.CexTxStatusChanged(
                    token = "ETH",
                    status = ExpressAnalyticsStatus.Refunded,
                    provider = "ChangeNOW",
                )
                verify(exactly = 1) { analyticsEventHandler.send(any()) }
                verify(exactly = 1) { analyticsEventHandler.send(expected) }
            }

        @Test
        fun `GIVEN a new deal read by id still paused WHEN sendExchangeStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendExchangeStatusChanges(
                previousStatuses = emptyMap(),
                exchanges = listOf(createExchange(status = "paused")),
                isNewDealReported = true,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN an unknown provider WHEN sendExchangeStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendExchangeStatusChanges(
                previousStatuses = mapOf(EXCHANGE_TX_ID to "exchanging"),
                exchanges = listOf(createExchange(status = "finished", providerId = "unknown-provider")),
                isNewDealReported = false,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN a from token missing from the cache WHEN sendExchangeStatusChanges THEN nothing is sent`() = runTest {
            // Act
            sender.sendExchangeStatusChanges(
                previousStatuses = mapOf(EXCHANGE_TX_ID to "exchanging"),
                exchanges = listOf(createExchange(status = "finished", fromContract = "0xunknown")),
                isNewDealReported = false,
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN the providers read fails WHEN sendExchangeStatusChanges THEN the failure does not escape`() =
            runTest {
                // Arrange
                every { expressHistoryDao.getProvidersById() } throws IllegalStateException("db closed")

                // Act
                val thrown = runCatching {
                    sender.sendExchangeStatusChanges(
                        previousStatuses = mapOf(EXCHANGE_TX_ID to "exchanging"),
                        exchanges = listOf(createExchange(status = "finished")),
                        isNewDealReported = false,
                    )
                }.exceptionOrNull()

                // Assert
                assertThat(thrown).isNull()
                verify(exactly = 0) { analyticsEventHandler.send(any()) }
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnrampStatusMapping {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an onramp status WHEN toAnalyticsStatus THEN the spec value is returned`(model: OnrampMappingModel) {
            // Act
            val actual = model.status.toAnalyticsStatus()?.value

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            OnrampMappingModel(ExpressOnrampStatus.Created, "In Progress"),
            OnrampMappingModel(ExpressOnrampStatus.Expired, "Canceled"),
            OnrampMappingModel(ExpressOnrampStatus.WaitingForPayment, "In Progress"),
            OnrampMappingModel(ExpressOnrampStatus.PaymentProcessing, "In Progress"),
            OnrampMappingModel(ExpressOnrampStatus.Verifying, "KYC"),
            OnrampMappingModel(ExpressOnrampStatus.Failed, "Fail"),
            OnrampMappingModel(ExpressOnrampStatus.Paid, "In Progress"),
            OnrampMappingModel(ExpressOnrampStatus.Sending, "In Progress"),
            OnrampMappingModel(ExpressOnrampStatus.Finished, "Done"),
            OnrampMappingModel(ExpressOnrampStatus.Paused, "Canceled"),
            OnrampMappingModel(ExpressOnrampStatus.RefundInProgress, "In Progress"),
            OnrampMappingModel(ExpressOnrampStatus.Refunded, "Refunded"),
            OnrampMappingModel(ExpressOnrampStatus.Unknown, null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ExchangeStatusMapping {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a swap status WHEN toAnalyticsStatus THEN the spec value is returned`(model: ExchangeMappingModel) {
            // Act
            val actual = model.status.toAnalyticsStatus()?.value

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            ExchangeMappingModel(ExpressExchangeStatus.Preview, null),
            ExchangeMappingModel(ExpressExchangeStatus.Created, "In Progress"),
            ExchangeMappingModel(ExpressExchangeStatus.ExchangeTxSent, "In Progress"),
            ExchangeMappingModel(ExpressExchangeStatus.Waiting, "In Progress"),
            ExchangeMappingModel(ExpressExchangeStatus.WaitingTxHash, "Waiting tx hash"),
            ExchangeMappingModel(ExpressExchangeStatus.Confirming, "In Progress"),
            ExchangeMappingModel(ExpressExchangeStatus.Exchanging, "In Progress"),
            ExchangeMappingModel(ExpressExchangeStatus.Sending, "In Progress"),
            ExchangeMappingModel(ExpressExchangeStatus.Finished, "Done"),
            ExchangeMappingModel(ExpressExchangeStatus.Failed, "Fail"),
            ExchangeMappingModel(ExpressExchangeStatus.TxFailed, "Fail tx"),
            ExchangeMappingModel(ExpressExchangeStatus.Refunded, "Refunded"),
            ExchangeMappingModel(ExpressExchangeStatus.Verifying, "KYC"),
            ExchangeMappingModel(ExpressExchangeStatus.Expired, "Canceled"),
            ExchangeMappingModel(ExpressExchangeStatus.Paused, null),
            ExchangeMappingModel(ExpressExchangeStatus.Unknown, "Unknown"),
        )
    }

    data class OnrampMappingModel(val status: ExpressOnrampStatus, val expected: String?)

    data class ExchangeMappingModel(val status: ExpressExchangeStatus, val expected: String?)

    private fun createOnramp(
        status: String = "finished",
        providerId: String = ONRAMP_PROVIDER_ID,
        toNetwork: String = "bitcoin",
        toContract: String = "0",
    ): ExpressOnrampEntity = OnrampItemResponse(
        txId = ONRAMP_TX_ID,
        providerId = providerId,
        payoutAddress = "bc1payout",
        status = status,
        failReason = null,
        externalTxId = null,
        externalTxUrl = null,
        payoutHash = null,
        createdAt = "2026-06-01T00:00:00Z",
        updatedAt = "2026-06-01T00:00:00Z",
        fromCurrencyCode = "USD",
        fromAmount = "10000",
        fromPrecision = 2,
        toContractAddress = toContract,
        toNetwork = toNetwork,
        toDecimals = 8,
        toAmount = null,
        toActualAmount = null,
        paymentMethod = "card",
        countryCode = "US",
    ).toEntity()

    private fun createExchange(
        status: String = "finished",
        txId: String = EXCHANGE_TX_ID,
        providerId: String = EXCHANGE_PROVIDER_ID,
        fromContract: String = "0",
    ): ExpressExchangeEntity = ExchangeItemResponse(
        txId = txId,
        providerId = providerId,
        fromAddress = "0xfrom",
        payinAddress = "0xpayin",
        payinExtraId = null,
        payoutAddress = "bc1payout",
        refundAddress = null,
        refundExtraId = null,
        rateType = "float",
        status = status,
        externalTxId = null,
        externalTxUrl = null,
        payinHash = null,
        payoutHash = null,
        refundNetwork = null,
        refundContractAddress = null,
        createdAt = "2026-06-01T00:00:00Z",
        updatedAt = "2026-06-01T00:00:00Z",
        payTill = null,
        averageDuration = null,
        fromContractAddress = fromContract,
        fromNetwork = "ethereum",
        fromDecimals = 18,
        fromAmount = "1000000000000000000",
        toContractAddress = "0",
        toNetwork = "bitcoin",
        toDecimals = 8,
        toAmount = "100000",
        toActualAmount = null,
    ).toEntity()!!

    private fun createProvider(id: String, name: String) = ExpressProviderEntity(
        id = id,
        name = name,
        type = "CEX",
        imageLarge = "large",
        imageSmall = "small",
        termsOfUse = null,
        privacyPolicy = null,
        isRecommended = false,
        slippage = null,
        isExchangeOnlyWithinSingleAddress = false,
        isExtraIdSupported = false,
        isCustomSlippageSupported = false,
    )

    private companion object {
        const val ONRAMP_TX_ID = "onramp-tx"
        const val EXCHANGE_TX_ID = "exchange-tx"
        const val OTHER_EXCHANGE_TX_ID = "other-exchange-tx"
        const val ONRAMP_PROVIDER_ID = "mercuryo"
        const val EXCHANGE_PROVIDER_ID = "changenow"
    }
}