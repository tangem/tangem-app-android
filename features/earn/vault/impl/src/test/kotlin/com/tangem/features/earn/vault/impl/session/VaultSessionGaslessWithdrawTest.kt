package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.Token
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.paidIn
import com.tangem.features.earn.product.api.analytics.EarnTxAnalytics
import com.tangem.features.earn.product.api.session.EarnFeeSelection
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.features.earn.product.api.session.EarnSessionError
import com.tangem.features.earn.product.api.session.EarnSigningStep
import com.tangem.features.earn.product.api.session.EarnVerification
import com.tangem.features.earn.product.api.session.Withdraw
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createStepTransaction
import com.tangem.features.earn.vault.impl.transaction.VaultSendError
import com.tangem.features.earn.vault.impl.transaction.VaultSentTransaction
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.yield.MockYieldSupply
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultSessionGaslessWithdrawTest : VaultSessionTestBase() {

    private val gaslessWithdraw = Withdraw(isGaslessAllowed = true)
    private val withdrawState: VaultMarketState = state.copy(
        position = VaultPositionState.Loaded(VaultTestFactory.createPosition(balance = BigDecimal("2"))),
    )
    private val instantBatch = verifiedWithdrawal(batchId = "withdraw-1")
    private val withdrawSteps = listOf(
        createStepTransaction(
            type = EarnVaultStepType.REDEEM,
            gasLimit = 200_000,
            data = VaultBatchTestFactory.redeemCalldata,
        ),
        createStepTransaction(type = EarnVaultStepType.UNWRAP, gasLimit = 45_000),
    )
    private val levels = TransactionFee.Single(normal = fee)

    private val usdc = MockCryptoCurrencyFactory().createToken(
        blockchain = Blockchain.Ethereum,
        contractAddress = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
        symbol = "USDC",
        decimals = 6,
    )
    private val usdcStatus = MockYieldSupply.loadedStatus(currency = usdc)
    private val tokenFee = Fee.Ethereum.TokenCurrency(
        amount = Amount(
            token = Token(symbol = "USDC", contractAddress = usdc.contractAddress, decimals = 6),
            value = BigDecimal("1.5"),
        ),
        gasLimit = BigInteger.valueOf(245_000),
        coinPriceInToken = BigInteger("2000000000"),
        feeTransferGasLimit = BigInteger.valueOf(60_000),
        baseGas = BigInteger.valueOf(21_000),
    )
    private val gaslessFee = gaslessQuote(callGasLimits = listOf(200_000, 45_000))
    private val gaslessSelection = EarnFeeSelection(fee = tokenFee, extended = gaslessFee)

    @BeforeEach
    fun resetGaslessWithdrawal() {
        every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(withdrawState.copy(balance = BigDecimal.ZERO)))
        coEvery { transactions.prepareWithdraw(userWallet, any(), any()) } returns Either.Right(instantBatch)
        every { transactions.build(instantBatch, any()) } returns Either.Right(withdrawSteps)
        coEvery { fees.levels(userWallet, currency, withdrawSteps) } returns Either.Right(levels)
        coEvery { gaslessFees.balanceOf(userWallet.walletId, any()) } returns BigDecimal("1.5")
    }

    @Test
    fun `GIVEN gasless allowed WHEN loadFeeExtended THEN steps priced in the coin are quoted for Smart Gas`() = runTest {
        // Arrange
        coEvery { gaslessFees.quote(userWallet, currency, levels, withdrawSteps, usdcStatus) } returns
            Either.Right(gaslessFee)

        // Act
        val actual = createSession().loadFeeExtended(gaslessWithdraw, exactAmount, usdcStatus)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(gaslessFee))
        verify { transactions.build(instantBatch, fee) }
    }

    @Test
    fun `GIVEN gasless not allowed WHEN loadFeeExtended THEN the coin pays without a quote`() = runTest {
        // Act
        val actual = createSession().loadFeeExtended(Withdraw(), exactAmount, usdcStatus)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(levels.paidIn(currency)))
        coVerify(exactly = 0) { gaslessFees.quote(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN token fee picked WHEN prepare THEN plan keeps the quote and builds steps for the coin fee`() = runTest {
        // Act
        val actual = createSession().prepare(gaslessWithdraw, exactAmount, gaslessSelection)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(expectedPlan(gaslessFee = gaslessFee)))
        verify { transactions.build(instantBatch, fee) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN token fee without Smart Gas WHEN prepare THEN failed and no steps built`(model: NoSmartGasModel) =
        runTest {
            // Arrange
            every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(withdrawState))

            // Act
            val actual = createSession().prepare(model.action, exactAmount, gaslessSelection)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(EarnSessionError.Failed()))
            verify(exactly = 0) { transactions.build(any(), any()) }
        }

    @Test
    fun `GIVEN quote without call gas limits WHEN prepare THEN failed`() = runTest {
        // Arrange
        val selection = gaslessSelection.copy(extended = gaslessFee.copy(callGasLimits = null))

        // Act
        val actual = createSession().prepare(gaslessWithdraw, exactAmount, selection)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(EarnSessionError.Failed()))
    }

    @Test
    fun `GIVEN fee token covers the fee and no coin WHEN verify THEN verified`() = runTest {
        // Arrange
        val session = createSession()

        // Act
        val actual = session.verify(expectedPlan(gaslessFee = gaslessFee))

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Verified(VaultVerifiedPlan(expectedPlan(gaslessFee = gaslessFee))))
    }

    @Test
    fun `GIVEN expired quote WHEN verify THEN re-prepared plan keeps Smart Gas`() = runTest {
        // Arrange
        val session = createSession()
        val plan = expectedPlan(gaslessFee = gaslessFee)
        advanceClock(VaultPlan.QUOTE_TTL + 1.seconds)

        // Act
        val actual = session.verify(plan)

        // Assert
        val expected = expectedPlan(gaslessFee = gaslessFee, preparedAt = now)
        assertThat(actual).isEqualTo(EarnVerification.Verified(VaultVerifiedPlan(expected)))
        coVerify(exactly = 1) { transactions.prepareWithdraw(userWallet, any(), any()) }
    }

    @Test
    fun `GIVEN fee token below the fee WHEN verify THEN insufficient balance`() = runTest {
        // Arrange
        val session = createSession()
        coEvery { gaslessFees.balanceOf(userWallet.walletId, gaslessFee) } returns BigDecimal("1.49")

        // Act
        val actual = session.verify(expectedPlan(gaslessFee = gaslessFee))

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Rejected(EarnSessionError.InsufficientBalance))
    }

    @Test
    fun `GIVEN quote signs less gas than a step needs WHEN verify THEN changed with the re-prepared plan`() = runTest {
        // Arrange
        val shortQuote = gaslessQuote(callGasLimits = listOf(150_000, 45_000))
        val session = createSession()

        // Act
        val actual = session.verify(expectedPlan(gaslessFee = shortQuote))

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Changed(expectedPlan(gaslessFee = shortQuote)))
    }

    @Test
    fun `GIVEN Smart Gas plan WHEN execute THEN sent through the gasless sender`() = runTest {
        // Arrange
        val session = createSession()
        coEvery { gaslessSender.send(userWallet, instantBatch, withdrawSteps, gaslessFee) } returns Either.Right(
            listOf(
                VaultSentTransaction(type = EarnVaultStepType.REDEEM, txHash = HASH),
                VaultSentTransaction(type = EarnVaultStepType.UNWRAP, txHash = HASH),
            ),
        )

        // Act
        val actual = session.execute(VaultVerifiedPlan(expectedPlan(gaslessFee = gaslessFee))).toList()

        // Assert
        val ref = (actual[1] as EarnSigningStep.Sent).ref
        assertThat(ref.id).isEqualTo(HASH)
        assertThat(actual).containsExactly(
            EarnSigningStep.AwaitingConfirmation(null, EarnTxAnalytics()),
            EarnSigningStep.Sent(ref),
            EarnSigningStep.Done(ref, withdrawingResult()),
        ).inOrder()
        coVerify(exactly = 0) { sender.send(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN service gave no answer WHEN execute THEN flow closes on outcome unknown and positions refresh`() =
        runTest {
            // Arrange
            val session = createSession()
            val error = SendTransactionError.NetworkError(message = "timeout", code = null)
            coEvery { gaslessSender.send(any(), any(), any(), any()) } returns
                Either.Left(VaultSendError.OutcomeUnknown(error))

            // Act
            val actual = session.execute(VaultVerifiedPlan(expectedPlan(gaslessFee = gaslessFee))).toList()

            // Assert
            assertThat(actual).containsExactly(
                EarnSigningStep.AwaitingConfirmation(null, EarnTxAnalytics()),
                vaultOutcomeUnknown("withdraw-1"),
            ).inOrder()
            coVerify(exactly = 1) { vaultFetcher(any()) }
        }

    private fun provideTestModels() = listOf(
        NoSmartGasModel(name = "withdrawal without Smart Gas", action = Withdraw()),
        NoSmartGasModel(name = "deposit", action = deposit),
    )

    internal data class NoSmartGasModel(val name: String, val action: EarnFlowAction) {
        override fun toString() = name
    }

    private fun expectedPlan(
        gaslessFee: TransactionFeeExtended?,
        action: Withdraw = gaslessWithdraw,
        preparedAt: Instant = now,
    ) = vaultWithdrawalPlan(
        action = action,
        preparation = VaultPreparation.Withdrawal(amount = amount, batch = instantBatch, preparedAt = preparedAt),
        steps = withdrawSteps,
        fee = tokenFee,
        feeType = gaslessSelection.feeType,
        state = withdrawState,
        gaslessFee = gaslessFee,
    )

    private fun withdrawingResult() = vaultWithdrawingResult(
        amount = amount,
        currency = currency,
        info = VaultWithdrawalInfo(
            expectedBy = null,
            fee = tokenFee,
            period = resourceReference(R.string.earn_product_details_usually_instant),
        ),
    )

    private fun gaslessQuote(callGasLimits: List<Long>) = TransactionFeeExtended(
        transactionFee = TransactionFee.Single(normal = tokenFee),
        feeTokenId = usdc.id,
        callGasLimits = callGasLimits.map(BigInteger::valueOf),
        gaslessProtocolData = GaslessProtocolData.Evm,
        nativeFee = levels,
    )

    private companion object {
        const val HASH = "0xgasless"
    }
}