package com.tangem.features.earn.vault.impl.session

import io.mockk.verify
import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.features.earn.product.api.analytics.EarnTxAnalytics
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.session.EarnSessionError
import com.tangem.features.earn.product.api.session.EarnSigningStep
import com.tangem.features.earn.product.api.session.EarnVerification
import com.tangem.features.earn.product.api.session.VerifiedPlan
import com.tangem.features.earn.vault.impl.product.VaultTexts
import com.tangem.features.earn.vault.impl.supplier.VaultFetcher
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createStepTransaction
import com.tangem.features.earn.vault.impl.transaction.VaultSentTransaction
import com.tangem.features.earn.vault.impl.transaction.VaultTxError
import com.tangem.features.earn.vault.impl.transaction.VerifiedVaultBatch
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import kotlin.time.Duration.Companion.seconds

internal class VaultSessionUnwrapTest : VaultSessionTestBase() {

    private val owed = BigDecimal("0.005")
    private val held = BigDecimal("0.003")
    private val unwrapState: VaultMarketState = state.copy(
        position = VaultPositionState.Loaded(VaultTestFactory.createPosition(wrappedOwed = owed)),
    )
    private val unwrapBatch = unwrapBatch(amount = held)
    private val unwrapSteps = listOf(createStepTransaction(type = EarnVaultStepType.UNWRAP, gasLimit = 45_000))

    @BeforeEach
    fun resetUnwrap() {
        givenState(unwrapState)
        coEvery { transactions.prepareUnwrap(userWallet, any(), owed, any()) } returns Either.Right(unwrapBatch)
        every { transactions.build(any<VerifiedVaultBatch.Unwrap>(), any()) } returns Either.Right(unwrapSteps)
    }

    @Test
    fun `GIVEN position with wrapped coin owed WHEN maxAmount THEN the owed amount`() = runTest {
        // Act
        val actual = createSession().maxAmount(VaultUnwrap)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(owed))
    }

    @Test
    fun `GIVEN owed and held wrapped coin WHEN prepare THEN plan unwraps what is held with unwrap rows`() = runTest {
        // Act
        val actual = createSession().prepare(VaultUnwrap, null, feeSelection).getOrNull() as VaultPlan

        // Assert
        assertThat(actual.expectedAmount).isEqualTo(held)
        assertThat(actual.amount).isEqualTo(held)
        assertThat(actual.batch).isEqualTo(unwrapBatch)
        assertThat(actual.transactions).isEqualTo(unwrapSteps)
        assertThat(actual.rows).containsExactly(
            EarnRow(
                label = resourceReference(R.string.earn_vault_unwrap_you_unwrap),
                value = EarnValue.Text(stringReference("0.003\u00A0WETH")),
            ),
            EarnRow(
                label = resourceReference(R.string.common_rate),
                value = EarnValue.Text(
                    resourceReference(R.string.earn_vault_unwrap_rate_value, wrappedList("WETH", "ETH")),
                ),
            ),
        ).inOrder()
        assertThat(actual.withdrawMode).isNull()
        assertThat(actual.isEstimate).isFalse()
        assertThat(actual.amountSymbol).isEqualTo("WETH")
    }

    @Test
    fun `GIVEN pending outgoing transaction WHEN prepare THEN rejected with pending block before reading balance`() =
        runTest {
            // Arrange
            givenState(unwrapState.copy(hasPendingTx = true))

            // Act
            val actual = createSession().prepare(VaultUnwrap, null, feeSelection)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(EarnSessionError.Rejected(PENDING_TEXT)))
            coVerify(exactly = 0) { transactions.prepareUnwrap(any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN nothing owed WHEN prepare THEN failed without reading balance`() = runTest {
        // Arrange
        givenState(
            unwrapState.copy(position = VaultPositionState.Loaded(VaultTestFactory.createPosition())),
        )

        // Act
        val actual = createSession().prepare(VaultUnwrap, null, feeSelection)

        // Assert
        assertThat(actual.isLeft()).isTrue()
        coVerify(exactly = 0) { transactions.prepareUnwrap(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN no wrapped coin held WHEN prepare THEN failed and nothing sent`() = runTest {
        // Arrange
        coEvery { transactions.prepareUnwrap(userWallet, any(), owed, any()) } returns
            Either.Left(VaultTxError.Unverified("nothing to unwrap"))

        // Act
        val actual = createSession().prepare(VaultUnwrap, null, feeSelection)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(EarnSessionError.Failed()))
        coVerify(exactly = 0) { sender.send(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN fee not below the held amount WHEN prepare THEN rejected as not worth unwrapping`() = runTest {
        // Arrange
        coEvery { transactions.prepareUnwrap(userWallet, any(), owed, any()) } returns
            Either.Right(unwrapBatch(amount = fee.amount.value!!))

        // Act
        val actual = createSession().prepare(VaultUnwrap, null, feeSelection)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(EarnSessionError.Rejected(VaultTexts.unwrapNotWorth)))
    }

    @Test
    fun `GIVEN fee above coin balance WHEN verify THEN insufficient balance`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(VaultUnwrap, null, feeSelection).getOrNull()!!
        givenState(unwrapState.copy(balance = BigDecimal("0.0001")))

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Rejected(EarnSessionError.InsufficientBalance))
    }

    @Test
    fun `GIVEN fresh quote within its lifetime WHEN verify THEN verified`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(VaultUnwrap, null, feeSelection).getOrNull() as VaultPlan

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Verified(VaultVerifiedPlan(plan)))
    }

    @Test
    fun `GIVEN expired quote and less held now WHEN verify THEN changed to the lower amount`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(VaultUnwrap, null, feeSelection).getOrNull() as VaultPlan
        val lower = unwrapBatch(amount = BigDecimal("0.002"))
        coEvery { transactions.prepareUnwrap(userWallet, any(), owed, any()) } returns Either.Right(lower)
        advanceClock(61.seconds)

        // Act
        val actual = session.verify(plan)

        // Assert
        val changed = (actual as EarnVerification.Changed).newPlan as VaultPlan
        assertThat(changed.amount).isEqualTo(BigDecimal("0.002"))
        assertThat(changed.batch).isEqualTo(lower)
    }

    @Test
    fun `GIVEN fresh quote WHEN verify THEN positions refreshed and the unwrap prepared again`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(VaultUnwrap, null, feeSelection).getOrNull()!!

        // Act
        session.verify(plan)

        // Assert
        coVerify(exactly = 1) {
            vaultFetcher(VaultFetcher.Params(userWalletId = userWallet.walletId, currency = currency))
        }
        coVerify(exactly = 2) { transactions.prepareUnwrap(userWallet, any(), owed, any()) }
    }

    @Test
    fun `GIVEN positions refresh fails WHEN verify THEN failed and the unwrap not prepared again`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(VaultUnwrap, null, feeSelection).getOrNull()!!
        val error = IllegalStateException("positions unavailable")
        coEvery { vaultFetcher(any()) } returns Either.Left(error)

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Rejected(EarnSessionError.Failed(error)))
        coVerify(exactly = 1) { transactions.prepareUnwrap(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN fee not below the held amount WHEN verify THEN rejected as not worth unwrapping`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(VaultUnwrap, null, feeSelection).getOrNull()!!
        val feeSized = unwrapBatch(amount = fee.amount.value!!)
        coEvery { transactions.prepareUnwrap(userWallet, any(), owed, any()) } returns Either.Right(feeSized)

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(
            EarnVerification.Rejected(EarnSessionError.Rejected(VaultTexts.unwrapNotWorth)),
        )
    }

    @Test
    fun `GIVEN verified plan WHEN execute THEN unwrap sent, unwrapping result shown and nothing reported`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        clearMocks(vaultFetcher, answers = false)
        coEvery { sender.send(userWallet, currency.network, unwrapBatch, unwrapSteps) } returns Either.Right(
            listOf(VaultSentTransaction(type = EarnVaultStepType.UNWRAP, txHash = "0xunwrap")),
        )

        // Act
        val actual = session.execute(verified).toList()

        // Assert
        val ref = (actual[1] as EarnSigningStep.Sent).ref
        assertThat(ref.id).isEqualTo("0xunwrap")
        assertThat(actual).containsExactly(
            EarnSigningStep.AwaitingConfirmation(null, EarnTxAnalytics()),
            EarnSigningStep.Sent(ref),
            EarnSigningStep.Done(ref, vaultUnwrappingResult(held, currency, fee)),
        ).inOrder()
        coVerify(exactly = 0) { vaultFetcher(any()) }
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN toggle off WHEN loadFee THEN unknown error`() = runTest {
        // Arrange
        every { toggles.isGauntletVaultEnabled } returns false

        // Act
        val actual = createSession().loadFee(VaultUnwrap, null)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(GetFeeError.UnknownError))
    }

    @Test
    fun `GIVEN unwrap step WHEN loadFee THEN priced for its gas`() = runTest {
        // Arrange
        val expected = io.mockk.mockk<com.tangem.blockchain.common.transaction.TransactionFee>()
        coEvery { fees.levels(userWallet, currency, unwrapSteps) } returns Either.Right(expected)

        // Act
        val actual = createSession().loadFee(VaultUnwrap, null)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(expected))
    }

    private suspend fun verifiedPlan(session: VaultSession): VerifiedPlan {
        val plan = session.prepare(VaultUnwrap, null, feeSelection).getOrNull()!!
        return (session.verify(plan) as EarnVerification.Verified).plan
    }

    private fun givenState(marketState: VaultMarketState) {
        every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(marketState))
    }

    private fun unwrapBatch(amount: BigDecimal) = VerifiedVaultBatch.Unwrap(
        market = state.market,
        blockchain = com.tangem.blockchain.common.Blockchain.Ethereum,
        owner = state.address.orEmpty(),
        batchId = "unwrap-1",
        amount = amount,
    )

    private companion object {
        val PENDING_TEXT = resourceReference(R.string.earn_vault_previous_transaction_processing)
    }
}