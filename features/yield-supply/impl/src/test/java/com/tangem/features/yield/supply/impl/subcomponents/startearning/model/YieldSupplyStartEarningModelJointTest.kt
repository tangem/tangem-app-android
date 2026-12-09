package com.tangem.features.yield.supply.impl.subcomponents.startearning.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.cosign.CosignRequestBannerUM
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.features.yield.supply.impl.common.entity.YieldSupplyFeeUM
import com.tangem.features.yield.supply.impl.common.joint.YieldSupplyJointFee
import com.tangem.features.yield.supply.impl.common.joint.YieldSupplyJointOperations
import com.tangem.features.yield.supply.impl.common.joint.YieldSupplyJointSwitch
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.BigInteger

@OptIn(ExperimentalCoroutinesApi::class)
internal class YieldSupplyStartEarningModelJointTest : YieldSupplyStartEarningModelTestBase() {

    private val coinStatus = statusOf(coin)
    private val banner: CosignRequestBannerUM = mockk()

    @BeforeEach
    fun jointSetUp() {
        every { jointRequestDelegate.isRequired(token) } returns true
        every { jointRequestDelegate.banner(userWalletId, token, YieldSupplyJointSwitch.Enable) } returns flowOf(banner)
        stubJointFee(fee = jointFee(feeCurrencyStatus = coinStatus))
    }

    @Test
    fun `GIVEN a joint account token WHEN model created THEN the fee of the request is shown`() =
        runTest {
            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            val content = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
            assertThat(content.feeCurrency).isEqualTo(coin)
            assertThat(content.gaslessFee).isNull()
            assertThat(content.transactionDataList).isEmpty()
            assertThat(model.feeCryptoCurrencyStatusFlow.value).isEqualTo(coinStatus)
            assertThat(model.jointBanner.value).isEqualTo(banner)
            coVerify(exactly = 0) { startEarningUseCase(any(), any(), any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the request is priced in a token WHEN model created THEN the sheet keeps it as the fee to pay with`() =
        runTest {
            // Arrange
            val tokenFee = jointFee(feeCurrencyStatus = cryptoCurrencyStatus)
            stubJointFee(fee = tokenFee)

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            val content = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
            assertThat(content.feeCurrency).isEqualTo(token)
            assertThat(content.gaslessFee).isEqualTo(tokenFee.extended)
            model.onDestroy()
        }

    @Test
    fun `GIVEN the fee of the request is not estimated WHEN model created THEN an error the notifications explain`() =
        runTest {
            // Arrange
            stubJointFee(fee = null)

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.yieldSupplyFeeUM).isEqualTo(YieldSupplyFeeUM.Error)
            coVerify(exactly = 1) {
                jointRequestDelegate.notifyAboutFee(fee = GetFeeError.UnknownError.left(), isProcessorFeeHigh = false)
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a joint account token WHEN the button is tapped THEN a request is created`() = runTest {
        // Arrange
        val fee = slot<YieldSupplyJointFee>()
        val onCreated = slot<() -> Unit>()
        val onNotCreated = slot<() -> Unit>()
        every {
            jointRequestDelegate.create(
                scope = any(),
                userWallet = userWallet,
                switch = YieldSupplyJointSwitch.Enable,
                tokenStatus = cryptoCurrencyStatus,
                fee = capture(fee),
                onCreated = capture(onCreated),
                onNotCreated = capture(onNotCreated),
                onStateMoved = any(),
            )
        } returns Unit
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onClick()
        advanceUntilIdle()
        val isSendingAfterTap = model.uiState.value.isTransactionSending
        onNotCreated.captured()
        val isSendingAfterFailure = model.uiState.value.isTransactionSending
        onCreated.captured()

        // Assert
        assertThat(fee.captured.maxNetworkFee).isEqualTo(MAX_NETWORK_FEE)
        assertThat(fee.captured.feeCurrencyStatus).isEqualTo(coinStatus)
        assertThat(isSendingAfterTap).isTrue()
        assertThat(isSendingAfterFailure).isFalse()
        verify(exactly = 1) { callback.onTransactionSent() }
        verify(exactly = 1) {
            analytics.send(YieldSupplyAnalytics.ButtonStartEarning(token = "TTK", blockchain = "Ethereum"))
        }
        coVerify(exactly = 0) {
            sendTransactionUseCase(txsData = any(), userWallet = any(), network = any(), sendMode = any())
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the request is priced in a token WHEN model created THEN the notifications are told once it pays`() =
        runTest {
            // Arrange
            val tokenFee = jointFee(feeCurrencyStatus = cryptoCurrencyStatus)
            stubJointFee(fee = tokenFee)
            lateinit var model: YieldSupplyStartEarningModel
            var feeCurrencyWhenNotified: CryptoCurrencyStatus? = null
            coEvery { jointRequestDelegate.notifyAboutFee(fee = any(), isProcessorFeeHigh = any()) } answers {
                feeCurrencyWhenNotified = model.feeCryptoCurrencyStatusFlow.value
            }

            // Act
            model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(feeCurrencyWhenNotified).isEqualTo(cryptoCurrencyStatus)
            coVerify(exactly = 1) {
                jointRequestDelegate.notifyAboutFee(fee = tokenFee.right(), isProcessorFeeHigh = any())
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the request no longer fits the Yield Mode state WHEN it is reported THEN the fee is loaded again as rebuilt`() =
        runTest {
            // Arrange
            val rebuiltLoads = mutableListOf<Boolean>()
            val onNotCreated = slot<() -> Unit>()
            val onStateMoved = slot<() -> Unit>()
            coEvery {
                jointRequestDelegate.loadFee(
                    userWalletId = userWalletId,
                    switch = YieldSupplyJointSwitch.Enable,
                    tokenStatus = cryptoCurrencyStatus,
                    maxNetworkFee = MAX_NETWORK_FEE,
                    pickedFeeCurrencyStatus = null,
                    isRebuilt = capture(rebuiltLoads),
                )
            } returns jointFee(feeCurrencyStatus = coinStatus).right()
            every {
                jointRequestDelegate.create(
                    scope = any(),
                    userWallet = userWallet,
                    switch = YieldSupplyJointSwitch.Enable,
                    tokenStatus = cryptoCurrencyStatus,
                    fee = any(),
                    onCreated = any(),
                    onNotCreated = capture(onNotCreated),
                    onStateMoved = capture(onStateMoved),
                )
            } returns Unit
            val model = createModel()
            advanceUntilIdle()
            model.onClick()
            advanceUntilIdle()
            val loadsBefore = rebuiltLoads.toList()

            // Act
            onNotCreated.captured()
            onStateMoved.captured()
            advanceUntilIdle()

            // Assert
            assertThat(loadsBefore).doesNotContain(true)
            assertThat(rebuiltLoads).isEqualTo(loadsBefore + true)
            assertThat(model.uiState.value.isTransactionSending).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN the picked token cannot cover the fee WHEN the button is tapped THEN the fee is shown and no request`() =
        runTest {
            // Arrange
            stubJointFee(fee = jointFee(feeCurrencyStatus = cryptoCurrencyStatus, isCovered = false))
            val model = createModel()
            advanceUntilIdle()

            // Act
            model.onClick()
            advanceUntilIdle()

            // Assert
            val content = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
            assertThat(content.feeCurrency).isEqualTo(token)
            verify(exactly = 0) {
                jointRequestDelegate.create(any(), any(), any(), any(), any(), any(), any(), any())
            }
            model.onDestroy()
        }

    private fun stubJointFee(fee: YieldSupplyJointFee?) {
        coEvery {
            jointRequestDelegate.loadFee(
                userWalletId = userWalletId,
                switch = YieldSupplyJointSwitch.Enable,
                tokenStatus = cryptoCurrencyStatus,
                maxNetworkFee = MAX_NETWORK_FEE,
                pickedFeeCurrencyStatus = null,
            )
        } returns (fee?.right() ?: GetFeeError.UnknownError.left())
    }

    private fun jointFee(feeCurrencyStatus: CryptoCurrencyStatus, isCovered: Boolean = true): YieldSupplyJointFee {
        val transactionFee = transactionFee(value = FEE_VALUE)
        return YieldSupplyJointFee(
            fee = YieldSupplyJointOperations.Fee(
                fee = TransactionFeeExtended(
                    transactionFee = transactionFee,
                    feeTokenId = feeCurrencyStatus.currency.id,
                    nativeFee = transactionFee,
                ),
                feeCurrencyStatus = feeCurrencyStatus,
                feeCoinStatus = coinStatus,
                isCovered = isCovered,
            ),
            maxNetworkFee = MAX_NETWORK_FEE,
        )
    }

    private companion object {
        val FEE_VALUE: BigDecimal = BigDecimal("0.002")

        /** `tokenMaxFee` of the base, 2, in the smallest units of a token with 6 decimals */
        val MAX_NETWORK_FEE: BigInteger = BigInteger.valueOf(2_000_000)
    }
}