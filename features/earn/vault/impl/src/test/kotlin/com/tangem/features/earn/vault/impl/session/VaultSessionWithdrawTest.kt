package com.tangem.features.earn.vault.impl.session

import com.tangem.features.earn.vault.impl.supplier.VaultFetcher
import io.mockk.clearMocks
import io.mockk.coVerifyOrder
import kotlinx.coroutines.flow.first
import io.mockk.verifyOrder
import io.mockk.verify
import com.tangem.features.earn.product.api.analytics.withOfferParams
import com.tangem.features.earn.product.api.analytics.EarnTxAnalyticsEvent
import com.tangem.features.earn.product.api.analytics.EarnTxAnalytics
import app.cash.turbine.test
import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.session.EarnAmount
import com.tangem.features.earn.product.api.session.EarnSessionError
import com.tangem.features.earn.product.api.session.EarnSigningStep
import com.tangem.features.earn.product.api.session.EarnStatusDetail
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.features.earn.product.api.session.EarnVerification
import com.tangem.features.earn.product.api.session.VerifiedPlan
import com.tangem.features.earn.product.api.session.Withdraw
import com.tangem.features.earn.product.api.session.WithdrawMode
import com.tangem.features.earn.vault.impl.rate.displayedRate
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createStepTransaction
import com.tangem.features.earn.vault.impl.transaction.VaultSendError
import com.tangem.features.earn.vault.impl.transaction.VaultSentTransaction
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultSessionWithdrawTest : VaultSessionTestBase() {

    private val positionBalance = BigDecimal("2")
    private val withdraw = Withdraw()
    private val withdrawState: VaultMarketState = state.copy(
        market = state.market.copy(withdrawalPeriod = WITHDRAWAL_HOURS.hours),
        position = VaultPositionState.Loaded(VaultTestFactory.createPosition(balance = positionBalance)),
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

    @BeforeEach
    fun resetWithdrawal() {
        givenState(withdrawState)
        coEvery { transactions.prepareWithdraw(userWallet, any(), any()) } returns Either.Right(instantBatch)
        every { transactions.build(instantBatch, any()) } returns Either.Right(withdrawSteps)
    }

    @Test
    fun `GIVEN entire amount WHEN prepare THEN backend asked for entire withdrawal`() = runTest {
        // Act
        createSession().prepare(withdraw, EarnAmount.Entire, feeSelection)

        // Assert
        coVerify(exactly = 1) { transactions.prepareWithdraw(any(), any(), null) }
    }

    @Test
    fun `GIVEN queued preparation WHEN prepare THEN plan is estimate with queued rows`() = runTest {
        // Arrange
        val queued = verifiedWithdrawal(
            batchId = "withdraw-1",
            mode = EarnVaultMode.QUEUED,
            expectedAmount = BigDecimal("1.99"),
        )
        coEvery { transactions.prepareWithdraw(userWallet, any(), any()) } returns Either.Right(queued)
        every { transactions.build(queued, any()) } returns Either.Right(withdrawSteps)

        // Act
        val actual = createSession().prepare(withdraw, EarnAmount.Entire, feeSelection)

        // Assert
        val expected = VaultPlan(
            fee = fee,
            feeType = feeSelection.feeType,
            expectedAmount = BigDecimal("1.99"),
            rows = listOf(
                EarnRow(
                    label = resourceReference(R.string.earn_withdrawal_result_period),
                    value = EarnValue.Text(QUEUED_PERIOD),
                ),
            ),
            withdrawMode = WithdrawMode.Queued(expectedBy = null),
            notice = QUEUED_NOTICE,
            isEstimate = true,
            action = withdraw,
            amount = null,
            batch = queued,
            transactions = withdrawSteps,
            preparedAt = now,
            withdrawal = VaultWithdrawalInfo(expectedBy = null, fee = fee, period = QUEUED_PERIOD, isQueued = true),
        )
        assertThat(actual).isEqualTo(Either.Right(expected))
    }

    @Test
    fun `GIVEN queued preparation without period WHEN prepare THEN usually instant period and no notice`() = runTest {
        // Arrange
        givenState(withdrawState.copy(market = withdrawState.market.copy(withdrawalPeriod = Duration.ZERO)))
        val queued = verifiedWithdrawal(batchId = "withdraw-1", mode = EarnVaultMode.QUEUED)
        coEvery { transactions.prepareWithdraw(userWallet, any(), any()) } returns Either.Right(queued)
        every { transactions.build(queued, any()) } returns Either.Right(withdrawSteps)

        // Act
        val actual = createSession().prepare(withdraw, exactAmount, feeSelection).getOrNull() as VaultPlan

        // Assert
        assertThat(actual.rows).containsExactly(
            EarnRow(
                label = resourceReference(R.string.earn_withdrawal_result_period),
                value = EarnValue.Text(INSTANT_PERIOD),
            ),
        )
        assertThat(actual.notice).isNull()
        assertThat(actual.withdrawal)
            .isEqualTo(VaultWithdrawalInfo(expectedBy = null, fee = fee, period = INSTANT_PERIOD, isQueued = true))
    }

    @Test
    fun `GIVEN instant preparation WHEN prepare THEN plan is exact with instant rows`() = runTest {
        // Act
        val actual = createSession().prepare(withdraw, exactAmount, feeSelection)

        // Assert
        val expected = VaultPlan(
            fee = fee,
            feeType = feeSelection.feeType,
            expectedAmount = amount,
            rows = listOf(
                EarnRow(
                    label = resourceReference(R.string.earn_withdrawal_result_period),
                    value = EarnValue.Text(INSTANT_PERIOD),
                ),
            ),
            withdrawMode = WithdrawMode.Instant,
            notice = instantNotice(amount),
            isEstimate = false,
            action = withdraw,
            amount = amount,
            batch = instantBatch,
            transactions = withdrawSteps,
            preparedAt = now,
            withdrawal = VaultWithdrawalInfo(expectedBy = null, fee = fee, period = INSTANT_PERIOD),
        )
        assertThat(actual).isEqualTo(Either.Right(expected))
    }

    @Test
    fun `GIVEN old instant plan and queued now WHEN verify THEN changed`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(withdraw, exactAmount, feeSelection).getOrNull() as VaultPlan
        val queued = verifiedWithdrawal(batchId = "withdraw-2", mode = EarnVaultMode.QUEUED)
        coEvery { transactions.prepareWithdraw(userWallet, any(), any()) } returns Either.Right(queued)
        every { transactions.build(queued, any()) } returns Either.Right(withdrawSteps)
        advanceClock(61.seconds)

        // Act
        val actual = session.verify(plan)

        // Assert
        val expectedPlan = plan.copy(
            rows = listOf(
                EarnRow(
                    label = resourceReference(R.string.earn_withdrawal_result_period),
                    value = EarnValue.Text(QUEUED_PERIOD),
                ),
            ),
            withdrawMode = WithdrawMode.Queued(expectedBy = null),
            notice = QUEUED_NOTICE,
            isEstimate = true,
            batch = queued,
            preparedAt = plan.preparedAt + 61.seconds,
            withdrawal = VaultWithdrawalInfo(expectedBy = null, fee = fee, period = QUEUED_PERIOD, isQueued = true),
        )
        assertThat(actual).isEqualTo(EarnVerification.Changed(expectedPlan))
    }

    @Test
    fun `GIVEN queued plan and longer market period now WHEN verify THEN changed`() = runTest {
        // Arrange
        val queued = verifiedWithdrawal(batchId = "withdraw-1", mode = EarnVaultMode.QUEUED)
        coEvery { transactions.prepareWithdraw(userWallet, any(), any()) } returns Either.Right(queued)
        every { transactions.build(queued, any()) } returns Either.Right(withdrawSteps)
        val session = createSession()
        val plan = session.prepare(withdraw, exactAmount, feeSelection).getOrNull() as VaultPlan
        givenState(withdrawState.copy(market = withdrawState.market.copy(withdrawalPeriod = LONGER_HOURS.hours)))
        advanceClock(61.seconds)

        // Act
        val actual = session.verify(plan)

        // Assert
        val longerPeriod = pluralReference(
            R.plurals.earn_vault_withdrawal_period_up_to,
            LONGER_HOURS,
            wrappedList(LONGER_HOURS),
        )
        val expectedPlan = plan.copy(
            rows = listOf(
                EarnRow(
                    label = resourceReference(R.string.earn_withdrawal_result_period),
                    value = EarnValue.Text(longerPeriod),
                ),
            ),
            notice = pluralReference(
                R.plurals.earn_vault_withdrawal_queued_notice,
                LONGER_HOURS,
                wrappedList(LONGER_HOURS),
            ),
            preparedAt = plan.preparedAt + 61.seconds,
            withdrawal = VaultWithdrawalInfo(expectedBy = null, fee = fee, period = longerPeriod, isQueued = true),
        )
        assertThat(actual).isEqualTo(EarnVerification.Changed(expectedPlan))
    }

    @Test
    fun `GIVEN old plan and same mode and steps WHEN verify THEN verified with new batch`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(withdraw, exactAmount, feeSelection).getOrNull() as VaultPlan
        val newBatch = verifiedWithdrawal(batchId = "withdraw-2")
        coEvery { transactions.prepareWithdraw(userWallet, any(), any()) } returns Either.Right(newBatch)
        every { transactions.build(newBatch, any()) } returns Either.Right(withdrawSteps)
        advanceClock(61.seconds)

        // Act
        val actual = session.verify(plan)

        // Assert
        val expectedPlan = plan.copy(batch = newBatch, preparedAt = plan.preparedAt + 61.seconds)
        assertThat(actual).isEqualTo(EarnVerification.Verified(VaultVerifiedPlan(expectedPlan)))
        coVerify(exactly = 2) { transactions.prepareWithdraw(any(), any(), amount) }
    }

    @Test
    fun `GIVEN fresh quote expects less WHEN verify THEN changed`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(withdraw, exactAmount, feeSelection).getOrNull() as VaultPlan
        val lower = BigDecimal("0.99")
        val newBatch = verifiedWithdrawal(batchId = "withdraw-2", expectedAmount = lower)
        coEvery { transactions.prepareWithdraw(userWallet, any(), any()) } returns Either.Right(newBatch)
        every { transactions.build(newBatch, any()) } returns Either.Right(withdrawSteps)
        advanceClock(61.seconds)

        // Act
        val actual = session.verify(plan)

        // Assert
        val expectedPlan = plan.copy(
            expectedAmount = lower,
            notice = instantNotice(lower),
            batch = newBatch,
            preparedAt = plan.preparedAt + 61.seconds,
        )
        assertThat(actual).isEqualTo(EarnVerification.Changed(expectedPlan))
    }

    @Test
    fun `GIVEN fresh quote expects more WHEN verify THEN verified with new batch`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(withdraw, exactAmount, feeSelection).getOrNull() as VaultPlan
        val higher = BigDecimal("1.01")
        val newBatch = verifiedWithdrawal(batchId = "withdraw-2", expectedAmount = higher)
        coEvery { transactions.prepareWithdraw(userWallet, any(), any()) } returns Either.Right(newBatch)
        every { transactions.build(newBatch, any()) } returns Either.Right(withdrawSteps)
        advanceClock(61.seconds)

        // Act
        val actual = session.verify(plan)

        // Assert
        val expectedPlan = plan.copy(
            expectedAmount = higher,
            notice = instantNotice(higher),
            batch = newBatch,
            preparedAt = plan.preparedAt + 61.seconds,
        )
        assertThat(actual).isEqualTo(EarnVerification.Verified(VaultVerifiedPlan(expectedPlan)))
    }

    @Test
    fun `GIVEN position shrank below planned amount WHEN verify THEN rejected`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(withdraw, exactAmount, feeSelection).getOrNull()!!
        givenState(
            withdrawState.copy(
                position = VaultPositionState.Loaded(VaultTestFactory.createPosition(balance = BigDecimal("0.5"))),
            ),
        )

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Rejected(EarnSessionError.Failed()))
    }

    @ParameterizedTest
    @MethodSource("provideUnavailablePositions")
    fun `GIVEN position unavailable after prepare WHEN verify THEN rejected`(position: VaultPositionState) = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(withdraw, exactAmount, feeSelection).getOrNull()!!
        givenState(withdrawState.copy(position = position))

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Rejected(EarnSessionError.Failed()))
    }

    private fun provideUnavailablePositions() = listOf(
        VaultPositionState.None,
        VaultPositionState.Unknown(last = null),
        VaultPositionState.Loading,
    )

    @ParameterizedTest
    @MethodSource("provideLockedPositions")
    fun `GIVEN units locked in last known position WHEN prepare THEN rejected with product lock text`(
        position: VaultPositionState,
    ) = runTest {
        // Arrange
        givenState(state.copy(position = position))

        // Act
        val actual = createSession().prepare(withdraw, exactAmount, feeSelection)

        // Assert
        assertThat(actual).isEqualTo(
            Either.Left(
                EarnSessionError.Rejected(
                    resourceReference(R.string.earn_vault_units_locked),
                ),
            ),
        )
        coVerify(exactly = 0) { transactions.prepareWithdraw(any(), any(), any()) }
    }

    private fun provideLockedPositions(): List<VaultPositionState> {
        val locked = VaultTestFactory.createPosition(balance = positionBalance, unitsLockedUntil = now + 1.hours)
        return listOf(VaultPositionState.Loaded(locked), VaultPositionState.Unknown(locked))
    }

    @Test
    fun `GIVEN lock already over WHEN prepare THEN prepared`() = runTest {
        // Arrange
        givenState(
            state.copy(
                position = VaultPositionState.Loaded(
                    VaultTestFactory.createPosition(balance = positionBalance, unitsLockedUntil = now - 1.hours),
                ),
            ),
        )

        // Act
        val actual = createSession().prepare(withdraw, exactAmount, feeSelection)

        // Assert
        assertThat(actual.isRight()).isTrue()
    }

    @Test
    fun `GIVEN pending tx WHEN verify THEN rejected with pending block`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(withdraw, exactAmount, feeSelection).getOrNull()!!
        givenState(withdrawState.copy(hasPendingTx = true))

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(
            EarnVerification.Rejected(
                EarnSessionError.Rejected(resourceReference(R.string.earn_vault_previous_transaction_processing)),
            ),
        )
    }

    @Test
    fun `GIVEN fee above wallet balance WHEN verify THEN insufficient balance`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(withdraw, exactAmount, feeSelection).getOrNull()!!
        givenState(withdrawState.copy(balance = BigDecimal("0.0001")))

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Rejected(EarnSessionError.InsufficientBalance))
    }

    @Test
    fun `GIVEN fee equal to wallet balance WHEN verify THEN verified`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(withdraw, exactAmount, feeSelection).getOrNull()!!
        givenState(withdrawState.copy(balance = fee.amount.value))

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Verified(VaultVerifiedPlan(plan as VaultPlan)))
    }

    @Test
    fun `GIVEN sent batch WHEN execute THEN sent with redeem hash then withdrawing result`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        clearMocks(vaultFetcher, answers = false)
        coEvery { sender.send(userWallet, currency.network, instantBatch, withdrawSteps) } returns Either.Right(
            listOf(
                VaultSentTransaction(type = EarnVaultStepType.REDEEM, txHash = "0xredeem"),
                VaultSentTransaction(type = EarnVaultStepType.UNWRAP, txHash = "0xunwrap"),
            ),
        )

        // Act
        val actual = session.execute(verified).toList()

        // Assert
        val ref = (actual[1] as EarnSigningStep.Sent).ref
        assertThat(ref.id).isEqualTo("0xredeem")
        assertThat(actual).containsExactly(
            EarnSigningStep.AwaitingConfirmation(null, PARTIAL_WITHDRAW_TX),
            EarnSigningStep.Sent(ref),
            EarnSigningStep.Done(
                ref,
                instantWithdrawingResult(),
            ),
        ).inOrder()
        coVerify(exactly = 0) { vaultFetcher(any()) }
    }

    @Test
    fun `GIVEN entire amount WHEN execute THEN the withdrawal is reported as full`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(withdraw, EarnAmount.Entire, feeSelection).getOrNull()!!
        val verified = (session.verify(plan) as EarnVerification.Verified).plan
        coEvery { sender.send(userWallet, currency.network, any(), any()) } returns Either.Right(
            listOf(VaultSentTransaction(type = EarnVaultStepType.REDEEM, txHash = "0xredeem")),
        )

        // Act
        val actual = session.execute(verified).first()

        // Assert
        assertThat(actual).isEqualTo(
            EarnSigningStep.AwaitingConfirmation(
                stepLabel = null,
                tx = EarnTxAnalytics(
                    params = mapOf("Transaction Type" to "Withdraw"),
                    confirmedParams = mapOf("Withdraw Type" to "Full"),
                ),
            ),
        )
    }

    @Test
    fun `GIVEN withdrawal sent and its unwrap failed WHEN execute THEN Signed and Submitted go out once`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, instantBatch, withdrawSteps) } returns Either.Left(
            VaultSendError.StepFailed(
                sent = listOf(VaultSentTransaction(type = EarnVaultStepType.REDEEM, txHash = "0xredeem")),
                failedStep = EarnVaultStepType.UNWRAP,
                error = SendTransactionError.NetworkError(message = "nonce too low", code = null),
            ),
        )

        // Act
        session.execute(verified).toList()

        // Assert
        verifyOrder {
            analyticsEventHandler.send(
                EarnTxAnalyticsEvent.TransactionSigned("Vault", PARTIAL_WITHDRAW_TX).withOfferParams(OFFER_ANALYTICS),
            )
            analyticsEventHandler.send(
                EarnTxAnalyticsEvent.TransactionSubmitted("Vault", PARTIAL_WITHDRAW_TX)
                    .withOfferParams(OFFER_ANALYTICS),
            )
        }
        verify(exactly = 2) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN unwrap failed after redeem WHEN execute THEN sent and withdrawn with WETH note`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, instantBatch, withdrawSteps) } returns Either.Left(
            VaultSendError.StepFailed(
                sent = listOf(VaultSentTransaction(type = EarnVaultStepType.REDEEM, txHash = "0xredeem")),
                failedStep = EarnVaultStepType.UNWRAP,
                error = SendTransactionError.NetworkError(message = "nonce too low", code = null),
            ),
        )

        // Act
        session.execute(verified).test {
            // Assert
            assertThat(awaitItem()).isEqualTo(EarnSigningStep.AwaitingConfirmation(null, PARTIAL_WITHDRAW_TX))
            val sent = awaitItem() as EarnSigningStep.Sent
            assertThat(sent.ref.id).isEqualTo("0xredeem")
            val done = awaitItem() as EarnSigningStep.Done
            assertThat(done.ref).isEqualTo(sent.ref)
            assertThat(done.result.subtitle).isEqualTo(
                resourceReference(R.string.earn_vault_unwrap_pending, wrappedList("WETH", "ETH", "Ethereum")),
            )
            assertThat(done.result).isEqualTo(vaultUnwrapPendingResult(amount, currency, "WETH", fee))
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN outcome unknown after redeem was sent WHEN execute THEN sent and withdrawn with WETH note`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, instantBatch, withdrawSteps) } returns Either.Left(
            VaultSendError.OutcomeUnknown(
                error = SendTransactionError.NetworkError(message = "timeout", code = null),
                sent = listOf(VaultSentTransaction(type = EarnVaultStepType.REDEEM, txHash = "0xredeem")),
            ),
        )

        // Act
        val actual = session.execute(verified).toList()

        // Assert
        assertThat(actual).hasSize(3)
        assertThat(actual[0]).isEqualTo(EarnSigningStep.AwaitingConfirmation(null, PARTIAL_WITHDRAW_TX))
        val sent = actual[1] as EarnSigningStep.Sent
        assertThat(sent.ref.id).isEqualTo("0xredeem")
        assertThat(actual[2]).isEqualTo(
            EarnSigningStep.Done(sent.ref, vaultUnwrapPendingResult(amount, currency, "WETH", fee)),
        )
    }

    @Test
    fun `GIVEN outcome unknown before redeem was sent WHEN execute THEN flow closes on outcome unknown`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, instantBatch, withdrawSteps) } returns Either.Left(
            VaultSendError.OutcomeUnknown(
                error = SendTransactionError.NetworkError(message = "timeout", code = null),
                sent = listOf(VaultSentTransaction(type = EarnVaultStepType.APPROVE, txHash = "0xapprove")),
            ),
        )

        // Act
        val actual = session.execute(verified).toList()

        // Assert
        assertThat(actual).containsExactly(
            EarnSigningStep.AwaitingConfirmation(null, PARTIAL_WITHDRAW_TX),
            vaultOutcomeUnknown("withdraw-1"),
        ).inOrder()
    }

    @Test
    fun `GIVEN unwrap failed after redeem WHEN tracking reaches COMPLETED THEN statuses carry no result`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, instantBatch, withdrawSteps) } returns Either.Left(
            VaultSendError.StepFailed(
                sent = listOf(VaultSentTransaction(type = EarnVaultStepType.REDEEM, txHash = "0xredeem")),
                failedStep = EarnVaultStepType.UNWRAP,
                error = SendTransactionError.NetworkError(message = "nonce too low", code = null),
            ),
        )
        val ref = (session.execute(verified).toList()[1] as EarnSigningStep.Sent).ref
        val awaiting = EarnTxStatus(
            status = TxInfo.TransactionStatus.Unconfirmed,
            detail = EarnStatusDetail.AwaitingSettlement(null),
        )
        val completed = EarnTxStatus(
            status = TxInfo.TransactionStatus.Confirmed,
            detail = EarnStatusDetail.Received(amount),
            result = instantWithdrawingResult(),
        )
        every { txTracking.track(any()) } returns flowOf(awaiting, completed)

        // Act
        val actual = session.track(ref).toList()

        // Assert
        assertThat(actual).containsExactly(awaiting, completed.copy(result = null)).inOrder()
    }

    @Test
    fun `GIVEN step after redeem other than unwrap failed WHEN execute THEN failed`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, instantBatch, withdrawSteps) } returns Either.Left(
            VaultSendError.StepFailed(
                sent = listOf(VaultSentTransaction(type = EarnVaultStepType.REDEEM, txHash = "0xredeem")),
                failedStep = EarnVaultStepType.WITHDRAW,
                error = SendTransactionError.NetworkError(message = "nonce too low", code = null),
            ),
        )

        // Act
        val actual = session.execute(verified).toList()

        // Assert
        assertThat(actual).hasSize(2)
        assertThat(actual[0]).isEqualTo(EarnSigningStep.AwaitingConfirmation(null, PARTIAL_WITHDRAW_TX))
        assertThat((actual[1] as EarnSigningStep.Failed).error)
            .isInstanceOf(SendTransactionError.UnknownError::class.java)
    }

    @Test
    fun `GIVEN step failed before redeem WHEN execute THEN failed`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, instantBatch, withdrawSteps) } returns Either.Left(
            VaultSendError.StepFailed(
                sent = emptyList(),
                failedStep = EarnVaultStepType.REDEEM,
                error = SendTransactionError.NetworkError(message = "nonce too low", code = null),
            ),
        )

        // Act
        session.execute(verified).test {
            // Assert
            assertThat(awaitItem()).isEqualTo(EarnSigningStep.AwaitingConfirmation(null, PARTIAL_WITHDRAW_TX))
            val failed = awaitItem() as EarnSigningStep.Failed
            assertThat(failed.error).isInstanceOf(SendTransactionError.UnknownError::class.java)
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN step before redeem sent and redeem failed WHEN execute THEN partly sent with withdrawal texts`() =
        runTest {
            // Arrange
            val session = createSession()
            val verified = verifiedPlan(session)
            coEvery { sender.send(userWallet, currency.network, instantBatch, withdrawSteps) } returns Either.Left(
                VaultSendError.StepFailed(
                    sent = listOf(VaultSentTransaction(type = EarnVaultStepType.APPROVE, txHash = "0xapprove")),
                    failedStep = EarnVaultStepType.REDEEM,
                    error = SendTransactionError.NetworkError(message = "nonce too low", code = null),
                ),
            )

            // Act
            val actual = session.execute(verified).toList()

            // Assert
            assertThat(actual).containsExactly(
                EarnSigningStep.AwaitingConfirmation(null, PARTIAL_WITHDRAW_TX),
                EarnSigningStep.PartlySent(
                    lastSentHash = "0xapprove",
                    title = resourceReference(R.string.earn_vault_withdrawal_failed_title),
                    message = resourceReference(R.string.earn_vault_withdrawal_failed_message),
                ),
            ).inOrder()
        }

    @Test
    fun `GIVEN fee loaded for entire amount WHEN prepare entire THEN backend prepared once`() = runTest {
        // Arrange
        val session = createSession()
        coEvery { fees.levels(userWallet, currency, withdrawSteps) } returns Either.Right(TransactionFee.Single(fee))

        // Act
        val loaded = session.loadFee(withdraw, EarnAmount.Entire)
        session.prepare(withdraw, EarnAmount.Exact(positionBalance), feeSelection)

        // Assert
        assertThat(loaded).isEqualTo(Either.Right(TransactionFee.Single(fee)))
        coVerify(exactly = 1) { transactions.prepareWithdraw(any(), any(), null) }
    }

    @Test
    fun `GIVEN sent ref WHEN track THEN tracks the hash without a session-held operation`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, instantBatch, withdrawSteps) } returns Either.Right(
            listOf(VaultSentTransaction(type = EarnVaultStepType.REDEEM, txHash = "0xredeem")),
        )
        val ref = (session.execute(verified).toList()[1] as EarnSigningStep.Sent).ref
        val target = VaultTrackTarget(
            networkId = state.market.id.networkId,
            address = state.address.orEmpty(),
            vaultId = state.market.id.vaultId,
            txHash = "0xredeem",
            currency = currency,
            context = VaultTxContext(vaultName = state.market.name, rate = state.market.displayedRate()?.fraction),
        )
        val status = EarnTxStatus(TxInfo.TransactionStatus.Unconfirmed)
        every { txTracking.track(target) } returns flowOf(status)

        // Act
        val actual = createSession().track(ref).toList()

        // Assert
        assertThat(actual).containsExactly(status)
    }

    @Test
    fun `GIVEN withdrawal sent by this session WHEN track THEN target carries the withdrawal info`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, instantBatch, withdrawSteps) } returns Either.Right(
            listOf(VaultSentTransaction(type = EarnVaultStepType.REDEEM, txHash = "0xredeem")),
        )
        val ref = (session.execute(verified).toList()[1] as EarnSigningStep.Sent).ref
        val target = slot<VaultTrackTarget>()
        every { txTracking.track(capture(target)) } returns flowOf()

        // Act
        session.track(ref).toList()

        // Assert
        assertThat(target.captured.context.withdrawal).isEqualTo(
            VaultWithdrawalInfo(expectedBy = null, fee = fee, period = INSTANT_PERIOD),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ExactAmount {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN exact amount WHEN prepare THEN backend asked for amount below position only`(
            model: ExactAmountModel,
        ) = runTest {
            // Act
            createSession().prepare(withdraw, EarnAmount.Exact(model.amount), feeSelection)

            // Assert
            coVerify(exactly = 1) { transactions.prepareWithdraw(any(), any(), model.requested) }
        }

        private fun provideTestModels() = listOf(
            ExactAmountModel(amount = BigDecimal("0.5"), requested = BigDecimal("0.5")),
            ExactAmountModel(amount = positionBalance, requested = null),
            ExactAmountModel(amount = BigDecimal("2.5"), requested = null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Blocked {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN withdrawal blocked WHEN prepare THEN rejected before backend`(model: BlockedModel) = runTest {
            // Arrange
            givenState(model.state(withdrawState))

            // Act
            val actual = createSession().prepare(withdraw, exactAmount, feeSelection)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(EarnSessionError.Rejected(model.reason)))
            coVerify(exactly = 0) { transactions.prepareWithdraw(any(), any(), any()) }
        }

        private fun provideTestModels() = listOf(
            BlockedModel(
                state = { it.copy(hasPendingTx = true) },
                reason = resourceReference(R.string.earn_vault_previous_transaction_processing),
            ),
            BlockedModel(
                state = { it.copy(market = it.market.copy(isWithdrawalsEnabled = false)) },
                reason = resourceReference(R.string.earn_vault_withdrawals_paused),
            ),
        )
    }

    @Test
    fun `GIVEN withdraw WHEN max amount THEN positions refreshed before the state is read`() = runTest {
        // Arrange
        givenState(withdrawState)

        // Act
        createSession().maxAmount(withdraw)

        // Assert
        coVerifyOrder {
            vaultFetcher(VaultFetcher.Params(userWalletId = userWallet.walletId, currency = currency))
            vaultSupplier(userWallet.walletId)
        }
    }

    @Test
    fun `GIVEN deposit lock after the refresh WHEN withdraw max amount THEN rejected with the lock text`() = runTest {
        // Arrange
        givenState(withdrawState.copy(depositLockedUntil = now + 1.hours))

        // Act
        val actual = createSession().maxAmount(withdraw)

        // Assert
        assertThat(actual).isEqualTo(
            Either.Left(EarnSessionError.Rejected(resourceReference(R.string.earn_vault_units_locked))),
        )
    }

    @Test
    fun `GIVEN refresh fails WHEN withdraw max amount THEN last known balance`() = runTest {
        // Arrange
        givenState(withdrawState)
        coEvery { vaultFetcher(any()) } returns Either.Left(IllegalStateException("offline"))

        // Act
        val actual = createSession().maxAmount(withdraw)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(positionBalance))
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MaxAmount {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN position state WHEN max amount THEN position balance`(model: MaxAmountModel) = runTest {
            // Arrange
            givenState(withdrawState.copy(position = model.position))

            // Act
            val actual = createSession().maxAmount(withdraw)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private val failed = Either.Left(EarnSessionError.Failed())

        private fun provideTestModels() = listOf(
            MaxAmountModel(
                position = VaultPositionState.Loaded(VaultTestFactory.createPosition(balance = positionBalance)),
                expected = Either.Right(positionBalance),
            ),
            MaxAmountModel(
                position = VaultPositionState.Unknown(VaultTestFactory.createPosition(balance = BigDecimal("3"))),
                expected = Either.Right(BigDecimal("3")),
            ),
            MaxAmountModel(
                position = VaultPositionState.Loaded(
                    VaultTestFactory.createPosition(balance = positionBalance, pendingWithdraw = BigDecimal("0.4")),
                ),
                expected = Either.Right(positionBalance),
            ),
            MaxAmountModel(position = VaultPositionState.Unknown(null), expected = failed),
            MaxAmountModel(position = VaultPositionState.None, expected = failed),
            MaxAmountModel(position = VaultPositionState.Loading, expected = failed),
        )
    }

    private fun instantWithdrawingResult() = vaultWithdrawingResult(
        amount = amount,
        currency = currency,
        info = VaultWithdrawalInfo(expectedBy = null, fee = fee, period = INSTANT_PERIOD),
    )

    private fun instantNotice(expectedAmount: BigDecimal) = resourceReference(
        R.string.earn_vault_withdrawal_instant_notice,
        wrappedList(expectedAmount.format { crypto(currency) }),
    )

    private suspend fun verifiedPlan(session: VaultSession): VerifiedPlan {
        val plan = session.prepare(withdraw, exactAmount, feeSelection).getOrNull()!!
        return (session.verify(plan) as EarnVerification.Verified).plan
    }

    private fun givenState(marketState: VaultMarketState) {
        every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(marketState))
    }

    data class ExactAmountModel(val amount: BigDecimal, val requested: BigDecimal?)

    data class BlockedModel(val state: (VaultMarketState) -> VaultMarketState, val reason: TextReference)

    data class MaxAmountModel(val position: VaultPositionState, val expected: Either<EarnSessionError, BigDecimal>)

    private companion object {
        const val WITHDRAWAL_HOURS = 48
        const val LONGER_HOURS = 72
        val INSTANT_PERIOD = resourceReference(R.string.earn_product_details_usually_instant)
        val QUEUED_PERIOD = pluralReference(
            R.plurals.earn_vault_withdrawal_period_up_to,
            WITHDRAWAL_HOURS,
            wrappedList(WITHDRAWAL_HOURS),
        )
        val QUEUED_NOTICE = pluralReference(
            R.plurals.earn_vault_withdrawal_queued_notice,
            WITHDRAWAL_HOURS,
            wrappedList(WITHDRAWAL_HOURS),
        )
    }
}