package com.tangem.domain.polymarket.interactor

import arrow.core.left
import arrow.core.nonEmptyListOf
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.core.error.DataError
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.FakePredictionWithdrawalStore
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.PolymarketDepositWalletLock.Busy
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.PolymarketRedeemRepository
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.SchedulerClock
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketRedeemError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionClaimBatch
import com.tangem.domain.polymarket.model.PredictionClaimReceipt
import com.tangem.domain.polymarket.model.PredictionClaimState
import com.tangem.domain.polymarket.model.PredictionRedeemCalls
import com.tangem.domain.polymarket.redeem.PredictionRedeemCallValidator
import com.tangem.domain.polymarket.sessionkey.FakePolymarketPendingAuthorizationStore
import com.tangem.domain.polymarket.sessionkey.createPendingAuthorization
import com.tangem.domain.polymarket.signing.PolymarketTypedDataSigner
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.time.Clock
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger
import java.time.Instant
import kotlin.time.Duration.Companion.minutes

internal class SubmitPredictionClaimInteractorTest {

    private val pendingAuthorizations = FakePolymarketPendingAuthorizationStore()
    private val redeemRepository: PolymarketRedeemRepository = mockk()
    private val polymarketRepository: PolymarketRepository = mockk()
    private val positionsRepository: PolymarketPositionsRepository = mockk()
    private val signer: PolymarketTypedDataSigner = mockk()
    private var nowMillis = NOW_MILLIS
    private val depositWalletLock = PolymarketDepositWalletLock(
        pendingAuthorizations = pendingAuthorizations,
        withdrawals = FakePredictionWithdrawalStore(),
        appScope = TestScope(),
        clock = Clock.systemUTC(),
    )

    private val interactor = SubmitPredictionClaimInteractor(
        redeemRepository = redeemRepository,
        polymarketRepository = polymarketRepository,
        positionsRepository = positionsRepository,
        signer = signer,
        depositWalletLock = depositWalletLock,
        currentTimeMillis = { nowMillis },
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(redeemRepository, polymarketRepository, positionsRepository, signer)
        nowMillis = NOW_MILLIS
        coEvery { redeemRepository.getCalls(any(), any(), any()) } returns CALLS.right()
        coEvery { polymarketRepository.getRelayerNonce(any()) } returns BigInteger.valueOf(9).right()
        coEvery { signer.signRelayedBatch(any(), any()) } returns SIGNATURE.right()
        coEvery { redeemRepository.submit(any(), any()) } returns receipt(PredictionClaimState.CONFIRMED).right()
    }

    @Test
    fun `GIVEN the submit answers CONFIRMED WHEN claimed THEN the receipt is returned without polling`() =
        runTest {
            // Arrange
            val params = params()

            // Act
            val actual = interactor.claim(params)

            // Assert
            assertThat(actual).isEqualTo(receipt(PredictionClaimState.CONFIRMED).right())
            coVerify(exactly = 0) { redeemRepository.getState(any(), any()) }
        }

    @Test
    fun `GIVEN two redeem calls WHEN signed and submitted THEN both travel verbatim and in order`() = runTest {
        // Arrange
        val batch = slot<PredictionClaimBatch>()
        coEvery { redeemRepository.getCalls(any(), any(), any()) } returns
            PredictionRedeemCalls(version = PolymarketMarketVersion.V2, calls = nonEmptyListOf(V2_CALL_NO, V2_CALL_YES)).right()
        coEvery { redeemRepository.submit(any(), capture(batch)) } returns
            receipt(PredictionClaimState.CONFIRMED).right()

        // Act
        interactor.claim(params(version = PolymarketMarketVersion.V2))

        // Assert
        coVerify {
            signer.signRelayedBatch(
                USER_WALLET_ID,
                match { it.calls.toList() == listOf(V2_CALL_NO, V2_CALL_YES) && it.depositWalletAddress == DEPOSIT_WALLET },
            )
        }
        assertThat(batch.captured.calls).containsExactly(V2_CALL_NO, V2_CALL_YES).inOrder()
    }

    @Test
    fun `GIVEN the call lookup refuses an unlinked wallet WHEN claimed THEN it fails as not authorized and nothing is signed`() =
        runTest {
            // Arrange
            coEvery { redeemRepository.getCalls(any(), any(), any()) } returns
                PolymarketRedeemError.WalletNotAuthorized.left()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.WalletNotAuthorized.left())
            coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
        }

    @Test
    fun `GIVEN the submit refuses an unlinked wallet WHEN claimed THEN the signed batch is returned after one signature`() =
        runTest {
            // Arrange
            val submitted = slot<PredictionClaimBatch>()
            coEvery { redeemRepository.submit(any(), capture(submitted)) } returns
                PolymarketRedeemError.WalletNotAuthorized.left()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.SignedNotAuthorized(submitted.captured).left())
            coVerify(exactly = 1) { signer.signRelayedBatch(any(), any()) }
        }

    @Test
    fun `GIVEN a signed batch WHEN resubmitted THEN the same batch is sent and nothing is signed`() = runTest {
        // Arrange
        val batch = signedBatch()

        // Act
        val actual = interactor.resubmit(params(), batch)

        // Assert
        assertThat(actual).isEqualTo(receipt(PredictionClaimState.CONFIRMED).right())
        coVerify(exactly = 1) { redeemRepository.submit(WALLET_ID, batch) }
        coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
        coVerify(exactly = 0) { redeemRepository.getCalls(any(), any(), any()) }
    }

    @Test
    fun `GIVEN a signed batch in progress WHEN resubmitted THEN the polled receipt is returned`() = runTest {
        // Arrange
        coEvery { redeemRepository.submit(any(), any()) } returns receipt(PredictionClaimState.IN_PROGRESS).right()
        coEvery { redeemRepository.getState(any(), any()) } returns receipt(PredictionClaimState.CONFIRMED).right()

        // Act
        val actual = interactor.resubmit(params(), signedBatch())

        // Assert
        assertThat(actual).isEqualTo(receipt(PredictionClaimState.CONFIRMED).right())
    }

    @Test
    fun `GIVEN an expired batch WHEN resubmitted THEN Expired is raised and nothing is submitted`() = runTest {
        // Arrange
        val batch = signedBatch(deadline = (NOW_MILLIS / 1000 - 1).toString())

        // Act
        val actual = interactor.resubmit(params(), batch)

        // Assert
        assertThat(actual).isEqualTo(PredictionClaimFailure.Expired.left())
        coVerify(exactly = 0) { redeemRepository.submit(any(), any()) }
        coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
    }

    @Test
    fun `GIVEN the submit refuses an unlinked wallet again WHEN resubmitted THEN the same batch is returned`() =
        runTest {
            // Arrange
            val batch = signedBatch()
            coEvery { redeemRepository.submit(any(), any()) } returns PolymarketRedeemError.WalletNotAuthorized.left()

            // Act
            val actual = interactor.resubmit(params(), batch)

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.SignedNotAuthorized(batch).left())
            coVerify(exactly = 1) { redeemRepository.submit(WALLET_ID, batch) }
        }

    @Test
    fun `GIVEN the connection is lost WHEN resubmitted THEN the same batch is sent once more`() = runTest {
        // Arrange
        val batch = signedBatch()
        coEvery { redeemRepository.submit(any(), any()) } returnsMany listOf(
            PolymarketRedeemError.Network.left(),
            receipt(PredictionClaimState.CONFIRMED).right(),
        )

        // Act
        val actual = interactor.resubmit(params(), batch)

        // Assert
        assertThat(actual).isEqualTo(receipt(PredictionClaimState.CONFIRMED).right())
        coVerify(exactly = 2) { redeemRepository.submit(WALLET_ID, batch) }
    }

    @Test
    fun `GIVEN a session key operation holds the wallet WHEN resubmitted THEN WalletBusy and nothing is submitted`() =
        runTest {
            // Arrange
            val operating = CompletableDeferred<Unit>()
            launch { depositWalletLock.withSessionKeyOperation(USER_WALLET_ID) { operating.await() } }
            runCurrent()

            // Act
            val actual = interactor.resubmit(params(), signedBatch())

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.WalletBusy(Busy.FAST_TRADING_CHANGE).left())
            coVerify(exactly = 0) { redeemRepository.submit(any(), any()) }
            operating.complete(Unit)
        }

    @Test
    fun `GIVEN served calls that do not redeem the position WHEN claimed THEN nothing is signed and they are refused`() =
        runTest {
            // Arrange
            coEvery { redeemRepository.getCalls(any(), any(), any()) } returns
                PredictionRedeemCalls(version = PolymarketMarketVersion.V1, calls = nonEmptyListOf(V2_CALL_YES)).right()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(
                PredictionClaimFailure.CallRejected(PredictionRedeemCallValidator.Rejection.Target(0)).left(),
            )
            coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
        }

    @Test
    fun `GIVEN a position without a version WHEN claimed THEN it is read again and the fresh version decides`() =
        runTest {
            // Arrange
            coEvery { positionsRepository.getPosition(any(), any()) } returns
                mockk<PolymarketPosition.Open> { every { version } returns PolymarketMarketVersion.V1 }.right()

            // Act
            val actual = interactor.claim(params(version = null))

            // Assert
            assertThat(actual).isEqualTo(receipt(PredictionClaimState.CONFIRMED).right())
            coVerify(exactly = 1) {
                positionsRepository.getPosition(
                    addresses = match { it.ownerAddress == OWNER && it.depositWalletAddress == DEPOSIT_WALLET },
                    id = PolymarketPositionId(conditionId = CONDITION_ID, assetId = ASSET_ID),
                )
            }
        }

    @Test
    fun `GIVEN a position still without a version WHEN claimed THEN nothing is signed`() = runTest {
        // Arrange
        coEvery { positionsRepository.getPosition(any(), any()) } returns
            mockk<PolymarketPosition.Open> { every { version } returns null }.right()

        // Act
        val actual = interactor.claim(params(version = null))

        // Assert
        assertThat(actual).isEqualTo(
            PredictionClaimFailure.VersionUnavailable(detail = "Position has no market version").left(),
        )
        coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
    }

    @Test
    fun `GIVEN a version-less position and nothing to redeem WHEN claimed THEN the lookup answer wins`() = runTest {
        // Arrange
        coEvery { redeemRepository.getCalls(any(), any(), any()) } returns
            PolymarketRedeemError.NothingToRedeem(detail = "redeemed").left()

        // Act
        val actual = interactor.claim(params(version = null))

        // Assert
        assertThat(actual).isEqualTo(PredictionClaimFailure.NothingToRedeem(detail = "redeemed").left())
        coVerify(exactly = 0) { positionsRepository.getPosition(any(), any()) }
    }

    @Test
    fun `GIVEN a stale position version WHEN the lookup serves another THEN the position is read again and decides`() =
        runTest {
            // Arrange
            coEvery { redeemRepository.getCalls(any(), any(), any()) } returns
                PredictionRedeemCalls(version = PolymarketMarketVersion.V2, calls = nonEmptyListOf(V2_CALL_YES)).right()
            coEvery { positionsRepository.getPosition(any(), any()) } returns
                mockk<PolymarketPosition.Open> { every { version } returns PolymarketMarketVersion.V2 }.right()

            // Act
            val actual = interactor.claim(params(version = PolymarketMarketVersion.V1))

            // Assert
            assertThat(actual).isEqualTo(receipt(PredictionClaimState.CONFIRMED).right())
            coVerify(exactly = 1) { positionsRepository.getPosition(any(), any()) }
        }

    @Test
    fun `GIVEN an unknown market version WHEN claimed THEN the calls are refused before signing`() = runTest {
        // Arrange
        coEvery { positionsRepository.getPosition(any(), any()) } returns
            mockk<PolymarketPosition.Open> { every { version } returns PolymarketMarketVersion.UNKNOWN }.right()

        // Act
        val actual = interactor.claim(params(version = PolymarketMarketVersion.UNKNOWN))

        // Assert
        assertThat(actual).isEqualTo(
            PredictionClaimFailure.CallRejected(PredictionRedeemCallValidator.Rejection.UnsupportedVersion).left(),
        )
        coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
    }

    @Test
    fun `GIVEN nothing to redeem WHEN claimed THEN nothing is signed and NothingToRedeem is raised`() = runTest {
        // Arrange
        coEvery { redeemRepository.getCalls(any(), any(), any()) } returns
            PolymarketRedeemError.NothingToRedeem(detail = "already redeemed").left()

        // Act
        val actual = interactor.claim(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionClaimFailure.NothingToRedeem(detail = "already redeemed").left())
        coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
    }

    @Test
    fun `GIVEN the call lookup fails WHEN claimed THEN nothing is signed and CallUnavailable is raised`() =
        runTest {
            // Arrange
            coEvery { redeemRepository.getCalls(any(), any(), any()) } returns
                PolymarketRedeemError.NotFound.left()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.CallUnavailable.left())
            coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
        }

    @Test
    fun `GIVEN the nonce is unavailable WHEN claimed THEN nothing is signed and NonceUnavailable is raised`() =
        runTest {
            // Arrange
            coEvery { polymarketRepository.getRelayerNonce(any()) } returns
                DataError.NetworkError.NoInternetConnection().left()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.NonceUnavailable.left())
            coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
        }

    @Test
    fun `GIVEN a session key operation holds the wallet WHEN claimed THEN WalletBusy and nothing is read or signed`() =
        runTest {
            // Arrange
            val operating = CompletableDeferred<Unit>()
            launch { depositWalletLock.withSessionKeyOperation(USER_WALLET_ID) { operating.await() } }
            runCurrent()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.WalletBusy(Busy.FAST_TRADING_CHANGE).left())
            coVerify(exactly = 0) { polymarketRepository.getRelayerNonce(any()) }
            coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
            coVerify(exactly = 0) { redeemRepository.submit(any(), any()) }
            operating.complete(Unit)
        }

    @Test
    fun `GIVEN an executable pending authorization WHEN claimed THEN WalletBusy and nothing is read or signed`() =
        runTest {
            // Arrange
            pendingAuthorizations.store(USER_WALLET_ID, createPendingAuthorization())

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.WalletBusy(Busy.FAST_TRADING_CHANGE).left())
            coVerify(exactly = 0) { polymarketRepository.getRelayerNonce(any()) }
            coVerify(exactly = 0) { signer.signRelayedBatch(any(), any()) }
            coVerify(exactly = 0) { redeemRepository.submit(any(), any()) }
        }

    @Test
    fun `GIVEN the user cancels the signature WHEN claimed THEN nothing is submitted and the cause survives`() =
        runTest {
            // Arrange
            coEvery { signer.signRelayedBatch(any(), any()) } returns PolymarketSigningError.UserCancelled.left()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual)
                .isEqualTo(PredictionClaimFailure.SigningFailed(PolymarketSigningError.UserCancelled).left())
            coVerify(exactly = 0) { redeemRepository.submit(any(), any()) }
        }

    @Test
    fun `GIVEN the server time differs from the phone WHEN claimed THEN the batch deadline is ten minutes past the server time`() =
        runTest {
            // Arrange
            nowMillis = SERVER_MILLIS

            // Act
            interactor.claim(params())

            // Assert
            coVerify(exactly = 1) {
                signer.signRelayedBatch(USER_WALLET_ID, match { it.deadline == (SERVER_MILLIS / 1000 + 600).toString() })
            }
        }

    @Test
    fun `GIVEN the signature takes longer than the deadline window WHEN claimed THEN nothing is submitted and Expired is raised`() =
        runTest {
            // Arrange
            coEvery { signer.signRelayedBatch(any(), any()) } coAnswers {
                nowMillis += 11.minutes.inWholeMilliseconds
                SIGNATURE.right()
            }

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.Expired.left())
            coVerify(exactly = 0) { redeemRepository.submit(any(), any()) }
        }

    @Test
    fun `GIVEN the relayer refuses WHEN claimed THEN the rejection is raised with its cause`() = runTest {
        // Arrange
        val rejection = PolymarketRedeemError.RelayerRejected(detail = "position is not redeemable")
        coEvery { redeemRepository.submit(any(), any()) } returns rejection.left()

        // Act
        val actual = interactor.claim(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionClaimFailure.Rejected(rejection).left())
        coVerify(exactly = 1) { redeemRepository.submit(any(), any()) }
    }

    @Test
    fun `GIVEN the submit loses the connection WHEN it is sent again THEN the second attempt settles it`() =
        runTest {
            // Arrange
            coEvery { redeemRepository.submit(any(), any()) } returnsMany listOf(
                PolymarketRedeemError.Network.left(),
                receipt(PredictionClaimState.CONFIRMED).right(),
            )

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(receipt(PredictionClaimState.CONFIRMED).right())
            coVerify(exactly = 2) { redeemRepository.submit(any(), any()) }
        }

    @Test
    fun `GIVEN the connection fails twice WHEN claimed THEN it is Unconfirmed and not sent a third time`() = runTest {
        // Arrange
        coEvery { redeemRepository.submit(any(), any()) } returns PolymarketRedeemError.Network.left()

        // Act
        val actual = interactor.claim(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionClaimFailure.Unconfirmed(receipt = null).left())
        coVerify(exactly = 2) { redeemRepository.submit(any(), any()) }
    }

    @Test
    fun `GIVEN the connection is lost and the retry is rejected WHEN claimed THEN it is Unconfirmed`() = runTest {
        // Arrange
        coEvery { redeemRepository.submit(any(), any()) } returnsMany listOf(
            PolymarketRedeemError.Network.left(),
            PolymarketRedeemError.RelayerRejected(detail = "nonce already used").left(),
        )

        // Act
        val actual = interactor.claim(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionClaimFailure.Unconfirmed(receipt = null).left())
        coVerify(exactly = 2) { redeemRepository.submit(any(), any()) }
    }

    @Test
    fun `GIVEN the connection is lost and the retry refuses an unlinked wallet WHEN claimed THEN the signed batch is returned`() =
        runTest {
            // Arrange
            val submitted = slot<PredictionClaimBatch>()
            coEvery { redeemRepository.submit(any(), capture(submitted)) } returnsMany listOf(
                PolymarketRedeemError.Network.left(),
                PolymarketRedeemError.WalletNotAuthorized.left(),
            )

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.SignedNotAuthorized(submitted.captured).left())
        }

    @Test
    fun `GIVEN the device is offline WHEN claimed THEN it is rejected and not sent again`() = runTest {
        // Arrange
        coEvery { redeemRepository.submit(any(), any()) } returns PolymarketRedeemError.NoConnection.left()

        // Act
        val actual = interactor.claim(params())

        // Assert
        assertThat(actual).isEqualTo(PredictionClaimFailure.Rejected(PolymarketRedeemError.NoConnection).left())
        coVerify(exactly = 1) { redeemRepository.submit(any(), any()) }
    }

    @Test
    fun `GIVEN the submit answers IN_PROGRESS WHEN polled to CONFIRMED THEN the settled receipt is returned`() =
        runTest {
            // Arrange
            coEvery { redeemRepository.submit(any(), any()) } returns
                receipt(PredictionClaimState.IN_PROGRESS).right()
            coEvery { redeemRepository.getState(any(), any()) } returnsMany listOf(
                receipt(PredictionClaimState.IN_PROGRESS).right(),
                receipt(PredictionClaimState.CONFIRMED).right(),
            )

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(receipt(PredictionClaimState.CONFIRMED).right())
        }

    @Test
    fun `GIVEN the claim lands as FAILED WHEN polled THEN Failed carries the receipt`() = runTest {
        // Arrange
        coEvery { redeemRepository.submit(any(), any()) } returns receipt(PredictionClaimState.IN_PROGRESS).right()
        coEvery { redeemRepository.getState(any(), any()) } returns receipt(PredictionClaimState.FAILED).right()

        // Act
        val actual = interactor.claim(params())

        // Assert
        assertThat(actual)
            .isEqualTo(PredictionClaimFailure.Failed(receipt(PredictionClaimState.FAILED)).left())
    }

    @Test
    fun `GIVEN polling never settles WHEN the attempts run out THEN Unconfirmed carries the last receipt`() =
        runTest {
            // Arrange
            coEvery { redeemRepository.submit(any(), any()) } returns
                receipt(PredictionClaimState.IN_PROGRESS).right()
            coEvery { redeemRepository.getState(any(), any()) } returns
                receipt(PredictionClaimState.IN_PROGRESS).right()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual)
                .isEqualTo(PredictionClaimFailure.Unconfirmed(receipt(PredictionClaimState.IN_PROGRESS)).left())
            coVerify(exactly = 20) { redeemRepository.getState(WALLET_ID, TX_ID) }
        }

    @Test
    fun `GIVEN the poll answers that the claim is unknown WHEN it is read THEN the polling stops and the claim is Unconfirmed`() =
        runTest {
            // Arrange
            coEvery { redeemRepository.submit(any(), any()) } returns
                receipt(PredictionClaimState.IN_PROGRESS).right()
            coEvery { redeemRepository.getState(any(), any()) } returns PolymarketRedeemError.NotFound.left()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual)
                .isEqualTo(PredictionClaimFailure.Unconfirmed(receipt(PredictionClaimState.IN_PROGRESS)).left())
            coVerify(exactly = 1) { redeemRepository.getState(any(), any()) }
        }

    @Test
    fun `GIVEN the poll is unauthorized WHEN it is read THEN the polling stops and the claim is Unconfirmed`() = runTest {
        // Arrange
        coEvery { redeemRepository.submit(any(), any()) } returns receipt(PredictionClaimState.IN_PROGRESS).right()
        coEvery { redeemRepository.getState(any(), any()) } returns PolymarketRedeemError.Unauthorized.left()

        // Act
        val actual = interactor.claim(params())

        // Assert
        assertThat(actual)
            .isEqualTo(PredictionClaimFailure.Unconfirmed(receipt(PredictionClaimState.IN_PROGRESS)).left())
        coVerify(exactly = 1) { redeemRepository.getState(any(), any()) }
    }

    @Test
    fun `GIVEN a poll read fails WHEN the next one settles THEN the failure does not end the polling`() =
        runTest {
            // Arrange
            coEvery { redeemRepository.submit(any(), any()) } returns
                receipt(PredictionClaimState.IN_PROGRESS).right()
            coEvery { redeemRepository.getState(any(), any()) } returnsMany listOf(
                PolymarketRedeemError.Network.left(),
                receipt(PredictionClaimState.CONFIRMED).right(),
            )

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(receipt(PredictionClaimState.CONFIRMED).right())
        }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DepositWalletHold {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the first answered submit fails WHEN claimed THEN only a refusal frees the wallet`(
            model: SubmitErrorModel,
        ) = runTest {
            // Arrange
            val lock = lock()
            val interactor = interactorOn(lock)
            coEvery { redeemRepository.submit(any(), any()) } returns model.error.left()

            // Act
            interactor.claim(params())

            // Assert
            assertThat(lock.heldBy(USER_WALLET_ID)).isEqualTo(model.expectedHeldBy)
        }

        @Test
        fun `GIVEN the connection fails twice WHEN claimed THEN it is Unconfirmed and the wallet is held until the deadline`() = runTest {
            // Arrange
            val lock = lock()
            val interactor = interactorOn(lock)
            coEvery { redeemRepository.submit(any(), any()) } returns PolymarketRedeemError.Network.left()

            // Act
            val actual = interactor.claim(params())
            advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime - 1_000)
            val heldBeforeDeadline = lock.heldBy(USER_WALLET_ID)
            advanceTimeBy(1_000)
            runCurrent()

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.Unconfirmed(receipt = null).left())
            assertThat(heldBeforeDeadline).isEqualTo(Busy.UNCONFIRMED_CLAIM)
            assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN the signature fails WHEN claimed THEN the wallet is not held`() = runTest {
            // Arrange
            val lock = lock()
            val interactor = interactorOn(lock)
            coEvery { signer.signRelayedBatch(any(), any()) } returns PolymarketSigningError.UserCancelled.left()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual)
                .isEqualTo(PredictionClaimFailure.SigningFailed(PolymarketSigningError.UserCancelled).left())
            assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN the signature outlives the deadline WHEN claimed THEN the wallet is not held`() = runTest {
            // Arrange
            val lock = lock()
            val interactor = interactorOn(lock)
            coEvery { signer.signRelayedBatch(any(), any()) } coAnswers {
                delay(11.minutes)
                SIGNATURE.right()
            }

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.Expired.left())
            assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN the nonce is unavailable WHEN claimed THEN the wallet is not held`() = runTest {
            // Arrange
            val lock = lock()
            val interactor = interactorOn(lock)
            coEvery { polymarketRepository.getRelayerNonce(any()) } returns
                DataError.NetworkError.NoInternetConnection().left()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.NonceUnavailable.left())
            assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN an expired batch WHEN resubmitted THEN the wallet is not held`() = runTest {
            // Arrange
            val lock = lock()
            val interactor = interactorOn(lock)
            val batch = signedBatch(deadline = (NOW_MILLIS / 1000 - 1).toString())

            // Act
            val actual = interactor.resubmit(params(), batch)

            // Assert
            assertThat(actual).isEqualTo(PredictionClaimFailure.Expired.left())
            assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN the claim is accepted IN_PROGRESS WHEN another batch takes the lock THEN it is refused as CLAIM`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } returns
                    receipt(PredictionClaimState.IN_PROGRESS).right()
                coEvery { redeemRepository.getState(any(), any()) } returns
                    receipt(PredictionClaimState.IN_PROGRESS).right()
                val claim = async { interactor.claim(params()) }
                advanceTimeBy(10_000)

                // Act
                val actual = lock.withBatchOrBusy(USER_WALLET_ID) { }

                // Assert
                assertThat(actual).isEqualTo(Busy.CLAIM.left())
                claim.await()
            }

        @Test
        fun `GIVEN an accepted claim is settling WHEN another position is claimed THEN it is WalletBusy and not signed`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } returns
                    receipt(PredictionClaimState.IN_PROGRESS).right()
                coEvery { redeemRepository.getState(any(), any()) } returns
                    receipt(PredictionClaimState.IN_PROGRESS).right()
                val earlier = async { interactor.claim(params()) }
                advanceTimeBy(10_000)

                // Act
                val actual = interactor.claim(params())

                // Assert
                assertThat(actual).isEqualTo(PredictionClaimFailure.WalletBusy(Busy.CLAIM).left())
                coVerify(exactly = 1) { signer.signRelayedBatch(any(), any()) }
                coVerify(exactly = 1) { redeemRepository.submit(any(), any()) }
                earlier.await()
            }

        @Test
        fun `GIVEN an accepted claim is settling WHEN another batch is resubmitted THEN it is WalletBusy and not sent`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } returns
                    receipt(PredictionClaimState.IN_PROGRESS).right()
                coEvery { redeemRepository.getState(any(), any()) } returns
                    receipt(PredictionClaimState.IN_PROGRESS).right()
                val earlier = async { interactor.claim(params()) }
                advanceTimeBy(10_000)

                // Act
                val actual = interactor.resubmit(params(), signedBatch())

                // Assert
                assertThat(actual).isEqualTo(PredictionClaimFailure.WalletBusy(Busy.CLAIM).left())
                coVerify(exactly = 1) { redeemRepository.submit(any(), any()) }
                earlier.await()
            }

        @Test
        fun `GIVEN an unanswered resend is rejected WHEN claimed THEN the wallet is held as UNCONFIRMED_CLAIM`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } returnsMany listOf(
                    PolymarketRedeemError.Network.left(),
                    PolymarketRedeemError.RelayerRejected(detail = "nonce already used").left(),
                )

                // Act
                val actual = interactor.claim(params())

                // Assert
                assertThat(actual).isEqualTo(PredictionClaimFailure.Unconfirmed(receipt = null).left())
                assertThat(lock.heldBy(USER_WALLET_ID)).isEqualTo(Busy.UNCONFIRMED_CLAIM)
            }

        @Test
        fun `GIVEN an unanswered resend is offline WHEN claimed THEN the wallet is held as UNCONFIRMED_CLAIM`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } returnsMany listOf(
                    PolymarketRedeemError.Network.left(),
                    PolymarketRedeemError.NoConnection.left(),
                )

                // Act
                val actual = interactor.claim(params())

                // Assert
                assertThat(actual).isEqualTo(PredictionClaimFailure.Unconfirmed(receipt = null).left())
                assertThat(lock.heldBy(USER_WALLET_ID)).isEqualTo(Busy.UNCONFIRMED_CLAIM)
            }

        @Test
        fun `GIVEN an unanswered resend was rejected WHEN claimed again THEN it is Unconfirmed and not signed`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } returnsMany listOf(
                    PolymarketRedeemError.Network.left(),
                    PolymarketRedeemError.RelayerRejected(detail = "nonce already used").left(),
                )
                interactor.claim(params())

                // Act
                val actual = interactor.claim(params())

                // Assert
                assertThat(actual).isEqualTo(PredictionClaimFailure.Unconfirmed(receipt = null).left())
                coVerify(exactly = 1) { signer.signRelayedBatch(any(), any()) }
                coVerify(exactly = 2) { redeemRepository.submit(any(), any()) }
            }

        @Test
        fun `GIVEN an unanswered resend was rejected WHEN resubmitted THEN it is Unconfirmed and not sent`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } returnsMany listOf(
                    PolymarketRedeemError.Network.left(),
                    PolymarketRedeemError.RelayerRejected(detail = "nonce already used").left(),
                )
                interactor.claim(params())

                // Act
                val actual = interactor.resubmit(params(), signedBatch())

                // Assert
                assertThat(actual).isEqualTo(PredictionClaimFailure.Unconfirmed(receipt = null).left())
                coVerify(exactly = 2) { redeemRepository.submit(any(), any()) }
            }

        @Test
        fun `GIVEN the device is offline WHEN claimed THEN the wallet is released at once and submitted once`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } returns PolymarketRedeemError.NoConnection.left()

                // Act
                interactor.claim(params())

                // Assert
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
                coVerify(exactly = 1) { redeemRepository.submit(any(), any()) }
            }

        @Test
        fun `GIVEN the claim settles CONFIRMED WHEN claimed THEN the deposit wallet is free`() = runTest {
            // Arrange
            val lock = lock()
            val interactor = interactorOn(lock)
            coEvery { redeemRepository.submit(any(), any()) } returns receipt(PredictionClaimState.IN_PROGRESS).right()
            coEvery { redeemRepository.getState(any(), any()) } returns receipt(PredictionClaimState.CONFIRMED).right()

            // Act
            val actual = interactor.claim(params())

            // Assert
            assertThat(actual).isEqualTo(receipt(PredictionClaimState.CONFIRMED).right())
            assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN the claim does not settle in the window WHEN the background poll sees a terminal THEN the wallet is freed`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                var polled = PredictionClaimState.IN_PROGRESS
                coEvery { redeemRepository.submit(any(), any()) } returns
                    receipt(PredictionClaimState.IN_PROGRESS).right()
                coEvery { redeemRepository.getState(any(), any()) } answers { receipt(polled).right() }

                // Act
                val actual = interactor.claim(params())
                advanceTimeBy(30_000)
                val heldAfterWindow = lock.heldBy(USER_WALLET_ID)
                polled = PredictionClaimState.FAILED
                advanceTimeBy(3_000)
                runCurrent()

                // Assert
                assertThat(actual)
                    .isEqualTo(PredictionClaimFailure.Unconfirmed(receipt(PredictionClaimState.IN_PROGRESS)).left())
                assertThat(heldAfterWindow).isEqualTo(Busy.CLAIM)
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the claiming screen is cancelled WHEN the background poll sees a terminal THEN the wallet is freed`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                var polled = PredictionClaimState.IN_PROGRESS
                coEvery { redeemRepository.submit(any(), any()) } returns
                    receipt(PredictionClaimState.IN_PROGRESS).right()
                coEvery { redeemRepository.getState(any(), any()) } answers { receipt(polled).right() }
                val claim = launch { interactor.claim(params()) }
                advanceTimeBy(5_000)

                // Act
                claim.cancel()
                runCurrent()
                val heldAfterCancel = lock.heldBy(USER_WALLET_ID)
                polled = PredictionClaimState.CONFIRMED
                advanceTimeBy(3_000)
                runCurrent()

                // Assert
                assertThat(heldAfterCancel).isEqualTo(Busy.CLAIM)
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the claim never executes WHEN the deadline passes THEN the wallet is freed`() = runTest {
            // Arrange
            val lock = lock()
            val interactor = interactorOn(lock)
            coEvery { redeemRepository.submit(any(), any()) } returns receipt(PredictionClaimState.IN_PROGRESS).right()
            coEvery { redeemRepository.getState(any(), any()) } returns receipt(PredictionClaimState.IN_PROGRESS).right()

            // Act
            interactor.claim(params())
            advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime - 1_000)
            val heldBeforeDeadline = lock.heldBy(USER_WALLET_ID)
            advanceTimeBy(1_000)
            runCurrent()

            // Assert
            assertThat(heldBeforeDeadline).isEqualTo(Busy.CLAIM)
            assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN the submit is in flight WHEN the claim is cancelled THEN the wallet stays held until the deadline`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } coAnswers { awaitCancellation() }
                val claim = launch { interactor.claim(params()) }
                runCurrent()
                val heldWhileInFlight = lock.heldBy(USER_WALLET_ID)

                // Act
                claim.cancel()
                runCurrent()
                val heldAfterCancel = lock.heldBy(USER_WALLET_ID)
                advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime)
                runCurrent()

                // Assert
                assertThat(heldWhileInFlight).isEqualTo(Busy.CLAIM)
                assertThat(heldAfterCancel).isEqualTo(Busy.CLAIM)
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        @Nested
        @TestInstance(TestInstance.Lifecycle.PER_CLASS)
        inner class AfterUnansweredSubmit {

            @ParameterizedTest
            @ProvideTestModels
            fun `GIVEN an unanswered submit WHEN the retry is refused THEN only an unlinked wallet frees the wallet before the deadline`(
                model: SubmitErrorModel,
            ) = runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } returnsMany listOf(
                    PolymarketRedeemError.Network.left(),
                    model.error.left(),
                )

                // Act
                interactor.claim(params())
                val heldAfterRefusal = lock.heldBy(USER_WALLET_ID)
                advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime)
                runCurrent()

                // Assert
                assertThat(heldAfterRefusal).isEqualTo(model.expectedHeldBy)
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

            private fun provideTestModels() = listOf(
                SubmitErrorModel(
                    error = PolymarketRedeemError.InvalidRequest(detail = "bad"),
                    expectedHeldBy = Busy.UNCONFIRMED_CLAIM,
                ),
                SubmitErrorModel(error = PolymarketRedeemError.Unauthorized, expectedHeldBy = Busy.UNCONFIRMED_CLAIM),
                SubmitErrorModel(error = PolymarketRedeemError.WalletNotAuthorized, expectedHeldBy = null),
                SubmitErrorModel(error = PolymarketRedeemError.NotFound, expectedHeldBy = Busy.UNCONFIRMED_CLAIM),
                SubmitErrorModel(
                    error = PolymarketRedeemError.RelayerRejected(detail = "nonce already used"),
                    expectedHeldBy = Busy.UNCONFIRMED_CLAIM,
                ),
            )
        }

        @Test
        fun `GIVEN the submit refuses an unlinked wallet WHEN the batch is resubmitted THEN the wallet is held again`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } returnsMany listOf(
                    PolymarketRedeemError.WalletNotAuthorized.left(),
                    receipt(PredictionClaimState.IN_PROGRESS).right(),
                )
                coEvery { redeemRepository.getState(any(), any()) } returns
                    receipt(PredictionClaimState.IN_PROGRESS).right()
                val refused = interactor.claim(params()).leftOrNull() as PredictionClaimFailure.SignedNotAuthorized
                val heldAfterRefusal = lock.heldBy(USER_WALLET_ID)

                // Act
                val resubmitting = async { interactor.resubmit(params(), refused.batch) }
                advanceTimeBy(10_000)
                val heldWhileResubmitted = lock.heldBy(USER_WALLET_ID)
                resubmitting.await()

                // Assert
                assertThat(heldAfterRefusal).isNull()
                assertThat(heldWhileResubmitted).isEqualTo(Busy.CLAIM)
                assertThat(lock.heldBy(USER_WALLET_ID)).isEqualTo(Busy.CLAIM)
            }

        @Test
        fun `GIVEN an unanswered submit then an unlinked wallet WHEN resubmitted THEN the wallet is free`() =
            runTest {
                // Arrange
                val lock = lock()
                val interactor = interactorOn(lock)
                coEvery { redeemRepository.submit(any(), any()) } returnsMany listOf(
                    PolymarketRedeemError.Network.left(),
                    PolymarketRedeemError.WalletNotAuthorized.left(),
                    receipt(PredictionClaimState.CONFIRMED).right(),
                )
                val refused = interactor.claim(params()).leftOrNull() as PredictionClaimFailure.SignedNotAuthorized
                val heldAfterRefusal = lock.heldBy(USER_WALLET_ID)

                // Act
                val actual = interactor.resubmit(params(), refused.batch)

                // Assert
                assertThat(heldAfterRefusal).isNull()
                assertThat(actual).isEqualTo(receipt(PredictionClaimState.CONFIRMED).right())
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the poll answers NotFound WHEN claimed THEN the wallet is held until the deadline`() = runTest {
            // Arrange
            val lock = lock()
            val interactor = interactorOn(lock)
            coEvery { redeemRepository.submit(any(), any()) } returns receipt(PredictionClaimState.IN_PROGRESS).right()
            coEvery { redeemRepository.getState(any(), any()) } returns PolymarketRedeemError.NotFound.left()

            // Act
            val actual = interactor.claim(params())
            advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime - 1_000)
            val heldBeforeDeadline = lock.heldBy(USER_WALLET_ID)
            advanceTimeBy(1_000)
            runCurrent()

            // Assert
            assertThat(actual)
                .isEqualTo(PredictionClaimFailure.Unconfirmed(receipt(PredictionClaimState.IN_PROGRESS)).left())
            assertThat(heldBeforeDeadline).isEqualTo(Busy.CLAIM)
            assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
        }

        private fun provideTestModels() = listOf(
            SubmitErrorModel(error = PolymarketRedeemError.InvalidRequest(detail = "bad"), expectedHeldBy = null),
            SubmitErrorModel(error = PolymarketRedeemError.Unauthorized, expectedHeldBy = null),
            SubmitErrorModel(error = PolymarketRedeemError.WalletNotAuthorized, expectedHeldBy = null),
            SubmitErrorModel(error = PolymarketRedeemError.NotFound, expectedHeldBy = null),
            SubmitErrorModel(error = PolymarketRedeemError.NothingToRedeem(detail = "redeemed"), expectedHeldBy = null),
            SubmitErrorModel(error = PolymarketRedeemError.RelayerRejected(detail = "nonce"), expectedHeldBy = null),
            SubmitErrorModel(error = PolymarketRedeemError.RelayerUnavailable, expectedHeldBy = Busy.CLAIM),
            SubmitErrorModel(
                error = PolymarketRedeemError.Unexpected(httpCode = 500, detail = null),
                expectedHeldBy = Busy.CLAIM,
            ),
        )

        private fun TestScope.lock() = PolymarketDepositWalletLock(
            pendingAuthorizations = pendingAuthorizations,
            withdrawals = FakePredictionWithdrawalStore(),
            appScope = backgroundScope,
            clock = SchedulerClock(testScheduler, Instant.ofEpochMilli(NOW_MILLIS)),
        )

        private fun TestScope.interactorOn(lock: PolymarketDepositWalletLock) = SubmitPredictionClaimInteractor(
            redeemRepository = redeemRepository,
            polymarketRepository = polymarketRepository,
            positionsRepository = positionsRepository,
            signer = signer,
            depositWalletLock = lock,
            currentTimeMillis = { NOW_MILLIS + testScheduler.currentTime },
        )
    }

    data class SubmitErrorModel(val error: PolymarketRedeemError, val expectedHeldBy: Busy?)

    private fun params(version: PolymarketMarketVersion? = PolymarketMarketVersion.V1) =
        SubmitPredictionClaimInteractor.Params(
            userWalletId = USER_WALLET_ID,
            walletId = WALLET_ID,
            ownerAddress = OWNER,
            depositWalletAddress = DEPOSIT_WALLET,
            conditionId = CONDITION_ID,
            assetId = ASSET_ID,
            isNegRisk = true,
            version = version,
        )

    private fun signedBatch(deadline: String = (NOW_MILLIS / 1000 + 600).toString()) = PredictionClaimBatch(
        ownerAddress = OWNER,
        depositWalletAddress = DEPOSIT_WALLET,
        nonce = "9",
        deadline = deadline,
        calls = CALLS.calls,
        signature = SIGNATURE,
    )

    private fun receipt(state: PredictionClaimState) = PredictionClaimReceipt(
        transactionId = TX_ID,
        state = state,
        transactionHash = null,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val WALLET_ID = "ab"
        const val OWNER = "0xabc0000000000000000000000000000000000001"
        const val DEPOSIT_WALLET = "0xdef0000000000000000000000000000000000002"
        const val CONDITION_ID = "0x94947a23d1f1f6e0dfb6f2b2c4d1a4e9c0d1e2f3a4b5c6d7e8f9a0b1c2d3e4f5"
        const val ASSET_ID = "21742633143463906290569050155826241533067272736897614950488156847949938836455"
        const val TX_ID = "0x4f2c"
        const val SIGNATURE = "0xsignature"
        const val NOW_MILLIS = 1_787_346_200_000L
        const val DEADLINE_MILLIS = 600_000L
        const val SERVER_MILLIS = 4_000_000_000_000L
        const val ASSET_POSITION_WORD = "3011e4ede0f6befa0ad3f571001d3e1ffeef3d4af78c3112aaac90416e3a4300"
        val CALL = PolymarketApprovalCall(
            target = "0xada2005600dec949baf300f4c6120000bdb6eaab",
            value = "0",
            data = "0x01b7037c" +
                word("c011a7e12a19f7b1f670d46f03b03f3342e82dfb") +
                word("0") +
                word(CONDITION_ID) +
                word("80") +
                word("2") +
                word("1") +
                word("2"),
        )
        val V2_CALL_NO = v2Call(outcome = 0)
        val V2_CALL_YES = v2Call(outcome = 1)
        val CALLS = PredictionRedeemCalls(version = PolymarketMarketVersion.V1, calls = nonEmptyListOf(CALL))

        fun word(hex: String) = hex.removePrefix("0x").padStart(64, '0')

        fun v2Call(outcome: Int) = PolymarketApprovalCall(
            target = "0x12121212006e4cd160d18e3f00711da5c3372600",
            value = "0",
            data = "0xd217a3cc" + ASSET_POSITION_WORD + word(outcome.toString()) + word("4c4b40"),
        )
    }
}