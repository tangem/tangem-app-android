package com.tangem.features.earn.lending.impl.analytics

import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.features.earn.lending.impl.provider.LendingTestTransactions.ethFee
import com.tangem.features.earn.lending.impl.session.LendingPlan
import com.tangem.features.earn.lending.impl.session.LendingPlannedOperation
import com.tangem.features.earn.product.api.analytics.EarnTxAnalytics
import com.tangem.features.earn.product.api.analytics.EarnTxAnalyticsEvent
import com.tangem.features.earn.product.api.session.Deposit
import com.tangem.features.earn.product.api.session.Withdraw
import com.tangem.features.earn.product.api.session.WithdrawMode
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
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.math.BigInteger

internal class LendingAnalyticsSenderTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val eth = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)

    private val sender = LendingAnalyticsSender(analyticsEventHandler = analyticsEventHandler)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnSent {

        @Test
        fun `GIVEN sent plan WHEN onSent THEN sends signed, submitted and transaction sent`() {
            // Act
            sender.onSent(plan = depositPlan(), tx = DEPOSIT_TX, currency = eth)

            // Assert
            verifyOrder {
                analyticsEventHandler.send(EarnTxAnalyticsEvent.TransactionSigned("ETH Lending", DEPOSIT_TX))
                analyticsEventHandler.send(EarnTxAnalyticsEvent.TransactionSubmitted("ETH Lending", DEPOSIT_TX))
                analyticsEventHandler.send(expectedTransactionSent())
            }
            verify(exactly = 3) { analyticsEventHandler.send(any()) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN fee picked in the selector WHEN onSent THEN transaction sent reports its fee type`(
            model: FeeTypeModel,
        ) {
            // Act
            sender.onSent(plan = depositPlan(feeType = model.feeType), tx = DEPOSIT_TX, currency = eth)

            // Assert
            val sent = mutableListOf<AnalyticsEvent>()
            verify { analyticsEventHandler.send(capture(sent)) }
            val transactionSent = sent.filterIsInstance<Basic.TransactionSent>().single()
            assertThat(transactionSent.params["Fee Type"]).isEqualTo(model.expected)
        }

        @ParameterizedTest
        @MethodSource("provideFeeCurrencies")
        fun `GIVEN withdrawal fee paid in the coin or through Smart Gas WHEN onSent THEN transaction sent names it`(
            model: FeeCurrencyModel,
        ) {
            // Act
            sender.onSent(plan = model.plan, tx = DEPOSIT_TX, currency = eth)

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(model.expected) }
        }

        private fun provideFeeCurrencies() = listOf(
            FeeCurrencyModel(name = "coin", plan = withdrawPlan(), expected = expectedTransactionSent()),
            FeeCurrencyModel(
                name = "Smart Gas",
                plan = withdrawPlan().copy(
                    fee = Fee.Common(Amount(currencySymbol = "USDC", value = BigDecimal("1.5"), decimals = 6)),
                    gaslessFee = TransactionFeeExtended(
                        transactionFee = TransactionFee.Single(
                            normal = Fee.Common(Amount(currencySymbol = "USDC", value = BigDecimal("1.5"), decimals = 6)),
                        ),
                        feeTokenId = MockCryptoCurrencyFactory().createToken(Blockchain.Ethereum).id,
                        gaslessProtocolData = GaslessProtocolData.Evm,
                    ),
                ),
                expected = Basic.TransactionSent(
                    sentFrom = AnalyticsParam.TxSentFrom.Earning(
                        blockchain = "Ethereum",
                        token = "ETH",
                        feeType = AnalyticsParam.FeeType.Normal,
                        feeToken = "USDC",
                        feeAssetType = AnalyticsParam.FeeAssetType.Token,
                    ),
                    memoType = Basic.TransactionSent.MemoType.Null,
                    isCustomToken = false,
                    isCustomFeeToken = false,
                ),
            ),
        )

        private fun provideTestModels() = listOf(
            FeeTypeModel(feeType = AnalyticsParam.FeeType.Fixed, expected = "Fixed"),
            FeeTypeModel(feeType = AnalyticsParam.FeeType.Min, expected = "Min"),
            FeeTypeModel(feeType = AnalyticsParam.FeeType.Normal, expected = "Normal"),
            FeeTypeModel(feeType = AnalyticsParam.FeeType.Max, expected = "Max"),
            FeeTypeModel(feeType = AnalyticsParam.FeeType.Custom, expected = "Custom"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnSendFailed {

        @Test
        fun `GIVEN send error WHEN onSendFailed THEN sends transaction failed with its error code`() {
            // Arrange
            val error = SendTransactionError.NetworkError(message = "rejected", code = "500")

            // Act
            sender.onSendFailed(tx = DEPOSIT_TX, error = error)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionFailed("ETH Lending", DEPOSIT_TX, errorCode = "NetworkError: 500"),
                )
            }
        }

        @Test
        fun `GIVEN user cancelled on the card WHEN onSendFailed THEN sends Sign Cancelled only`() {
            // Act
            sender.onSendFailed(tx = DEPOSIT_TX, error = SendTransactionError.UserCancelledError)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(EarnTxAnalyticsEvent.SignCancelled("ETH Lending", DEPOSIT_TX))
            }
            verify(exactly = 1) { analyticsEventHandler.send(any()) }
        }
    }

    data class FeeTypeModel(val feeType: AnalyticsParam.FeeType, val expected: String)

    data class FeeCurrencyModel(val name: String, val plan: LendingPlan, val expected: Basic.TransactionSent) {
        override fun toString(): String = name
    }

    private fun expectedTransactionSent() = Basic.TransactionSent(
        sentFrom = AnalyticsParam.TxSentFrom.Earning(
            blockchain = "Ethereum",
            token = "ETH",
            feeType = AnalyticsParam.FeeType.Normal,
            feeToken = "ETH",
            feeAssetType = AnalyticsParam.FeeAssetType.Coin,
        ),
        memoType = Basic.TransactionSent.MemoType.Null,
        isCustomToken = false,
        isCustomFeeToken = false,
    )

    private fun depositPlan(
        amount: BigDecimal = BigDecimal.ONE,
        feeType: AnalyticsParam.FeeType = AnalyticsParam.FeeType.Normal,
    ) = LendingPlan(
        fee = ethFee(BigInteger.ONE),
        feeType = feeType,
        expectedAmount = amount,
        rows = emptyList(),
        withdrawMode = null,
        action = Deposit(),
        operation = LendingPlannedOperation.Deposit,
        amount = amount,
        txs = emptyList(),
        planKey = "plan",
        isWithUpgrade = false,
    )

    private fun withdrawPlan() = LendingPlan(
        fee = ethFee(BigInteger.ONE),
        feeType = AnalyticsParam.FeeType.Normal,
        expectedAmount = BigDecimal.ONE,
        rows = emptyList(),
        withdrawMode = WithdrawMode.Instant,
        action = Withdraw(),
        operation = LendingPlannedOperation.Withdraw(isEntire = false),
        amount = BigDecimal.ONE,
        txs = emptyList(),
        planKey = "plan",
        isWithUpgrade = false,
    )

    private companion object {
        val DEPOSIT_TX = EarnTxAnalytics(
            params = mapOf("Transaction Type" to "Deposit", "With Upgrade" to "true"),
            confirmedParams = mapOf("Amount Bucket" to "250-1K"),
        )
    }
}