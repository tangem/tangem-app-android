package com.tangem.features.earn.vault.impl.session

import app.cash.turbine.test
import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchain.common.transaction.withGasLimit
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.features.earn.product.api.analytics.EarnTxAnalytics
import com.tangem.features.earn.product.api.analytics.EarnTxAnalyticsEvent
import com.tangem.features.earn.product.api.analytics.withOfferParams
import com.tangem.features.earn.product.api.session.EarnAmount
import com.tangem.features.earn.product.api.session.EarnSessionError
import com.tangem.features.earn.product.api.session.EarnSigningStep
import com.tangem.features.earn.product.api.session.EarnTxRef
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.features.earn.product.api.session.EarnVerification
import com.tangem.features.earn.product.api.session.VerifiedPlan
import com.tangem.features.earn.product.api.session.Withdraw
import com.tangem.features.earn.vault.impl.product.VaultDurationFormat
import com.tangem.features.earn.vault.impl.product.VaultTexts
import com.tangem.features.earn.vault.impl.product.vaultHowItWorks
import com.tangem.features.earn.vault.impl.rate.displayedRate
import com.tangem.features.earn.vault.impl.supplier.VaultDepositLock
import com.tangem.features.earn.vault.impl.supplier.VaultDepositLockKey
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createStepTransaction
import com.tangem.features.earn.vault.impl.transaction.VaultSendError
import com.tangem.features.earn.vault.impl.transaction.VaultSentTransaction
import com.tangem.features.earn.vault.impl.transaction.VaultTxError
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal class VaultSessionDepositTest : VaultSessionTestBase() {

    @Test
    fun `GIVEN pending tx WHEN verify THEN rejected with pending block`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(deposit, exactAmount, feeSelection).getOrNull()!!
        every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(state.copy(hasPendingTx = true)))

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(
            EarnVerification.Rejected(EarnSessionError.Rejected(VaultTexts.previousTransactionProcessing)),
        )
    }

    @Test
    fun `GIVEN amount below minimum WHEN prepare THEN below minimum`() = runTest {
        // Arrange
        val minimum = BigDecimal("2")
        coEvery { minDeposit.of(userWallet.walletId, currency, fee) } returns minimum

        // Act
        val actual = createSession().prepare(deposit, exactAmount, feeSelection)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(EarnSessionError.BelowMinimum(minimum)))
        coVerify(exactly = 0) { transactions.prepareDeposit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN amount below the minimum only at the selected fee WHEN prepare THEN below minimum`() =
        runTest {
            // Arrange
            val fastFee = (fee as Fee.Ethereum.Legacy).copy(gasPrice = BigInteger.valueOf(40_000_000_000))
            val minimum = BigDecimal("1.5")
            coEvery { minDeposit.of(userWallet.walletId, currency) } returns BigDecimal("0.01")
            coEvery { minDeposit.of(userWallet.walletId, currency, fastFee) } returns minimum

            // Act
            val actual = createSession().prepare(deposit, exactAmount, feeSelection.copy(fee = fastFee))

            // Assert
            assertThat(actual).isEqualTo(Either.Left(EarnSessionError.BelowMinimum(minimum)))
            coVerify(exactly = 0) { transactions.prepareDeposit(any(), any(), any()) }
        }

    @Test
    fun `GIVEN minimum unknown at the selected fee WHEN prepare THEN failed`() = runTest {
        // Arrange
        coEvery { minDeposit.of(userWallet.walletId, currency, fee) } returns null

        // Act
        val actual = createSession().prepare(deposit, exactAmount, feeSelection)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(EarnSessionError.Failed()))
        coVerify(exactly = 0) { transactions.prepareDeposit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN minimum rose above the plan amount WHEN verify THEN rejected below minimum`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(deposit, exactAmount, feeSelection).getOrNull()!!
        val minimum = BigDecimal("2")
        coEvery { minDeposit.of(userWallet.walletId, currency, fee) } returns minimum

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Rejected(EarnSessionError.BelowMinimum(minimum)))
    }

    @Test
    fun `GIVEN fresh plan WHEN verify THEN verified without new prepare`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(deposit, exactAmount, feeSelection).getOrNull()!!

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Verified(VaultVerifiedPlan(plan as VaultPlan)))
        coVerify(exactly = 1) { transactions.prepareDeposit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN plan older than 60 s and same steps WHEN verify THEN verified with new batch`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(deposit, exactAmount, feeSelection).getOrNull() as VaultPlan
        val newBatch = verifiedDeposit(batchId = "batch-2")
        coEvery { transactions.prepareDeposit(userWallet, any(), any()) } returns Either.Right(newBatch)
        every { transactions.build(newBatch, any()) } returns Either.Right(steps)
        advanceClock(61.seconds)

        // Act
        val actual = session.verify(plan)

        // Assert
        val expectedPlan = plan.copy(batch = newBatch, preparedAt = plan.preparedAt + 61.seconds)
        assertThat(actual).isEqualTo(EarnVerification.Verified(VaultVerifiedPlan(expectedPlan)))
    }

    @Test
    fun `GIVEN plan older than 60 s and higher gas WHEN verify THEN changed`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(deposit, exactAmount, feeSelection).getOrNull() as VaultPlan
        val newBatch = verifiedDeposit(batchId = "batch-2")
        val costlierSteps = listOf(
            createStepTransaction(type = EarnVaultStepType.APPROVE, gasLimit = 60_000),
            createStepTransaction(type = EarnVaultStepType.DEPOSIT, gasLimit = 250_000),
        )
        coEvery { transactions.prepareDeposit(userWallet, any(), any()) } returns Either.Right(newBatch)
        every { transactions.build(newBatch, any()) } returns Either.Right(costlierSteps)
        advanceClock(61.seconds)

        // Act
        val actual = session.verify(plan)

        // Assert
        val expectedPlan = plan.copy(
            batch = newBatch,
            transactions = costlierSteps,
            preparedAt = plan.preparedAt + 61.seconds,
        )
        assertThat(actual).isEqualTo(EarnVerification.Changed(expectedPlan))
    }

    @Test
    fun `GIVEN plan older than 60 s and a different call WHEN verify THEN changed`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(deposit, exactAmount, feeSelection).getOrNull() as VaultPlan
        val newBatch = verifiedDeposit(batchId = "batch-2")
        val redirectedSteps = listOf(
            createStepTransaction(type = EarnVaultStepType.APPROVE, gasLimit = 60_000),
            createStepTransaction(
                type = EarnVaultStepType.DEPOSIT,
                gasLimit = 180_000,
                to = VaultBatchTestFactory.STRANGER,
            ),
        )
        coEvery { transactions.prepareDeposit(userWallet, any(), any()) } returns Either.Right(newBatch)
        every { transactions.build(newBatch, any()) } returns Either.Right(redirectedSteps)
        advanceClock(61.seconds)

        // Act
        val actual = session.verify(plan)

        // Assert
        val expectedPlan = plan.copy(
            batch = newBatch,
            transactions = redirectedSteps,
            preparedAt = plan.preparedAt + 61.seconds,
        )
        assertThat(actual).isEqualTo(EarnVerification.Changed(expectedPlan))
    }

    @Test
    fun `GIVEN fresh plan whose batch needs more gas than the fee WHEN verify THEN changed`() = runTest {
        // Arrange
        every { transactions.build(batch, any()) } returns Either.Right(COSTLIER_STEPS)
        val session = createSession()
        val plan = session.prepare(deposit, exactAmount, feeSelection).getOrNull() as VaultPlan

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Changed(plan))
        coVerify(exactly = 1) { transactions.prepareDeposit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN plan older than 60 s with the same gas above the fee WHEN verify THEN changed`() = runTest {
        // Arrange
        every { transactions.build(batch, any()) } returns Either.Right(COSTLIER_STEPS)
        val session = createSession()
        val plan = session.prepare(deposit, exactAmount, feeSelection).getOrNull() as VaultPlan
        val newBatch = verifiedDeposit(batchId = "batch-2")
        coEvery { transactions.prepareDeposit(userWallet, any(), any()) } returns Either.Right(newBatch)
        every { transactions.build(newBatch, any()) } returns Either.Right(COSTLIER_STEPS)
        advanceClock(61.seconds)

        // Act
        val actual = session.verify(plan)

        // Assert
        val expectedPlan = plan.copy(batch = newBatch, preparedAt = plan.preparedAt + 61.seconds)
        assertThat(actual).isEqualTo(EarnVerification.Changed(expectedPlan))
    }

    @Test
    fun `GIVEN custom fee below the batch gas WHEN verify THEN rejected with the required gas limit`() = runTest {
        // Arrange
        every { transactions.build(batch, any()) } returns Either.Right(COSTLIER_STEPS)
        val session = createSession()
        val customFee = feeSelection.copy(feeType = AnalyticsParam.FeeType.Custom)
        val plan = session.prepare(deposit, exactAmount, customFee).getOrNull()!!

        // Act
        val actual = session.verify(plan)

        // Assert
        val expected = EarnSessionError.Rejected(
            resourceReference(R.string.lending_error_gas_limit_too_low, wrappedList("250000")),
        )
        assertThat(actual).isEqualTo(EarnVerification.Rejected(expected))
    }

    @Test
    fun `GIVEN sent batch WHEN execute THEN depositing result with account and rate`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(deposit, exactAmount, feeSelection).getOrNull()!!
        val verified = (session.verify(plan) as EarnVerification.Verified).plan
        coEvery { sender.send(userWallet, currency.network, batch, steps) } returns Either.Right(
            listOf(
                VaultSentTransaction(type = EarnVaultStepType.APPROVE, txHash = "0xapprove"),
                VaultSentTransaction(type = EarnVaultStepType.DEPOSIT, txHash = "0xdeposit"),
            ),
        )

        // Act
        session.execute(verified).test {
            // Assert
            assertThat(awaitItem()).isEqualTo(EarnSigningStep.AwaitingConfirmation(null, DEPOSIT_TX))
            val sent = awaitItem() as EarnSigningStep.Sent
            assertThat(sent.ref.id).isEqualTo("0xdeposit")
            assertThat(sent.ref.productId).isEqualTo(params.productId)
            val done = awaitItem() as EarnSigningStep.Done
            assertThat(done.ref).isEqualTo(sent.ref)
            assertThat(done.result).isEqualTo(
                vaultDepositingResult(
                    amount = amount,
                    currency = currency,
                    info = VaultDepositResultInfo(
                        vaultName = state.market.name,
                        accountName = accountName,
                        rate = state.market.displayedRate()?.fraction,
                    ),
                ),
            )
            awaitComplete()
        }
        coVerify(exactly = 0) { vaultFetcher(any()) }
    }

    @Test
    fun `GIVEN sent batch WHEN execute THEN Signed and Submitted go out and the ref carries the deposit analytics`() =
        runTest {
            // Arrange
            coEvery { usdValuation.bucket(currency, amount) } returns "1K-5K"
            val session = createSession()
            val verified = verifiedPlan(session)
            coEvery { sender.send(userWallet, currency.network, batch, steps) } returns Either.Right(
                listOf(VaultSentTransaction(type = EarnVaultStepType.DEPOSIT, txHash = "0xdeposit")),
            )

            // Act
            val actual = session.execute(verified).toList()

            // Assert
            val expectedTx = EarnTxAnalytics(
                params = mapOf("Transaction Type" to "Deposit"),
                confirmedParams = mapOf("Amount Bucket" to "1K-5K"),
            )
            assertThat(actual.first()).isEqualTo(EarnSigningStep.AwaitingConfirmation(null, expectedTx))
            assertThat(actual.filterIsInstance<EarnSigningStep.Sent>().single().ref.analytics).isEqualTo(expectedTx)
            verifyOrder {
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionSigned("Vault", expectedTx).withOfferParams(OFFER_ANALYTICS),
                )
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionSubmitted("Vault", expectedTx).withOfferParams(OFFER_ANALYTICS),
                )
            }
            verify(exactly = 2) { analyticsEventHandler.send(any()) }
        }

    @Test
    fun `GIVEN market with unit lock WHEN deposit sent THEN units locked from the send`() = runTest {
        // Arrange
        val lockedBatch = batch.copy(market = state.market.copy(unitLock = 1.hours))
        coEvery { transactions.prepareDeposit(userWallet, any(), any()) } returns Either.Right(lockedBatch)
        every { transactions.build(lockedBatch, any()) } returns Either.Right(steps)
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, lockedBatch, steps) } returns Either.Right(
            listOf(VaultSentTransaction(type = EarnVaultStepType.DEPOSIT, txHash = "0xdeposit")),
        )

        // Act
        session.execute(verified).toList()

        // Assert
        val expected = mapOf(
            VaultDepositLockKey(state.market.id, state.address.orEmpty()) to VaultDepositLock(
                until = Instant.fromEpochMilliseconds(NOW_MILLIS) + 1.hours,
                txHash = "0xdeposit",
            ),
        )
        assertThat(depositLocks.locks.value).isEqualTo(expected)
    }

    @Test
    fun `GIVEN market without unit lock WHEN deposit sent THEN nothing locked`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, batch, steps) } returns Either.Right(
            listOf(VaultSentTransaction(type = EarnVaultStepType.DEPOSIT, txHash = "0xdeposit")),
        )

        // Act
        session.execute(verified).toList()

        // Assert
        assertThat(depositLocks.locks.value).isEmpty()
    }

    @Test
    fun `GIVEN the user declines signing WHEN execute THEN only Sign Cancelled goes out`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, batch, steps) } returns
            Either.Left(VaultSendError.Signing(SendTransactionError.UserCancelledError))

        // Act
        session.execute(verified).toList()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                EarnTxAnalyticsEvent.SignCancelled("Vault", DEPOSIT_TX).withOfferParams(OFFER_ANALYTICS),
            )
        }
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN the first step failed to broadcast WHEN execute THEN Signed and Failed with the step error code`() =
        runTest {
            // Arrange
            val session = createSession()
            val verified = verifiedPlan(session)
            coEvery { sender.send(userWallet, currency.network, batch, steps) } returns Either.Left(
                VaultSendError.StepFailed(
                    sent = emptyList(),
                    failedStep = EarnVaultStepType.DEPOSIT,
                    error = SendTransactionError.NetworkError(message = "nonce too low", code = null),
                ),
            )

            // Act
            session.execute(verified).toList()

            // Assert
            verifyOrder {
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionSigned("Vault", DEPOSIT_TX).withOfferParams(OFFER_ANALYTICS),
                )
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionFailed("Vault", DEPOSIT_TX, "NetworkError: null")
                        .withOfferParams(OFFER_ANALYTICS),
                )
            }
            verify(exactly = 2) { analyticsEventHandler.send(any()) }
        }

    @Test
    fun `GIVEN a step failed after others were sent WHEN execute THEN Signed and Failed with the step error code`() =
        runTest {
            // Arrange
            val session = createSession()
            val verified = verifiedPlan(session)
            coEvery { sender.send(userWallet, currency.network, batch, steps) } returns Either.Left(
                VaultSendError.StepFailed(
                    sent = listOf(VaultSentTransaction(type = EarnVaultStepType.APPROVE, txHash = "0xapprove")),
                    failedStep = EarnVaultStepType.DEPOSIT,
                    error = SendTransactionError.NetworkError(message = "nonce too low", code = null),
                ),
            )

            // Act
            session.execute(verified).toList()

            // Assert
            verifyOrder {
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionSigned("Vault", DEPOSIT_TX).withOfferParams(OFFER_ANALYTICS),
                )
                analyticsEventHandler.send(
                    EarnTxAnalyticsEvent.TransactionFailed("Vault", DEPOSIT_TX, "NetworkError: null")
                        .withOfferParams(OFFER_ANALYTICS),
                )
            }
            verify(exactly = 2) { analyticsEventHandler.send(any()) }
        }

    @Test
    fun `GIVEN the backend refused the signed batch WHEN execute THEN Signed and Failed go out`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, batch, steps) } returns Either.Left(VaultSendError.Refused)

        // Act
        session.execute(verified).toList()

        // Assert
        verifyOrder {
            analyticsEventHandler.send(
                EarnTxAnalyticsEvent.TransactionSigned("Vault", DEPOSIT_TX).withOfferParams(OFFER_ANALYTICS),
            )
            analyticsEventHandler.send(match { it is EarnTxAnalyticsEvent.TransactionFailed })
        }
        verify(exactly = 2) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN the signed batch got no answer WHEN execute THEN only Signed goes out`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, batch, steps) } returns
            Either.Left(VaultSendError.OutcomeUnknown(SendTransactionError.UnknownError()))

        // Act
        session.execute(verified).toList()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                EarnTxAnalyticsEvent.TransactionSigned("Vault", DEPOSIT_TX).withOfferParams(OFFER_ANALYTICS),
            )
        }
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN the batch failed before the signature WHEN execute THEN only Failed goes out`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, batch, steps) } returns Either.Left(
            VaultSendError.NotSent(error = SendTransactionError.UnknownError(), isSigned = false),
        )

        // Act
        session.execute(verified).toList()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(match { it is EarnTxAnalyticsEvent.TransactionFailed }) }
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN wrap and approve sent and deposit failed WHEN execute THEN partly sent with deposit texts`() =
        runTest {
            // Arrange
            val session = createSession()
            val verified = verifiedPlan(session)
            coEvery { sender.send(userWallet, currency.network, batch, steps) } returns Either.Left(
                VaultSendError.StepFailed(
                    sent = listOf(
                        VaultSentTransaction(type = EarnVaultStepType.WRAP, txHash = "0xwrap"),
                        VaultSentTransaction(type = EarnVaultStepType.APPROVE, txHash = "0xapprove"),
                    ),
                    failedStep = EarnVaultStepType.DEPOSIT,
                    error = SendTransactionError.NetworkError(message = "nonce too low", code = null),
                ),
            )

            // Act
            val actual = session.execute(verified).toList()

            // Assert
            assertThat(actual).containsExactly(
                EarnSigningStep.AwaitingConfirmation(null, DEPOSIT_TX),
                EarnSigningStep.PartlySent(
                    lastSentHash = "0xapprove",
                    title = resourceReference(R.string.common_something_went_wrong),
                    message = resourceReference(R.string.lending_deposit_failed_message),
                ),
            ).inOrder()
            coVerify(exactly = 1) { vaultFetcher(any()) }
        }

    @Test
    fun `GIVEN deposit failed with nothing sent WHEN execute THEN failed`() = runTest {
        // Arrange
        val session = createSession()
        val verified = verifiedPlan(session)
        coEvery { sender.send(userWallet, currency.network, batch, steps) } returns Either.Left(
            VaultSendError.StepFailed(
                sent = emptyList(),
                failedStep = EarnVaultStepType.APPROVE,
                error = SendTransactionError.NetworkError(message = "nonce too low", code = null),
            ),
        )

        // Act
        val actual = session.execute(verified).toList()

        // Assert
        assertThat(actual).hasSize(2)
        assertThat(actual[0]).isEqualTo(EarnSigningStep.AwaitingConfirmation(null, DEPOSIT_TX))
        assertThat((actual[1] as EarnSigningStep.Failed).error)
            .isInstanceOf(SendTransactionError.UnknownError::class.java)
        coVerify(exactly = 1) { vaultFetcher(any()) }
    }

    @Test
    fun `GIVEN no wallet address WHEN track THEN single unconfirmed status`() = runTest {
        // Arrange
        every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(state.copy(address = null)))

        // Act
        val actual = createSession().track(refOf("0xdeposit")).toList()

        // Assert
        assertThat(actual).containsExactly(EarnTxStatus(TxInfo.TransactionStatus.Unconfirmed))
        verify(exactly = 0) { txTracking.track(any()) }
    }

    @Test
    fun `GIVEN signing cancelled WHEN execute THEN failed with signing error`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(deposit, exactAmount, feeSelection).getOrNull()!!
        val verified = (session.verify(plan) as EarnVerification.Verified).plan
        val error = SendTransactionError.UserCancelledError
        coEvery { sender.send(userWallet, currency.network, batch, steps) } returns Either.Left(
            VaultSendError.Signing(error),
        )

        // Act
        session.execute(verified).test {
            // Assert
            assertThat(awaitItem()).isEqualTo(EarnSigningStep.AwaitingConfirmation(null, DEPOSIT_TX))
            assertThat(awaitItem()).isEqualTo(EarnSigningStep.Failed(error))
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN toggle off WHEN prepare THEN failed`() = runTest {
        // Arrange
        every { toggles.isGauntletVaultEnabled } returns false

        // Act
        val actual = createSession().prepare(deposit, exactAmount, feeSelection)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(EarnSessionError.Failed()))
    }

    @Test
    fun `GIVEN withdraw action without position WHEN load fee THEN unknown error`() = runTest {
        // Act
        val actual = createSession().loadFee(Withdraw(), exactAmount)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(GetFeeError.UnknownError))
    }

    @Test
    fun `GIVEN fee loaded for amount WHEN prepare same amount THEN backend prepared once`() = runTest {
        // Arrange
        val session = createSession()
        coEvery { fees.levels(userWallet, currency, steps) } returns Either.Right(
            TransactionFee.Single(fee),
        )

        // Act
        session.loadFee(deposit, exactAmount)
        session.prepare(deposit, exactAmount, feeSelection)

        // Assert
        coVerify(exactly = 1) { transactions.prepareDeposit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN deposit WHEN load fee THEN batch built with a fee that takes the step gas limits`() = runTest {
        // Arrange
        val builtFee = slot<Fee.Ethereum>()
        every { transactions.build(batch, capture(builtFee)) } returns Either.Right(steps)
        coEvery { fees.levels(userWallet, currency, steps) } returns Either.Right(TransactionFee.Single(fee))

        // Act
        createSession().loadFee(deposit, exactAmount)

        // Assert
        assertThat(builtFee.captured.withGasLimit(BigInteger.valueOf(180_000))?.gasLimit)
            .isEqualTo(BigInteger.valueOf(180_000))
    }

    @Test
    fun `GIVEN market loaded WHEN how it works requested THEN sheet built from the market`() = runTest {
        // Act
        val actual = createSession().howItWorks()

        // Assert
        assertThat(actual).isEqualTo(vaultHowItWorks(state.market))
    }

    @Test
    fun `GIVEN market named with the symbol WHEN title requested THEN vault title without the symbol`() = runTest {
        // Arrange
        val named = state.copy(market = state.market.copy(name = "ETH Enhanced Yield"))
        every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(named))

        // Act
        val actual = createSession().title()

        // Assert
        assertThat(actual).isEqualTo(resourceReference(R.string.earn_vault_info_title, wrappedList("Enhanced Yield")))
    }

    @Test
    fun `GIVEN market missing WHEN title requested THEN no title`() = runTest {
        // Arrange
        every { vaultSupplier(userWallet.walletId) } returns flowOf(VaultSnapshot(emptyMap(), StatusSource.ACTUAL))

        // Act
        val actual = createSession().title()

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN market missing WHEN how it works requested THEN no sheet`() = runTest {
        // Arrange
        every { vaultSupplier(userWallet.walletId) } returns flowOf(VaultSnapshot(emptyMap(), StatusSource.ACTUAL))

        // Act
        val actual = createSession().howItWorks()

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN amount plus fee above balance WHEN verify THEN insufficient balance`() = runTest {
        // Arrange
        val session = createSession()
        val plan = session.prepare(deposit, EarnAmount.Exact(state.balance!!), feeSelection).getOrNull()!!

        // Act
        val actual = session.verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Rejected(EarnSessionError.InsufficientBalance))
    }

    @Test
    fun `GIVEN backend rejects full balance WHEN load fee THEN fee priced from the minimum amount batch`() = runTest {
        // Arrange
        val balance = state.balance!!
        val minimum = BigDecimal("0.01")
        val minimumBatch = verifiedDeposit(batchId = "batch-minimum")
        val minimumSteps = listOf(createStepTransaction(type = EarnVaultStepType.DEPOSIT, gasLimit = 170_000))
        coEvery { transactions.prepareDeposit(userWallet, any(), balance) } returns Either.Left(
            VaultTxError.Backend(EarnVaultError.InsufficientBalance),
        )
        coEvery { transactions.prepareDeposit(userWallet, any(), minimum) } returns Either.Right(minimumBatch)
        every { transactions.build(minimumBatch, any()) } returns Either.Right(minimumSteps)
        coEvery { fees.levels(userWallet, currency, minimumSteps, GAS_MARGIN) } returns Either.Right(
            TransactionFee.Single(fee),
        )

        // Act
        val actual = createSession().loadFee(deposit, EarnAmount.Exact(balance))

        // Assert
        assertThat(actual).isEqualTo(Either.Right(TransactionFee.Single(fee)))
        coVerify(exactly = 1) { transactions.prepareDeposit(userWallet, any(), minimum) }
    }

    @Test
    fun `GIVEN fee priced from the minimum amount batch WHEN prepare minimum amount THEN backend prepared again`() =
        runTest {
            // Arrange
            val balance = state.balance!!
            val minimum = BigDecimal("0.01")
            val session = createSession()
            coEvery { transactions.prepareDeposit(userWallet, any(), balance) } returns Either.Left(
                VaultTxError.Backend(EarnVaultError.InsufficientBalance),
            )
            coEvery { fees.levels(userWallet, currency, steps, GAS_MARGIN) } returns Either.Right(
                TransactionFee.Single(fee),
            )
            session.loadFee(deposit, EarnAmount.Exact(balance))

            // Act
            session.prepare(deposit, EarnAmount.Exact(minimum), feeSelection)

            // Assert
            coVerify(exactly = 2) { transactions.prepareDeposit(userWallet, any(), minimum) }
        }

    @Test
    fun `GIVEN entire balance deposit WHEN load fee THEN priced from half the balance with a gas margin`() = runTest {
        // Arrange
        val balance = state.balance!!
        val half = balance.divide(BigDecimal(2)).setScale(currency.decimals, RoundingMode.DOWN)
        val halfBatch = verifiedDeposit(batchId = "batch-half")
        val halfSteps = listOf(createStepTransaction(type = EarnVaultStepType.DEPOSIT, gasLimit = 170_000))
        coEvery { transactions.prepareDeposit(userWallet, any(), half) } returns Either.Right(halfBatch)
        every { transactions.build(halfBatch, any()) } returns Either.Right(halfSteps)
        coEvery { fees.levels(userWallet, currency, halfSteps, GAS_MARGIN) } returns Either.Right(
            TransactionFee.Single(fee),
        )

        // Act
        val actual = createSession().loadFee(deposit, EarnAmount.Entire)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(TransactionFee.Single(fee)))
        coVerify(exactly = 0) { transactions.prepareDeposit(userWallet, any(), balance) }
    }

    @Test
    fun `GIVEN entire balance deposit and half below minimum WHEN load fee THEN priced from the minimum`() =
        runTest {
            // Arrange
            val minimum = state.balance!!.multiply(BigDecimal("0.9"))
            val minimumBatch = verifiedDeposit(batchId = "batch-minimum")
            val minimumSteps = listOf(createStepTransaction(type = EarnVaultStepType.DEPOSIT, gasLimit = 170_000))
            coEvery { minDeposit.of(userWallet.walletId, currency) } returns minimum
            coEvery { transactions.prepareDeposit(userWallet, any(), minimum) } returns Either.Right(minimumBatch)
            every { transactions.build(minimumBatch, any()) } returns Either.Right(minimumSteps)
            coEvery { fees.levels(userWallet, currency, minimumSteps, GAS_MARGIN) } returns Either.Right(
                TransactionFee.Single(fee),
            )

            // Act
            val actual = createSession().loadFee(deposit, EarnAmount.Entire)

            // Assert
            assertThat(actual).isEqualTo(Either.Right(TransactionFee.Single(fee)))
            coVerify(exactly = 1) { transactions.prepareDeposit(any(), any(), any()) }
        }

    @Test
    fun `GIVEN entire balance deposit and half rejected WHEN load fee THEN priced from the minimum`() = runTest {
        // Arrange
        val half = state.balance!!.divide(BigDecimal(2)).setScale(currency.decimals, RoundingMode.DOWN)
        val minimum = BigDecimal("0.01")
        val minimumBatch = verifiedDeposit(batchId = "batch-minimum")
        val minimumSteps = listOf(createStepTransaction(type = EarnVaultStepType.DEPOSIT, gasLimit = 170_000))
        coEvery { transactions.prepareDeposit(userWallet, any(), half) } returns Either.Left(
            VaultTxError.Backend(EarnVaultError.InsufficientBalance),
        )
        coEvery { transactions.prepareDeposit(userWallet, any(), minimum) } returns Either.Right(minimumBatch)
        every { transactions.build(minimumBatch, any()) } returns Either.Right(minimumSteps)
        coEvery { fees.levels(userWallet, currency, minimumSteps, GAS_MARGIN) } returns Either.Right(
            TransactionFee.Single(fee),
        )

        // Act
        val actual = createSession().loadFee(deposit, EarnAmount.Entire)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(TransactionFee.Single(fee)))
    }

    @Test
    fun `GIVEN entire balance deposit and no minimum WHEN load fee THEN half the balance is prepared`() = runTest {
        // Arrange
        val half = state.balance!!.divide(BigDecimal(2)).setScale(currency.decimals, RoundingMode.DOWN)
        coEvery { minDeposit.of(userWallet.walletId, currency) } returns null
        coEvery { fees.levels(userWallet, currency, steps, GAS_MARGIN) } returns Either.Right(TransactionFee.Single(fee))

        // Act
        val actual = createSession().loadFee(deposit, EarnAmount.Entire)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(TransactionFee.Single(fee)))
        coVerify(exactly = 1) { transactions.prepareDeposit(userWallet, any(), half) }
    }

    @Test
    fun `GIVEN exact deposit WHEN load fee THEN the exact amount is prepared, not the minimum`() = runTest {
        // Arrange
        coEvery { fees.levels(userWallet, currency, steps) } returns Either.Right(TransactionFee.Single(fee))

        // Act
        createSession().loadFee(deposit, exactAmount)

        // Assert
        coVerify(exactly = 1) { transactions.prepareDeposit(userWallet, any(), amount) }
        coVerify(exactly = 0) { minDeposit.of(any(), any()) }
    }

    @Test
    fun `GIVEN backend rejects full balance and no minimum WHEN load fee THEN unknown error`() = runTest {
        // Arrange
        val balance = state.balance!!
        coEvery { minDeposit.of(userWallet.walletId, currency) } returns null
        coEvery { transactions.prepareDeposit(userWallet, any(), balance) } returns Either.Left(
            VaultTxError.Backend(EarnVaultError.InsufficientBalance),
        )

        // Act
        val actual = createSession().loadFee(deposit, EarnAmount.Exact(balance))

        // Assert
        assertThat(actual).isEqualTo(Either.Left(GetFeeError.UnknownError))
        coVerify(exactly = 1) { transactions.prepareDeposit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN deposit WHEN max amount THEN positions not refreshed`() = runTest {
        // Act
        createSession().maxAmount(deposit)

        // Assert
        coVerify(exactly = 0) { vaultFetcher(any()) }
    }

    private suspend fun verifiedPlan(session: VaultSession): VerifiedPlan {
        val plan = session.prepare(deposit, exactAmount, feeSelection).getOrNull()!!
        return (session.verify(plan) as EarnVerification.Verified).plan
    }

    private fun refOf(hash: String) = EarnTxRef(
        version = 1,
        productId = params.productId,
        id = hash,
        userWalletId = userWallet.walletId,
        currencyId = currency.id,
        createdAt = now,
        analytics = DEPOSIT_TX,
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LockNotice {

        @BeforeAll
        fun mockDurationFormat() {
            mockkObject(VaultDurationFormat)
            listOf(1.hours, 30.minutes).forEach { duration ->
                every { VaultDurationFormat.format(duration) } returns duration.toString()
            }
        }

        @AfterAll
        fun unmockDurationFormat() {
            unmockkObject(VaultDurationFormat)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN unit lock WHEN prepare deposit THEN notice tells when withdrawals open`(model: LockNoticeModel) =
            runTest {
                // Arrange
                val lockedState = state.copy(market = state.market.copy(unitLock = model.unitLock))
                every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(lockedState))

                // Act
                val plan = createSession().prepare(deposit, exactAmount, feeSelection).getOrNull()!!

                // Assert
                assertThat(plan.notice).isEqualTo(model.expected)
            }

        private fun provideTestModels() = listOf(
            LockNoticeModel(unitLock = Duration.ZERO, expected = null),
            LockNoticeModel(
                unitLock = 1.hours,
                expected = resourceReference(R.string.earn_vault_withdraw_after_deposit, wrappedList("1h")),
            ),
            LockNoticeModel(
                unitLock = 30.minutes,
                expected = resourceReference(R.string.earn_vault_withdraw_after_deposit, wrappedList("30m")),
            ),
        )
    }

    internal data class LockNoticeModel(val unitLock: Duration, val expected: TextReference?)

    private companion object {
        val GAS_MARGIN: BigInteger = BigInteger.valueOf(1_000)

        /** 250 000 gas, above the 240 000 of the test fee */
        val COSTLIER_STEPS = listOf(
            createStepTransaction(type = EarnVaultStepType.APPROVE, gasLimit = 60_000),
            createStepTransaction(type = EarnVaultStepType.DEPOSIT, gasLimit = 190_000),
        )
    }
}