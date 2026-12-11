package com.tangem.features.earn.product.api.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class EarnTxAnalyticsEventTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TxAnalytics {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN operation WHEN earnTxAnalytics THEN params match the spec`(model: TxAnalyticsModel) {
            // Act
            val actual = earnTxAnalytics(model.operation, model.amountBucket, model.params)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            TxAnalyticsModel(
                name = "deposit with amount bucket",
                operation = EarnTxOperation.Deposit,
                amountBucket = "250-1K",
                expected = EarnTxAnalytics(
                    params = mapOf("Transaction Type" to "Deposit"),
                    confirmedParams = mapOf("Amount Bucket" to "250-1K"),
                ),
            ),
            TxAnalyticsModel(
                name = "entire withdrawal without amount bucket",
                operation = EarnTxOperation.Withdraw(isEntire = true),
                amountBucket = null,
                expected = EarnTxAnalytics(
                    params = mapOf("Transaction Type" to "Withdraw"),
                    confirmedParams = mapOf("Withdraw Type" to "Full"),
                ),
            ),
            TxAnalyticsModel(
                name = "partial withdrawal with product params",
                operation = EarnTxOperation.Withdraw(isEntire = false),
                amountBucket = "<50",
                params = mapOf("With Upgrade" to "true"),
                expected = EarnTxAnalytics(
                    params = mapOf("Transaction Type" to "Withdraw", "With Upgrade" to "true"),
                    confirmedParams = mapOf("Amount Bucket" to "<50", "Withdraw Type" to "Partial"),
                ),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Events {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN session event WHEN created THEN id and params match the spec`(model: EventModel) {
            // Assert
            assertThat(model.event.id).isEqualTo(model.expectedId)
            assertThat(model.event.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = listOf(
            EventModel(
                name = "signed with amount bucket",
                event = EarnTxAnalyticsEvent.TransactionSigned(category = "Vault", tx = DEPOSIT_TX),
                expectedId = "[Vault] Transaction Signed",
                expectedParams = mapOf("Transaction Type" to "Deposit", "Amount Bucket" to "1K-5K"),
            ),
            EventModel(
                name = "signed without amount bucket",
                event = EarnTxAnalyticsEvent.TransactionSigned(category = "ETH Lending", tx = FULL_WITHDRAW_TX),
                expectedId = "[ETH Lending] Transaction Signed",
                expectedParams = mapOf("Transaction Type" to "Withdraw"),
            ),
            EventModel(
                name = "submitted",
                event = EarnTxAnalyticsEvent.TransactionSubmitted(category = "Vault", tx = DEPOSIT_TX),
                expectedId = "[Vault] Transaction Submitted",
                expectedParams = mapOf("Transaction Type" to "Deposit"),
            ),
            EventModel(
                name = "failed",
                event = EarnTxAnalyticsEvent.TransactionFailed(category = "Vault", tx = DEPOSIT_TX, errorCode = "E1"),
                expectedId = "[Vault] Error - Transaction Failed",
                expectedParams = mapOf("Transaction Type" to "Deposit", "Error Code" to "E1"),
            ),
            EventModel(
                name = "sign cancelled",
                event = EarnTxAnalyticsEvent.SignCancelled(category = "Vault", tx = DEPOSIT_TX),
                expectedId = "[Vault] Error - Sign Cancelled",
                expectedParams = mapOf("Transaction Type" to "Deposit"),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Send {

        @Test
        fun `GIVEN sent transaction WHEN sendTxSent THEN Signed and Submitted go out with the offer params`() {
            // Act
            analyticsEventHandler.sendTxSent(VAULT_ANALYTICS, DEPOSIT_TX)

            // Assert
            verifyOrder {
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionSigned("Vault", DEPOSIT_TX).withOfferParams(VAULT_ANALYTICS),
                )
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionSubmitted("Vault", DEPOSIT_TX).withOfferParams(VAULT_ANALYTICS),
                )
            }
            verify(exactly = 2) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN signed transaction WHEN sendTxSigned THEN only Signed goes out with the offer params`() {
            // Act
            analyticsEventHandler.sendTxSigned(VAULT_ANALYTICS, DEPOSIT_TX)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionSigned("Vault", DEPOSIT_TX).withOfferParams(VAULT_ANALYTICS),
                )
            }
            verify(exactly = 1) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN submitted transaction WHEN sendTxSubmitted THEN only Submitted goes out with the offer params`() {
            // Act
            analyticsEventHandler.sendTxSubmitted(VAULT_ANALYTICS, DEPOSIT_TX)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionSubmitted("Vault", DEPOSIT_TX).withOfferParams(VAULT_ANALYTICS),
                )
            }
            verify(exactly = 1) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN transaction without params WHEN sent, signed, submitted or failed THEN nothing goes out`() {
            // Act
            analyticsEventHandler.sendTxSent(VAULT_ANALYTICS, EarnTxAnalytics())
            analyticsEventHandler.sendTxSigned(VAULT_ANALYTICS, EarnTxAnalytics())
            analyticsEventHandler.sendTxSubmitted(VAULT_ANALYTICS, EarnTxAnalytics())
            analyticsEventHandler.sendTxSendFailed(
                analytics = VAULT_ANALYTICS,
                tx = EarnTxAnalytics(),
                error = SendTransactionError.UnknownError(),
            )

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN send error WHEN sendTxSendFailed THEN Transaction Failed with its error code`() {
            // Arrange
            val error = SendTransactionError.NetworkError(message = "rejected", code = "500")

            // Act
            analyticsEventHandler.sendTxSendFailed(VAULT_ANALYTICS, DEPOSIT_TX, error)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionFailed("Vault", DEPOSIT_TX, "NetworkError: 500")
                        .withOfferParams(VAULT_ANALYTICS),
                )
            }
            verify(exactly = 1) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN user cancelled WHEN sendTxSendFailed THEN only Sign Cancelled goes out`() {
            // Act
            analyticsEventHandler.sendTxSendFailed(VAULT_ANALYTICS, DEPOSIT_TX, SendTransactionError.UserCancelledError)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.SignCancelled("Vault", DEPOSIT_TX).withOfferParams(VAULT_ANALYTICS),
                )
            }
            verify(exactly = 1) { analyticsEventHandler.send(any()) }
        }
    }

    data class TxAnalyticsModel(
        val name: String,
        val operation: EarnTxOperation,
        val amountBucket: String?,
        val params: Map<String, String> = emptyMap(),
        val expected: EarnTxAnalytics,
    ) {
        override fun toString(): String = name
    }

    data class EventModel(
        val name: String,
        val event: AnalyticsEvent,
        val expectedId: String,
        val expectedParams: Map<String, String>,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val VAULT_ANALYTICS = EarnProductAnalytics(
            category = "Vault",
            product = "Vault",
            params = mapOf("Vault" to "gteth", "Network" to "ethereum"),
        )
        val DEPOSIT_TX = EarnTxAnalytics(
            params = mapOf("Transaction Type" to "Deposit"),
            confirmedParams = mapOf("Amount Bucket" to "1K-5K"),
        )
        val FULL_WITHDRAW_TX = EarnTxAnalytics(
            params = mapOf("Transaction Type" to "Withdraw"),
            confirmedParams = mapOf("Withdraw Type" to "Full"),
        )
    }
}