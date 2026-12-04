package com.tangem.domain.polymarket.interactor

import app.cash.turbine.test
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.FakePredictionWithdrawalStore
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.PolymarketDepositWalletLock.Busy
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.SchedulerClock
import com.tangem.domain.polymarket.asClock
import com.tangem.domain.polymarket.approval.PolymarketApprovalCalls
import com.tangem.domain.polymarket.flow.PredictionAccountStatusFetcher
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PolymarketOnboardingFastTrading
import com.tangem.domain.polymarket.model.PolymarketOnboardingProgress
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSignedOnboarding
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.PolymarketWalletState
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.model.PredictionWithdrawalBatch
import com.tangem.domain.polymarket.model.PredictionWithdrawalRecord
import com.tangem.domain.polymarket.sessionkey.FakePolymarketPendingAuthorizationStore
import com.tangem.domain.polymarket.sessionkey.PolymarketDeviceIdProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketOnboardingAuthorizationSigning
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStore
import com.tangem.domain.polymarket.signing.PolymarketApprovalsPayload
import com.tangem.domain.polymarket.signing.PolymarketClobAuthData
import com.tangem.domain.polymarket.signing.PolymarketSignRequest
import com.tangem.domain.polymarket.signing.PolymarketSigned
import com.tangem.domain.polymarket.signing.PolymarketSigningSession
import com.tangem.domain.polymarket.signing.PolymarketTypedPayload
import com.tangem.domain.polymarket.usecase.DeployDepositWalletUseCase
import com.tangem.domain.polymarket.usecase.DeriveApiCredentialsUseCase
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketApiCredentialsUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketRelayerNonceUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketWalletStatusUseCase
import com.tangem.domain.polymarket.usecase.SubmitApprovalsUseCase
import com.tangem.domain.polymarket.usecase.SyncBalanceAllowanceUseCase
import com.tangem.domain.polymarket.usecase.toOnboardingError
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import com.tangem.test.core.ProvideTestModels
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigInteger
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.reflect.KClass

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class RunPolymarketOnboardingInteractorTest {

    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk()
    private val getWalletStatus: GetPolymarketWalletStatusUseCase = mockk()
    private val getRelayerNonce: GetPolymarketRelayerNonceUseCase = mockk()
    private val deployDepositWallet: DeployDepositWalletUseCase = mockk()
    private val getApiCredentials: GetPolymarketApiCredentialsUseCase = mockk()
    private val deriveApiCredentials: DeriveApiCredentialsUseCase = mockk()
    private val submitApprovals: SubmitApprovalsUseCase = mockk()
    private val syncBalanceAllowance: SyncBalanceAllowanceUseCase = mockk()
    private val onboardedStore: PolymarketOnboardedStore = mockk()
    private val predictionAccountStatusFetcher: PredictionAccountStatusFetcher = mockk()
    private val sessionKeyStore: PolymarketSessionKeyStore = mockk()
    private val deviceIdProvider: PolymarketDeviceIdProvider = mockk()
    private val walletRelinker: PolymarketWalletRelinker = mockk()

    private lateinit var session: FakeSigningSession
    private val TestScope.useCase: RunPolymarketOnboardingInteractor
        get() = createUseCase(nowMillis = { NOW_MILLIS })

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            deriveAddresses,
            getWalletStatus,
            getRelayerNonce,
            deployDepositWallet,
            getApiCredentials,
            deriveApiCredentials,
            submitApprovals,
            syncBalanceAllowance,
            onboardedStore,
            predictionAccountStatusFetcher,
            sessionKeyStore,
            deviceIdProvider,
            walletRelinker,
        )
        session = FakeSigningSession()
        every { deriveAddresses.fromOwner(USER_WALLET_ID, OWNER) } returns ADDRESSES.right()
        coEvery { getRelayerNonce(ADDRESSES) } returns NONCE.right()
        coEvery { deployDepositWallet(ADDRESSES) } returns
            PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS.right()
        coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returns
            PolymarketWalletStatus.APPROVALS_IN_PROGRESS.right()
        coEvery { deriveApiCredentials(USER_WALLET_ID, OWNER, L1_SIGNATURE, TIMESTAMP) } returns CREDENTIALS.right()
        coEvery { getApiCredentials(USER_WALLET_ID) } returns null
        coEvery { syncBalanceAllowance(OWNER, CREDENTIALS) } returns Unit.right()
        coEvery { onboardedStore.isOnboardedSync(any()) } returns false
        coEvery { onboardedStore.markOnboarded(any()) } just Runs
        coEvery { predictionAccountStatusFetcher(any()) } returns Unit.right()
        coEvery { sessionKeyStore.getOrCreate(USER_WALLET_ID) } returns SESSION_KEY.right()
        coEvery { deviceIdProvider.deviceId() } returns DEVICE_ID
        every { deviceIdProvider.deviceName } returns DEVICE_NAME
        coEvery { walletRelinker.relink(any()) } returns false
        coEvery { walletRelinker.stopAsking(any()) } just Runs
    }

    private fun TestScope.createUseCase(
        nowMillis: () -> Long,
        depositWalletLock: PolymarketDepositWalletLock = lockWithLapsedHolds(),
        clock: Clock = PolymarketServerClock(nowMillis).asClock(),
    ) = RunPolymarketOnboardingInteractor(
        signingSession = session,
        deriveAddresses = deriveAddresses,
        getWalletStatus = getWalletStatus,
        getRelayerNonce = getRelayerNonce,
        deployDepositWallet = deployDepositWallet,
        getApiCredentials = getApiCredentials,
        deriveApiCredentials = deriveApiCredentials,
        submitApprovals = submitApprovals,
        syncBalanceAllowance = syncBalanceAllowance,
        polymarketOnboardedStore = onboardedStore,
        predictionAccountStatusFetcher = predictionAccountStatusFetcher,
        fastTradingSigning = PolymarketOnboardingAuthorizationSigning(
            sessionKeyStore = sessionKeyStore,
            deviceIdProvider = deviceIdProvider,
            getRelayerNonce = getRelayerNonce,
            clock = clock,
        ),
        walletRelinker = walletRelinker,
        depositWalletLock = depositWalletLock,
        clock = clock,
    )

    private fun TestScope.lockWithLapsedHolds() = PolymarketDepositWalletLock(
        pendingAuthorizations = FakePolymarketPendingAuthorizationStore(),
        withdrawals = FakePredictionWithdrawalStore(),
        appScope = backgroundScope,
        clock = Clock.fixed(Instant.ofEpochSecond(APPROVALS.deadline.toLong()), ZoneOffset.UTC),
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DepositWalletHold {

        @Test
        fun `GIVEN a claim holds the wallet WHEN a new account starts onboarding THEN it fails before the signature`() =
            runTest {
                // Arrange
                val lock = lock()
                lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.CLAIM, APPROVALS.deadline) }
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()

                // Act
                val actual = useCaseOn(lock)(USER_WALLET_ID).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketOnboardingProgress.AwaitingSignature,
                    PolymarketOnboardingProgress.Failed(
                        error = PolymarketOnboardingError.WalletBusy(Busy.CLAIM),
                        isRetryable = true,
                    ),
                ).inOrder()
                assertThat(session.runs).isEqualTo(0)
                coVerify(exactly = 0) { submitApprovals(any(), any()) }
            }

        @Test
        fun `GIVEN a withdrawal is recorded WHEN a new account starts onboarding THEN it fails before the signature`() =
            runTest {
                // Arrange
                val withdrawals = FakePredictionWithdrawalStore()
                withdrawals.save(USER_WALLET_ID, withdrawalRecord(deadline = APPROVALS.deadline))
                val lock = lock(withdrawals)
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()

                // Act
                val actual = useCaseOn(lock)(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketOnboardingProgress.Failed(
                        error = PolymarketOnboardingError.WalletBusy(Busy.WITHDRAWAL),
                        isRetryable = true,
                    ),
                )
                assertThat(session.runs).isEqualTo(0)
            }

        @Test
        fun `GIVEN a claim holds the wallet WHEN an onboarded wallet reconnects THEN it signs in and is Ready`() =
            runTest {
                // Arrange
                val lock = lock()
                lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.CLAIM, APPROVALS.deadline) }
                coEvery { onboardedStore.isOnboardedSync(USER_WALLET_ID) } returns true
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()

                // Act
                val actual = useCaseOn(lock)(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                assertThat(session.signedPayloads).containsExactly(listOf(CLOB_AUTH_PAYLOAD))
                assertThat(lock.heldBy(USER_WALLET_ID)).isEqualTo(Busy.CLAIM)
            }

        @Test
        fun `GIVEN a claim holds the wallet WHEN an onboarded wallet has nothing to sign THEN it is Ready`() = runTest {
            // Arrange
            val lock = lock()
            lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.CLAIM, APPROVALS.deadline) }
            coEvery { onboardedStore.isOnboardedSync(USER_WALLET_ID) } returns true
            coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()

            // Act
            val actual = useCaseOn(lock)(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
            assertThat(session.signedPayloads).isEmpty()
        }

        @Test
        fun `GIVEN an earlier run holds the wallet with approvals WHEN a retry is refused THEN the wallet stays held`() =
            runTest {
                // Arrange
                val lock = lock()
                val earlierDeadline = ((NOW_MILLIS + 300_000L) / 1_000).toString()
                lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.APPROVALS, earlierDeadline) }
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
                coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returns
                    PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerRejected.NonceReused).left()

                // Act
                useCaseOn(lock)(USER_WALLET_ID).toList()
                val heldAfterRefusal = lock.heldBy(USER_WALLET_ID)
                advanceTimeBy(APPROVALS_DEADLINE_WINDOW_MILLIS - currentTime - 1_000)
                val heldBeforeLaterDeadline = lock.heldBy(USER_WALLET_ID)
                advanceTimeBy(1_000)

                // Assert
                assertThat(heldAfterRefusal).isEqualTo(Busy.APPROVALS)
                assertThat(heldBeforeLaterDeadline).isEqualTo(Busy.APPROVALS)
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the run is cancelled while the approvals are sent WHEN the wallet becomes ready THEN it is freed`() =
            runTest {
                // Arrange
                val lock = lock()
                var status = PolymarketWalletStatus.DEPLOYED
                coEvery { getWalletStatus(ADDRESSES) } coAnswers { walletState(status).right() }
                coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } coAnswers { awaitCancellation() }
                val run = launch { useCaseOn(lock)(USER_WALLET_ID).toList() }
                runCurrent()
                run.cancel()
                runCurrent()
                val heldAfterCancel = lock.heldBy(USER_WALLET_ID)

                // Act
                status = PolymarketWalletStatus.READY_TO_TRADE
                advanceTimeBy(POLL_INTERVAL_MILLIS)
                runCurrent()

                // Assert
                assertThat(heldAfterCancel).isEqualTo(Busy.APPROVALS)
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN a retry that replaced approvals is refused WHEN the wallet becomes ready THEN it is freed`() =
            runTest {
                // Arrange
                val lock = lock()
                lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.APPROVALS, APPROVALS.deadline) }
                var status = PolymarketWalletStatus.DEPLOYED
                coEvery { getWalletStatus(ADDRESSES) } coAnswers { walletState(status).right() }
                coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returns
                    PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerRejected.NonceReused).left()
                useCaseOn(lock)(USER_WALLET_ID).toList()
                runCurrent()
                val heldAfterRefusal = lock.heldBy(USER_WALLET_ID)

                // Act
                status = PolymarketWalletStatus.READY_TO_TRADE
                advanceTimeBy(POLL_INTERVAL_MILLIS)
                runCurrent()

                // Assert
                assertThat(heldAfterRefusal).isEqualTo(Busy.APPROVALS)
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN a claim holds the wallet WHEN an onboarded wallet asks for fast trading THEN nothing is signed`() =
            runTest {
                // Arrange
                val lock = lock()
                lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.CLAIM, APPROVALS.deadline) }
                coEvery { onboardedStore.isOnboardedSync(USER_WALLET_ID) } returns true
                coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
                coEvery { getWalletStatus(ADDRESSES) } returns
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right()

                // Act
                val actual = useCaseOn(lock)(USER_WALLET_ID, isFastTradingRequested = true).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketOnboardingProgress.AwaitingSignature,
                    PolymarketOnboardingProgress.Failed(
                        error = PolymarketOnboardingError.WalletBusy(Busy.CLAIM),
                        isRetryable = true,
                    ),
                ).inOrder()
                assertThat(session.runs).isEqualTo(0)
            }

        @Test
        fun `GIVEN the approvals submit is unanswered WHEN the wallet becomes ready to trade THEN it is freed`() =
            runTest {
                // Arrange
                val lock = lock()
                var status = PolymarketWalletStatus.DEPLOYED
                coEvery { getWalletStatus(ADDRESSES) } coAnswers { walletState(status).right() }
                coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returns PolymarketOnboardingError.Network.left()
                useCaseOn(lock)(USER_WALLET_ID).toList()
                runCurrent()
                val heldWhileDeployed = lock.heldBy(USER_WALLET_ID)

                // Act
                status = PolymarketWalletStatus.READY_TO_TRADE
                advanceTimeBy(POLL_INTERVAL_MILLIS)
                runCurrent()

                // Assert
                assertThat(heldWhileDeployed).isEqualTo(Busy.APPROVALS)
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN a claim takes the wallet while the approvals are signed WHEN they are sent THEN they are not`() =
            runTest {
                // Arrange
                val lock = lock()
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
                val signing = session.signing
                session.signing = { payloads ->
                    lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.CLAIM, APPROVALS.deadline) }
                    signing(payloads)
                }

                // Act
                val actual = useCaseOn(lock)(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketOnboardingProgress.Failed(
                        error = PolymarketOnboardingError.WalletBusy(Busy.CLAIM),
                        isRetryable = true,
                    ),
                )
                assertThat(session.signedPayloads).containsExactly(listOf(CLOB_AUTH_PAYLOAD, BATCH_PAYLOAD))
                coVerify(exactly = 0) { submitApprovals(any(), any()) }
            }

        @Test
        fun `GIVEN a claim takes the wallet after the early check WHEN approvals are prepared THEN nothing is signed`() =
            runTest {
                // Arrange
                val lock = lock()
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
                coEvery { getRelayerNonce(ADDRESSES) } coAnswers {
                    lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.CLAIM, APPROVALS.deadline) }
                    NONCE.right()
                }

                // Act
                val actual = useCaseOn(lock)(USER_WALLET_ID).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketOnboardingProgress.AwaitingSignature,
                    PolymarketOnboardingProgress.Failed(
                        error = PolymarketOnboardingError.WalletBusy(Busy.CLAIM),
                        isRetryable = true,
                    ),
                ).inOrder()
                assertThat(session.runs).isEqualTo(1)
                assertThat(session.signedPayloads).isEmpty()
                coVerify(exactly = 0) { submitApprovals(any(), any()) }
            }

        @Test
        fun `GIVEN a claim takes the wallet while fast trading is drafted WHEN it is prepared THEN nothing is signed`() =
            runTest {
                // Arrange
                val lock = lock()
                coEvery { onboardedStore.isOnboardedSync(USER_WALLET_ID) } returns true
                coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
                coEvery { getWalletStatus(ADDRESSES) } returns
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
                coEvery { getRelayerNonce(ADDRESSES) } coAnswers {
                    lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.CLAIM, APPROVALS.deadline) }
                    NONCE.right()
                }

                // Act
                val actual = useCaseOn(lock)(USER_WALLET_ID, isFastTradingRequested = true).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketOnboardingProgress.AwaitingSignature,
                    PolymarketOnboardingProgress.Failed(
                        error = PolymarketOnboardingError.WalletBusy(Busy.CLAIM),
                        isRetryable = true,
                    ),
                ).inOrder()
                assertThat(session.runs).isEqualTo(1)
                assertThat(session.signedPayloads).isEmpty()
            }

        @ParameterizedTest
        @EnumSource(value = PolymarketWalletStatus::class, names = ["DEPLOYED", "APPROVALS_FAILED"])
        fun `GIVEN a claim holds an onboarded wallet that owes approvals WHEN it reconnects THEN nothing is signed`(
            status: PolymarketWalletStatus,
        ) = runTest {
            // Arrange
            val lock = lock()
            lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.CLAIM, APPROVALS.deadline) }
            coEvery { onboardedStore.isOnboardedSync(USER_WALLET_ID) } returns true
            coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(status).right()

            // Act
            val actual = useCaseOn(lock)(USER_WALLET_ID).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketOnboardingProgress.AwaitingSignature,
                PolymarketOnboardingProgress.Failed(
                    error = PolymarketOnboardingError.WalletBusy(Busy.CLAIM),
                    isRetryable = true,
                ),
            ).inOrder()
            assertThat(session.runs).isEqualTo(1)
            assertThat(session.signedPayloads).isEmpty()
            coVerify(exactly = 0) { submitApprovals(any(), any()) }
            assertThat(lock.heldBy(USER_WALLET_ID)).isEqualTo(Busy.CLAIM)
        }

        @Test
        fun `GIVEN an earlier run holds the wallet with approvals WHEN a retry sends new ones THEN they go through`() =
            runTest {
                // Arrange
                val lock = lock()
                lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.APPROVALS, APPROVALS.deadline) }
                coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                    walletState(PolymarketWalletStatus.APPROVALS_FAILED).right(),
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
                )

                // Act
                val actual = useCaseOn(lock)(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
                coVerify(exactly = 1) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN an earlier run holds the wallet with approvals WHEN a run finds it ready THEN it is freed before Ready`() =
            runTest {
                // Arrange
                val lock = lock()
                lock.withBatchOrBusy(USER_WALLET_ID) { hold(Busy.APPROVALS, APPROVALS.deadline) }
                coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
                coEvery { onboardedStore.isOnboardedSync(USER_WALLET_ID) } returns true
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
                var heldWhenReady: Busy? = Busy.APPROVALS

                // Act
                val last = useCaseOn(lock)(USER_WALLET_ID)
                    .onEach { progress ->
                        if (progress is PolymarketOnboardingProgress.Ready) heldWhenReady = lock.heldBy(USER_WALLET_ID)
                    }
                    .toList()
                    .last()
                val sessionKeyOperation = lock.withSessionKeyOperation(USER_WALLET_ID) { Unit }

                // Assert
                assertThat(last).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                assertThat(heldWhenReady).isNull()
                assertThat(sessionKeyOperation).isEqualTo(Unit.right())
            }

        @Test
        fun `GIVEN the approvals are accepted WHEN a claim starts THEN it is refused by the approvals`() = runTest {
            // Arrange
            val lock = lock()
            var status = PolymarketWalletStatus.DEPLOYED
            coEvery { getWalletStatus(ADDRESSES) } coAnswers { walletState(status).right() }
            coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } coAnswers {
                status = PolymarketWalletStatus.APPROVALS_IN_PROGRESS
                status.right()
            }
            val run = launch { useCaseOn(lock)(USER_WALLET_ID).toList() }
            runCurrent()
            var isClaimRun = false

            // Act
            val actual = lock.withBatchOrBusy(USER_WALLET_ID) { isClaimRun = true }

            // Assert
            assertThat(actual).isEqualTo(Busy.APPROVALS.left())
            assertThat(isClaimRun).isFalse()
            run.cancel()
        }

        @Test
        fun `GIVEN the wallet becomes ready to trade WHEN Ready is emitted THEN the wallet is already free`() =
            runTest {
                // Arrange
                val lock = lock()
                coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                    walletState(PolymarketWalletStatus.DEPLOYED).right(),
                    walletState(PolymarketWalletStatus.APPROVALS_IN_PROGRESS).right(),
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
                )
                var heldWhenReady: Busy? = Busy.APPROVALS
                var heldWhileWorking: Busy? = null

                // Act
                val last = useCaseOn(lock)(USER_WALLET_ID)
                    .onEach { progress ->
                        when (progress) {
                            is PolymarketOnboardingProgress.Working -> heldWhileWorking = lock.heldBy(USER_WALLET_ID)
                            is PolymarketOnboardingProgress.Ready -> heldWhenReady = lock.heldBy(USER_WALLET_ID)
                            else -> Unit
                        }
                    }
                    .toList()
                    .last()

                // Assert
                assertThat(last).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
                assertThat(heldWhileWorking).isEqualTo(Busy.APPROVALS)
                assertThat(heldWhenReady).isNull()
            }

        @Test
        fun `GIVEN the run is cancelled while the approvals settle WHEN the wallet becomes ready THEN it is freed`() =
            runTest {
                // Arrange
                val lock = lock()
                var status = PolymarketWalletStatus.DEPLOYED
                coEvery { getWalletStatus(ADDRESSES) } coAnswers { walletState(status).right() }
                coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } coAnswers {
                    status = PolymarketWalletStatus.APPROVALS_IN_PROGRESS
                    status.right()
                }
                val run = launch { useCaseOn(lock)(USER_WALLET_ID).toList() }
                runCurrent()
                run.cancel()
                runCurrent()
                val heldAfterCancel = lock.heldBy(USER_WALLET_ID)

                // Act
                status = PolymarketWalletStatus.READY_TO_TRADE
                advanceTimeBy(POLL_INTERVAL_MILLIS)
                runCurrent()

                // Assert
                assertThat(heldAfterCancel).isEqualTo(Busy.APPROVALS)
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the approvals are reported failed WHEN the run ends THEN the wallet is held until the deadline`() =
            runTest {
                // Arrange
                val lock = lock()
                coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                    walletState(PolymarketWalletStatus.DEPLOYED).right(),
                    walletState(PolymarketWalletStatus.APPROVALS_FAILED).right(),
                )

                // Act
                val actual = useCaseOn(lock)(USER_WALLET_ID).toList().last()
                advanceTimeBy(APPROVALS_DEADLINE_WINDOW_MILLIS - currentTime - 1_000)
                val heldBeforeDeadline = lock.heldBy(USER_WALLET_ID)
                advanceTimeBy(1_000)
                runCurrent()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketOnboardingProgress.Failed(
                        error = PolymarketOnboardingError.ApprovalsFailed,
                        isRetryable = true,
                    ),
                )
                assertThat(heldBeforeDeadline).isEqualTo(Busy.APPROVALS)
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        @Nested
        @TestInstance(TestInstance.Lifecycle.PER_CLASS)
        inner class ResendAfterLinking {

            @ParameterizedTest
            @ProvideTestModels
            fun `GIVEN the approvals are resent after linking WHEN the resend fails THEN only a refusal frees the wallet`(
                model: SubmitErrorModel,
            ) = runTest {
                // Arrange
                val lock = lock()
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
                coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returnsMany listOf(
                    NOT_AUTHORIZED.left(),
                    model.error.left(),
                )
                coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true

                // Act
                val actual = useCaseOn(lock)(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketOnboardingProgress.Failed(error = model.error, isRetryable = true),
                )
                coVerify(exactly = 2) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
                assertThat(lock.heldBy(USER_WALLET_ID)).isEqualTo(model.expectedHeldBy)
            }

            private fun provideTestModels() = listOf(
                SubmitErrorModel(
                    error = PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerRejected.NonceReused),
                    expectedHeldBy = null,
                ),
                SubmitErrorModel(PolymarketOnboardingError.Network, Busy.APPROVALS),
            )
        }

        @Test
        fun `GIVEN the status reads fail three times WHEN the run gives up THEN the wallet stays held`() = runTest {
            // Arrange
            val lock = lock()
            coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                walletState(PolymarketWalletStatus.DEPLOYED).right(),
            ) andThen PolymarketOnboardingError.Network.left()

            // Act
            val actual = useCaseOn(lock)(USER_WALLET_ID).toList().last()
            advanceTimeBy(POLL_INTERVAL_MILLIS * 3)
            runCurrent()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketOnboardingProgress.Failed(error = PolymarketOnboardingError.Network, isRetryable = true),
            )
            assertThat(lock.heldBy(USER_WALLET_ID)).isEqualTo(Busy.APPROVALS)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the approvals submit fails WHEN the run ends THEN only a refusal frees the wallet`(
            model: SubmitErrorModel,
        ) = runTest {
            // Arrange
            val lock = lock()
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
            coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returns model.error.left()

            // Act
            val actual = useCaseOn(lock)(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isInstanceOf(PolymarketOnboardingProgress.Failed::class.java)
            assertThat(lock.heldBy(USER_WALLET_ID)).isEqualTo(model.expectedHeldBy)
        }

        private fun provideTestModels() = listOf(
            SubmitErrorModel(PolymarketOnboardingError.Wallet(PolymarketWalletError.InvalidRequest), null),
            SubmitErrorModel(PolymarketOnboardingError.Wallet(PolymarketWalletError.Unauthorized), null),
            SubmitErrorModel(PolymarketOnboardingError.Wallet(PolymarketWalletError.WalletNotAuthorized), null),
            SubmitErrorModel(PolymarketOnboardingError.Wallet(PolymarketWalletError.WalletNotDeployed), null),
            SubmitErrorModel(
                error = PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerRejected.WalletNotRegistered),
                expectedHeldBy = null,
            ),
            SubmitErrorModel(
                error = PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerRejected.DeadlineTooSoon),
                expectedHeldBy = null,
            ),
            SubmitErrorModel(
                error = PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerRejected.InvalidSignature),
                expectedHeldBy = null,
            ),
            SubmitErrorModel(
                error = PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerRejected.NonceReused),
                expectedHeldBy = null,
            ),
            SubmitErrorModel(
                error = PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerRejected.Other(detail = null)),
                expectedHeldBy = null,
            ),
            SubmitErrorModel(
                error = PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerUnavailable),
                expectedHeldBy = Busy.APPROVALS,
            ),
            SubmitErrorModel(
                error = PolymarketOnboardingError.Wallet(PolymarketWalletError.Unexpected(httpCode = 500, detail = null)),
                expectedHeldBy = Busy.APPROVALS,
            ),
            SubmitErrorModel(PolymarketOnboardingError.Network, Busy.APPROVALS),
        )

        private fun TestScope.lock(
            withdrawals: FakePredictionWithdrawalStore = FakePredictionWithdrawalStore(),
        ) = PolymarketDepositWalletLock(
            pendingAuthorizations = FakePolymarketPendingAuthorizationStore(),
            withdrawals = withdrawals,
            appScope = backgroundScope,
            clock = SchedulerClock(testScheduler, Instant.ofEpochMilli(NOW_MILLIS)),
        )

        private fun withdrawalRecord(deadline: String) = PredictionWithdrawalRecord(
            batch = PredictionWithdrawalBatch(
                ownerAddress = OWNER,
                depositWalletAddress = DEPOSIT_WALLET,
                nonce = "6",
                deadline = deadline,
                call = PolymarketApprovalCall(target = "0xtarget", value = "0", data = "0xa9059cbb"),
                signature = "0xsignature",
            ),
            transactionId = "0x4f2c",
        )

        private fun TestScope.useCaseOn(lock: PolymarketDepositWalletLock) =
            createUseCase(nowMillis = { NOW_MILLIS + currentTime }, depositWalletLock = lock)
    }

    data class SubmitErrorModel(val error: PolymarketOnboardingError, val expectedHeldBy: Busy?)

    @Test
    fun `GIVEN nothing is set up WHEN collected THEN drives the run to Ready`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.NOT_CREATED).right(),
            walletState(PolymarketWalletStatus.DEPLOYED).right(),
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
            awaitComplete()
        }
        assertThat(session.signedPayloads).containsExactly(listOf(CLOB_AUTH_PAYLOAD, BATCH_PAYLOAD))
        coVerify(exactly = 1) { deployDepositWallet(ADDRESSES) }
        coVerify(exactly = 1) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
        coVerify(exactly = 1) { deriveApiCredentials(USER_WALLET_ID, OWNER, L1_SIGNATURE, TIMESTAMP) }
        coVerifyOrder {
            deployDepositWallet(ADDRESSES)
            deriveApiCredentials(USER_WALLET_ID, OWNER, L1_SIGNATURE, TIMESTAMP)
        }
    }

    @Test
    fun `GIVEN a full run WHEN it reaches Ready THEN primes the cache with the derived credentials`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.NOT_CREATED).right(),
            walletState(PolymarketWalletStatus.DEPLOYED).right(),
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            skipItems(3)
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
            awaitComplete()
        }
        coVerify(exactly = 1) { syncBalanceAllowance(OWNER, CREDENTIALS) }
    }

    @Test
    fun `GIVEN a wallet already onboarded WHEN collected THEN primes the cache with the stored credentials`() =
        runTest {
            // Arrange
            coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
            coEvery { getWalletStatus(ADDRESSES) } returns
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right()

            // Act & Assert
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                awaitComplete()
            }
            coVerify(exactly = 1) { syncBalanceAllowance(OWNER, CREDENTIALS) }
            assertThat(session.signedPayloads).isEmpty()
        }

    @Test
    fun `GIVEN the cache prime fails WHEN collected THEN still reports Ready`() = runTest {
        // Arrange
        coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
        coEvery { getWalletStatus(ADDRESSES) } returns
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { syncBalanceAllowance(OWNER, CREDENTIALS) } returns
            PolymarketOnboardingError.Network.left()

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN the cache prime throws WHEN collected THEN still reports Ready`() = runTest {
        // Arrange
        coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
        coEvery { getWalletStatus(ADDRESSES) } returns
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { syncBalanceAllowance(OWNER, CREDENTIALS) } throws IllegalArgumentException("bad secret")

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN the status never settles WHEN collected THEN it keeps waiting`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returns
            walletState(PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS).right()

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS),
            )

            advanceTimeBy(WELL_PAST_THE_OLD_CEILING_MILLIS)
            runCurrent()
            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }
        coVerify(exactly = 0) { submitApprovals(any(), any()) }
    }

    @Test
    fun `GIVEN the nonce read fails WHEN collected THEN fails before signing anything`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.NOT_CREATED).right()
        coEvery { getRelayerNonce(ADDRESSES) } returns PolymarketOnboardingError.Network.left()

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Failed(error = PolymarketOnboardingError.Network, isRetryable = true),
            )
            awaitComplete()
        }
        assertThat(session.signedPayloads).isEmpty()
    }

    @Test
    fun `GIVEN the wallet is onboarded and credentials are stored WHEN collected THEN Ready without a tap`() =
        runTest {
            // Arrange
            coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
            coEvery { getWalletStatus(ADDRESSES) } returns
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right()

            // Act & Assert
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                awaitComplete()
            }
            assertThat(session.signedPayloads).isEmpty()
            coVerify(exactly = 0) { getRelayerNonce(any()) }
            coVerify(exactly = 0) { deployDepositWallet(any()) }
            coVerify(exactly = 0) { submitApprovals(any(), any()) }
        }

    @Test
    fun `GIVEN the wallet is onboarded but credentials are missing WHEN collected THEN taps only for them`() =
        runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returns
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right()

            // Act & Assert
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                awaitComplete()
            }
            assertThat(session.signedPayloads).containsExactly(listOf(CLOB_AUTH_PAYLOAD))
            coVerify(exactly = 1) { deriveApiCredentials(USER_WALLET_ID, OWNER, L1_SIGNATURE, TIMESTAMP) }
            coVerify(exactly = 0) { deployDepositWallet(any()) }
            coVerify(exactly = 0) { submitApprovals(any(), any()) }
        }

    @Test
    fun `GIVEN a deploy is already in flight WHEN collected THEN does not deploy again`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS).right(),
            walletState(PolymarketWalletStatus.DEPLOYED).right(),
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
            awaitComplete()
        }
        coVerify(exactly = 0) { deployDepositWallet(any()) }
        coVerify(exactly = 1) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
    }

    @Test
    fun `GIVEN the wallet is deployed WHEN collected THEN submits without waiting for a deploy`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.DEPLOYED).right(),
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
            awaitComplete()
        }
        coVerify(exactly = 0) { deployDepositWallet(any()) }
        coVerify(exactly = 1) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
    }

    @Test
    fun `GIVEN the wallet is deployed and credentials are stored WHEN collected THEN does not re-derive credentials`() =
        runTest {
            // Arrange
            coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
            coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                walletState(PolymarketWalletStatus.DEPLOYED).right(),
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
            )

            // Act & Assert
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(
                    PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
                )
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
                awaitComplete()
            }
            coVerify(exactly = 0) { deriveApiCredentials(any(), any(), any(), any()) }
            coVerify(exactly = 0) { deployDepositWallet(any()) }
            coVerify(exactly = 1) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
        }

    @Test
    fun `GIVEN a confirmed wallet the backend demoted to deployed WHEN collected THEN Ready as an existing account`() =
        runTest {
            // Arrange
            coEvery { onboardedStore.isOnboardedSync(USER_WALLET_ID) } returns true
            coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
            coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                walletState(PolymarketWalletStatus.DEPLOYED).right(),
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
            )

            // Act
            val actual = useCase(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
        }

    @Test
    fun `GIVEN approvals are in flight and credentials are stored WHEN collected THEN only waits`() = runTest {
        // Arrange
        coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.APPROVALS_IN_PROGRESS).right(),
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
            awaitComplete()
        }
        assertThat(session.signedPayloads).isEmpty()
        coVerify(exactly = 0) { submitApprovals(any(), any()) }
    }

    @Test
    fun `GIVEN approvals are in flight and credentials are missing WHEN collected THEN taps but does not resubmit`() =
        runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                walletState(PolymarketWalletStatus.APPROVALS_IN_PROGRESS).right(),
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
            )

            // Act & Assert
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(
                    PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
                )
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
                awaitComplete()
            }
            assertThat(session.signedPayloads).containsExactly(listOf(CLOB_AUTH_PAYLOAD))
            coVerify(exactly = 0) { submitApprovals(any(), any()) }
        }

    @Test
    fun `GIVEN previous approvals failed WHEN collected THEN re-signs and resubmits without deploying`() =
        runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                walletState(PolymarketWalletStatus.APPROVALS_FAILED).right(),
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
            )

            // Act & Assert
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(
                    PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
                )
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
                awaitComplete()
            }
            assertThat(session.signedPayloads).containsExactly(listOf(CLOB_AUTH_PAYLOAD, BATCH_PAYLOAD))
            coVerify(exactly = 1) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
            coVerify(exactly = 0) { deployDepositWallet(any()) }
        }

    @Test
    fun `GIVEN an unrecognised status WHEN collected THEN owes approvals but does not deploy`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.UNKNOWN).right(),
            walletState(PolymarketWalletStatus.DEPLOYED).right(),
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.UNKNOWN),
            )
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
            awaitComplete()
        }
        coVerify(exactly = 0) { deployDepositWallet(any()) }
        coVerify(exactly = 1) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
    }

    @Test
    fun `GIVEN a previous deploy failed WHEN collected THEN deploys again`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.DEPLOYMENT_FAILED).right(),
            walletState(PolymarketWalletStatus.DEPLOYED).right(),
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
            awaitComplete()
        }
        coVerify(exactly = 1) { deployDepositWallet(ADDRESSES) }
    }

    @Test
    fun `GIVEN the deploy fails while waiting WHEN collected THEN fails retryably`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.NOT_CREATED).right(),
            walletState(PolymarketWalletStatus.DEPLOYMENT_FAILED).right(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Failed(
                    error = PolymarketOnboardingError.DeploymentFailed,
                    isRetryable = true,
                ),
            )
            awaitComplete()
        }
        coVerify(exactly = 0) { submitApprovals(any(), any()) }
    }

    @Test
    fun `GIVEN the approvals fail while waiting WHEN collected THEN fails retryably`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.DEPLOYED).right(),
            walletState(PolymarketWalletStatus.APPROVALS_FAILED).right(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Failed(
                    error = PolymarketOnboardingError.ApprovalsFailed,
                    isRetryable = true,
                ),
            )
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN the approvals are refused as unlinked WHEN the wallet is linked THEN the same approvals are sent again and the run continues`() =
        runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                walletState(PolymarketWalletStatus.DEPLOYED).right(),
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
            )
            coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returnsMany listOf(
                NOT_AUTHORIZED.left(),
                PolymarketWalletStatus.APPROVALS_IN_PROGRESS.right(),
            )
            coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true

            // Act
            val actual = useCase(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
            coVerify(exactly = 2) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
            coVerify(exactly = 1) { walletRelinker.relink(USER_WALLET_ID) }
            coVerify(exactly = 0) { walletRelinker.stopAsking(any()) }
            assertThat(session.signedPayloads).hasSize(1)
        }

    @Test
    fun `GIVEN the approvals are refused again after linking WHEN collected THEN asking stops and the run fails`() =
        runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
            coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returns NOT_AUTHORIZED.left()
            coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true

            // Act
            val actual = useCase(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketOnboardingProgress.Failed(error = NOT_AUTHORIZED, isRetryable = true),
            )
            coVerify(exactly = 2) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
            coVerify(exactly = 1) { walletRelinker.stopAsking(USER_WALLET_ID) }
        }

    @Test
    fun `GIVEN the approvals are refused as unlinked WHEN the wallet is not linked THEN the run fails without a second submit`() =
        runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
            coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returns NOT_AUTHORIZED.left()

            // Act
            val actual = useCase(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketOnboardingProgress.Failed(error = NOT_AUTHORIZED, isRetryable = true),
            )
            coVerify(exactly = 1) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
            coVerify(exactly = 1) { walletRelinker.relink(USER_WALLET_ID) }
            coVerify(exactly = 0) { walletRelinker.stopAsking(any()) }
        }

    @Test
    fun `GIVEN the approvals are refused as unlinked WHEN their deadline has passed THEN the wallet is not asked to link`() =
        runTest {
            // Arrange
            var currentMillis = NOW_MILLIS
            val expiringUseCase = createUseCase(nowMillis = { currentMillis })
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
            coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } coAnswers {
                currentMillis += APPROVALS_DEADLINE_WINDOW_MILLIS
                NOT_AUTHORIZED.left()
            }

            // Act
            val actual = expiringUseCase(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketOnboardingProgress.Failed(error = NOT_AUTHORIZED, isRetryable = true),
            )
            coVerify(exactly = 1) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
            coVerify(exactly = 0) { walletRelinker.relink(any()) }
        }

    @Test
    fun `GIVEN the deadline passes while the link sheet is open WHEN linked THEN the approvals are not sent again`() =
        runTest {
            // Arrange
            var currentMillis = NOW_MILLIS
            val expiringUseCase = createUseCase(nowMillis = { currentMillis })
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
            coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returns NOT_AUTHORIZED.left()
            coEvery { walletRelinker.relink(USER_WALLET_ID) } coAnswers {
                currentMillis += APPROVALS_DEADLINE_WINDOW_MILLIS
                true
            }

            // Act
            val actual = expiringUseCase(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketOnboardingProgress.Failed(error = NOT_AUTHORIZED, isRetryable = true),
            )
            coVerify(exactly = 1) { submitApprovals(ADDRESSES, SIGNED_APPROVALS) }
            coVerify(exactly = 1) { walletRelinker.relink(USER_WALLET_ID) }
            coVerify(exactly = 0) { walletRelinker.stopAsking(any()) }
        }

    @Test
    fun `GIVEN the approvals fail for another reason WHEN collected THEN the wallet is never asked to link`() =
        runTest {
            // Arrange
            val error = PolymarketOnboardingError.Network
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
            coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returns error.left()

            // Act
            val actual = useCase(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketOnboardingProgress.Failed(error = error, isRetryable = true))
            coVerify(exactly = 0) { walletRelinker.relink(any()) }
            coVerify(exactly = 0) { walletRelinker.stopAsking(any()) }
        }

    @ParameterizedTest
    @MethodSource("transientPollFailures")
    fun `GIVEN three polls fail transiently in a row WHEN collected THEN the run continues`(
        failure: PolymarketOnboardingError,
    ) = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.DEPLOYED).right(),
            failure.left(),
            failure.left(),
            failure.left(),
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
            awaitComplete()
        }
    }

    @ParameterizedTest
    @MethodSource("transientPollFailures")
    fun `GIVEN four polls fail transiently in a row WHEN collected THEN fails with the last failure`(
        failure: PolymarketOnboardingError,
    ) = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.DEPLOYED).right(),
            failure.left(),
            failure.left(),
            failure.left(),
            failure.left(),
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Failed(error = failure, isRetryable = true),
            )
            awaitComplete()
        }
        coVerify(exactly = 5) { getWalletStatus(ADDRESSES) }
    }

    @ParameterizedTest
    @MethodSource("terminalPollFailures")
    fun `GIVEN a poll error that is neither a network blip nor a server outage WHEN collected THEN fails immediately`(
        row: TerminalPollFailureRow,
    ) = runTest {
        // Arrange
        val error = row.error
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(PolymarketWalletStatus.DEPLOYED).right(),
            error.left(),
        )

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            )
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Failed(error = error, isRetryable = row.isRetryable),
            )
            awaitComplete()
        }
        coVerify(exactly = 2) { getWalletStatus(ADDRESSES) }
    }

    private fun transientPollFailures() = listOf(
        PolymarketOnboardingError.Network,
        PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerUnavailable),
        PolymarketOnboardingError.Wallet(PolymarketWalletError.Unexpected(httpCode = 500, detail = null)),
        PolymarketOnboardingError.Wallet(PolymarketWalletError.Unexpected(httpCode = 503, detail = "unavailable")),
    )

    data class TerminalPollFailureRow(val error: PolymarketOnboardingError, val isRetryable: Boolean)

    private fun terminalPollFailures() = listOf(
        TerminalPollFailureRow(
            error = PolymarketOnboardingError.Wallet(PolymarketWalletError.Unauthorized),
            isRetryable = false,
        ),
        TerminalPollFailureRow(
            error = PolymarketOnboardingError.Wallet(PolymarketWalletError.InvalidRequest),
            isRetryable = false,
        ),
        TerminalPollFailureRow(
            error = PolymarketOnboardingError.Wallet(PolymarketWalletError.WalletNotDeployed),
            isRetryable = true,
        ),
        TerminalPollFailureRow(
            error = PolymarketOnboardingError.Wallet(PolymarketWalletError.Unexpected(httpCode = 404, detail = null)),
            isRetryable = true,
        ),
        TerminalPollFailureRow(
            error = PolymarketOnboardingError.Wallet(PolymarketWalletError.Unexpected(httpCode = null, detail = null)),
            isRetryable = true,
        ),
    )

    @Test
    fun `GIVEN the user cancels the tap WHEN collected THEN fails retryably and stops`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.NOT_CREATED).right()
        session.signing = { PolymarketSigningError.UserCancelled.left() }

        // Act & Assert
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Failed(
                    error = PolymarketOnboardingError.Signing(PolymarketSigningError.UserCancelled),
                    isRetryable = true,
                ),
            )
            awaitComplete()
        }
        coVerify(exactly = 0) { deployDepositWallet(any()) }
    }

    @Test
    fun `GIVEN a run is polling WHEN the collector cancels THEN polling stops`() = runTest {
        // Arrange
        var pollCount = 0
        coEvery { getWalletStatus(ADDRESSES) } coAnswers {
            pollCount++
            walletState(PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS).right()
        }

        // Act
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS),
            )
            cancelAndIgnoreRemainingEvents()
        }
        val pollCountAtCancellation = pollCount
        advanceTimeBy(TWELVE_POLL_INTERVALS_MILLIS)

        // Assert
        assertThat(pollCount).isEqualTo(pollCountAtCancellation)
    }

    @Test
    fun `GIVEN reading stored credentials throws WHEN collected THEN fails with Unknown instead of crashing`() =
        runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returns
                walletState(PolymarketWalletStatus.NOT_CREATED).right()
            coEvery { getApiCredentials(USER_WALLET_ID) } throws IllegalStateException("keystore")

            // Act & Assert
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(
                    PolymarketOnboardingProgress.Failed(
                        error = PolymarketOnboardingError.Unknown,
                        isRetryable = true,
                    ),
                )
                awaitComplete()
            }
        }

    private fun walletState(status: PolymarketWalletStatus) = PolymarketWalletState(
        depositWalletAddress = DEPOSIT_WALLET,
        status = status,
    )

    private class FakeSigningSession(
        private val ownerAddress: String = OWNER,
        var derivation: Either<PolymarketSigningError, Unit> = Unit.right(),
        var signing: suspend (List<PolymarketTypedPayload>) -> Either<PolymarketSigningError, List<String>> =
            { payloads ->
                payloads.map { payload ->
                    when (payload) {
                        is PolymarketTypedPayload.ClobAuth -> L1_SIGNATURE
                        is PolymarketTypedPayload.RelayedBatch -> BATCH_SIGNATURE
                    }
                }.right()
            },
    ) : PolymarketSigningSession {

        val signedPayloads = mutableListOf<List<PolymarketTypedPayload>>()
        var runs = 0

        override suspend fun <T> run(
            userWalletId: UserWalletId,
            prepare: suspend (ownerAddress: String) -> PolymarketSignRequest<T>,
        ): Either<PolymarketSigningError, PolymarketSigned<T>> {
            runs++
            derivation.onLeft { return it.left() }
            val request = prepare(ownerAddress)
            if (request.payloads.isEmpty()) return PolymarketSigned(request.value, emptyList()).right()

            signedPayloads += request.payloads
            return signing(request.payloads).map { signatures -> PolymarketSigned(request.value, signatures) }
        }
    }

    private companion object {
        const val OWNER = "0x1111111111111111111111111111111111111111"
        const val DEPOSIT_WALLET = "0xfAeA0f08159fcF2f573fE24E9E989B0d48f7651B"
        const val L1_SIGNATURE = "0xaa"
        const val BATCH_SIGNATURE = "0xbb"
        const val NOW_MILLIS = 1_735_689_600_000L
        const val SERVER_AHEAD_MILLIS = 120_000L
        const val SERVER_TIMESTAMP = "1735689720"
        const val POLL_INTERVAL_MILLIS = 2_500L
        const val APPROVALS_DEADLINE_WINDOW_MILLIS = 600_000L
        val NOT_AUTHORIZED = PolymarketOnboardingError.Wallet(PolymarketWalletError.WalletNotAuthorized)
        const val TIMESTAMP = "1735689600"
        const val TWELVE_POLL_INTERVALS_MILLIS = 30_000L
        const val WELL_PAST_THE_OLD_CEILING_MILLIS = 300_000L
        const val STATUS_LATENCY_MILLIS = 300L
        const val IN_SESSION_TIMEOUT_MILLIS = 10_000L

        val USER_WALLET_ID = UserWalletId("011")
        val NONCE: BigInteger = BigInteger.valueOf(7)

        val ADDRESSES = PolymarketAddresses(
            ownerAddress = OWNER,
            depositWalletAddress = DEPOSIT_WALLET,
            userWalletId = USER_WALLET_ID,
        )

        val APPROVALS = PolymarketApprovalsPayload(
            depositWalletAddress = DEPOSIT_WALLET,
            nonce = "7",
            deadline = "1735690200",
            calls = PolymarketApprovalCalls.build(),
        )

        val CLOB_AUTH_PAYLOAD = PolymarketTypedPayload.ClobAuth(PolymarketClobAuthData(timestamp = TIMESTAMP))
        val BATCH_PAYLOAD = PolymarketTypedPayload.RelayedBatch(APPROVALS)

        val SIGNED_APPROVALS = PolymarketSignedOnboarding.SignedApprovals(
            payload = APPROVALS,
            signature = BATCH_SIGNATURE,
        )

        val CREDENTIALS = PolymarketApiCredentials(apiKey = "key", secret = "secret", passphrase = "pass")

        const val SESSION_KEY = "0x2222222222222222222222222222222222222222"
        const val DEVICE_ID = "device-id"
        const val DEVICE_NAME = "Pixel"
        const val VALID_UNTIL = "1751241600"
        const val FAST_TRADING_NONCE_TIMEOUT_MILLIS = 3_000L
        const val FAST_TRADING_DEVICE_TIMEOUT_MILLIS = 5_000L
        const val FAST_TRADING_HANDOVER_TIMEOUT_MILLIS = 10_000L

        val AUTHORIZE_CALL = PolymarketApprovalCall(
            target = "0xfaea0f08159fcf2f573fe24e9e989b0d48f7651b",
            value = "0",
            data = "0x24017fae" +
                "0000000000000000000000002222222222222222222222222222222222222222" +
                "000000000000000000000000000000000000000000000000000000006861d380",
        )

        val AUTHORIZATION_AFTER_APPROVALS = PolymarketApprovalsPayload(
            depositWalletAddress = DEPOSIT_WALLET,
            nonce = "8",
            deadline = "1735690800",
            calls = listOf(AUTHORIZE_CALL),
        )

        val AUTHORIZATION_ALONE = PolymarketApprovalsPayload(
            depositWalletAddress = DEPOSIT_WALLET,
            nonce = "7",
            deadline = "1735690200",
            calls = listOf(AUTHORIZE_CALL),
        )

        fun signedAuthorization(payload: PolymarketApprovalsPayload, signature: String = BATCH_SIGNATURE) =
            PolymarketOnboardingFastTrading.Signed(
                PolymarketSessionKeyAuthorization(
                    ownerAddress = OWNER,
                    depositWalletAddress = DEPOSIT_WALLET,
                    sessionKeyAddress = SESSION_KEY,
                    deviceId = DEVICE_ID,
                    deviceName = DEVICE_NAME,
                    validUntil = VALID_UNTIL,
                    nonce = payload.nonce,
                    deadline = payload.deadline,
                    call = AUTHORIZE_CALL,
                    signature = signature,
                ),
            )
    }

    @Test
    fun `GIVEN the run reaches Ready WHEN collected THEN the wallet is recorded as confirmed`() = runTest {
        // Arrange
        coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS

        // Act
        useCase(USER_WALLET_ID).test {
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
            awaitComplete()
        }

        // Assert
        coVerifyOrder {
            onboardedStore.markOnboarded(USER_WALLET_ID)
            syncBalanceAllowance(OWNER, CREDENTIALS)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ExistingAccount {

        @Test
        fun `GIVEN an existing deposit wallet WHEN credentials are missing THEN they restore`() = runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()

            // Act & Assert
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                awaitComplete()
            }
            coVerify(exactly = 1) { deriveApiCredentials(USER_WALLET_ID, OWNER, L1_SIGNATURE, TIMESTAMP) }
            coVerify(exactly = 0) { deployDepositWallet(any()) }
        }
    }
    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StatusFromPostResponse {

        @Test
        fun `GIVEN the deploy answers DEPLOYMENT_FAILED WHEN collected THEN fails without another status read`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.NOT_CREATED).right()
                coEvery { deployDepositWallet(ADDRESSES) } returns PolymarketWalletStatus.DEPLOYMENT_FAILED.right()

                // Act & Assert
                useCase(USER_WALLET_ID).test {
                    assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                    assertThat(awaitItem()).isEqualTo(
                        PolymarketOnboardingProgress.Failed(
                            error = PolymarketOnboardingError.DeploymentFailed,
                            isRetryable = true,
                        ),
                    )
                    awaitComplete()
                }
                coVerify(exactly = 1) { getWalletStatus(ADDRESSES) }
                coVerify(exactly = 0) { deriveApiCredentials(any(), any(), any(), any()) }
            }

        @Test
        fun `GIVEN the approvals answer APPROVALS_FAILED WHEN collected THEN fails without another status read`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
                coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returns PolymarketWalletStatus.APPROVALS_FAILED.right()

                // Act & Assert
                useCase(USER_WALLET_ID).test {
                    assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                    assertThat(awaitItem()).isEqualTo(
                        PolymarketOnboardingProgress.Failed(
                            error = PolymarketOnboardingError.ApprovalsFailed,
                            isRetryable = true,
                        ),
                    )
                    awaitComplete()
                }
                coVerify(exactly = 1) { getWalletStatus(ADDRESSES) }
            }

        @Test
        fun `GIVEN the deploy answers READY_TO_TRADE WHEN collected THEN reaches Ready without approvals`() = runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.NOT_CREATED).right()
            coEvery { deployDepositWallet(ADDRESSES) } returns PolymarketWalletStatus.READY_TO_TRADE.right()

            // Act & Assert
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
                awaitComplete()
            }
            coVerify(exactly = 1) { getWalletStatus(ADDRESSES) }
            coVerify(exactly = 0) { submitApprovals(any(), any()) }
        }

        @Test
        fun `GIVEN the deploy answers APPROVALS_IN_PROGRESS WHEN collected THEN waits without resubmitting`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                    walletState(PolymarketWalletStatus.NOT_CREATED).right(),
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
                )
                coEvery { deployDepositWallet(ADDRESSES) } returns
                    PolymarketWalletStatus.APPROVALS_IN_PROGRESS.right()

                // Act & Assert
                useCase(USER_WALLET_ID).test {
                    assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                    assertThat(awaitItem()).isEqualTo(
                        PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
                    )
                    assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
                    awaitComplete()
                }
                coVerify(exactly = 2) { getWalletStatus(ADDRESSES) }
                coVerify(exactly = 0) { submitApprovals(any(), any()) }
            }
    }
    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AccountStatusRefresh {

        @Test
        fun `GIVEN the run reaches Ready WHEN collected THEN the account status is refreshed last`() = runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
            coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS

            // Act
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                awaitComplete()
            }

            // Assert
            coVerifyOrder {
                onboardedStore.markOnboarded(USER_WALLET_ID)
                syncBalanceAllowance(OWNER, CREDENTIALS)
                predictionAccountStatusFetcher(PredictionAccountStatusFetcher.Params(
                    userWalletId = USER_WALLET_ID,
                ))
            }
        }

        @Test
        fun `GIVEN the account status refresh fails WHEN collected THEN still reports Ready`() = runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
            coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
            coEvery { predictionAccountStatusFetcher(any()) } returns IllegalStateException("store is gone").left()

            // Act & Assert
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                awaitComplete()
            }
            coVerify(exactly = 1) { predictionAccountStatusFetcher(PredictionAccountStatusFetcher.Params(
                    userWalletId = USER_WALLET_ID,
                )) }
        }

        @Test
        fun `GIVEN the run fails WHEN collected THEN the account status is not refreshed`() = runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.NOT_CREATED).right()
            coEvery { deployDepositWallet(ADDRESSES) } returns PolymarketWalletStatus.DEPLOYMENT_FAILED.right()

            // Act & Assert
            useCase(USER_WALLET_ID).test {
                skipItems(1)
                assertThat(awaitItem()).isEqualTo(
                    PolymarketOnboardingProgress.Failed(
                        error = PolymarketOnboardingError.DeploymentFailed,
                        isRetryable = true,
                    ),
                )
                awaitComplete()
            }
            coVerify(exactly = 0) { predictionAccountStatusFetcher(any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OneSession {

        @Test
        fun `GIVEN a fresh wallet WHEN collected THEN one session signs ClobAuth and approvals together`() = runTest {
            // Arrange
            coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                walletState(PolymarketWalletStatus.NOT_CREATED).right(),
                walletState(PolymarketWalletStatus.DEPLOYED).right(),
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
            )

            // Act
            useCase(USER_WALLET_ID).test { cancelAndConsumeRemainingEvents() }

            // Assert
            assertThat(session.runs).isEqualTo(1)
            assertThat(session.signedPayloads.single().map { it::class })
                .containsExactly(PolymarketTypedPayload.ClobAuth::class, PolymarketTypedPayload.RelayedBatch::class)
                .inOrder()
        }

        @Test
        fun `GIVEN Reconnect WHEN collected THEN signs only ClobAuth and never reads the nonce`() = runTest {
            // Arrange
            coEvery { onboardedStore.isOnboardedSync(USER_WALLET_ID) } returns true
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()

            // Act
            useCase(USER_WALLET_ID).test {
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
                assertThat(awaitItem()).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                awaitComplete()
            }

            // Assert
            assertThat(session.signedPayloads.single()).containsExactly(
                PolymarketTypedPayload.ClobAuth(PolymarketClobAuthData(timestamp = TIMESTAMP)),
            )
            coVerify(exactly = 0) { getRelayerNonce(any()) }
        }

        @Test
        fun `GIVEN credentials are stored but approvals are owed WHEN collected THEN signs only the approvals`() =
            runTest {
                // Arrange
                coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
                coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                    walletState(PolymarketWalletStatus.DEPLOYED).right(),
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
                )

                // Act
                useCase(USER_WALLET_ID).test { cancelAndConsumeRemainingEvents() }

                // Assert
                assertThat(session.signedPayloads.single().single())
                    .isInstanceOf(PolymarketTypedPayload.RelayedBatch::class.java)
                coVerify(exactly = 0) { deriveApiCredentials(any(), any(), any(), any()) }
            }

        @Test
        fun `GIVEN the status read fails inside the session WHEN collected THEN fails retryably and signs nothing`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } returns PolymarketOnboardingError.Network.left()

                // Act
                val progress = useCase(USER_WALLET_ID).toList()

                // Assert
                assertThat(progress).containsExactly(
                    PolymarketOnboardingProgress.AwaitingSignature,
                    PolymarketOnboardingProgress.Failed(PolymarketOnboardingError.Network, isRetryable = true),
                ).inOrder()
                assertThat(session.signedPayloads).isEmpty()
            }

        @Test
        fun `GIVEN the status read hangs WHEN collected THEN fails with Network after the in-session timeout`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } coAnswers { awaitCancellation() }

                // Act
                val progress = useCase(USER_WALLET_ID).toList()

                // Assert
                assertThat(progress).containsExactly(
                    PolymarketOnboardingProgress.AwaitingSignature,
                    PolymarketOnboardingProgress.Failed(PolymarketOnboardingError.Network, isRetryable = true),
                ).inOrder()
                assertThat(currentTime).isEqualTo(10_000)
                assertThat(session.signedPayloads).isEmpty()
            }

        @Test
        fun `GIVEN the nonce read hangs WHEN collected THEN fails with Network after the in-session timeout`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.NOT_CREATED).right()
                coEvery { getRelayerNonce(ADDRESSES) } coAnswers { awaitCancellation() }

                // Act
                val progress = useCase(USER_WALLET_ID).toList()

                // Assert
                assertThat(progress).containsExactly(
                    PolymarketOnboardingProgress.AwaitingSignature,
                    PolymarketOnboardingProgress.Failed(PolymarketOnboardingError.Network, isRetryable = true),
                ).inOrder()
                assertThat(currentTime).isEqualTo(10_000)
                assertThat(session.signedPayloads).isEmpty()
            }

        @Test
        fun `GIVEN the derivation is cancelled WHEN collected THEN fails with UserCancelled`() = runTest {
            // Arrange
            session.derivation = PolymarketSigningError.UserCancelled.left()

            // Act
            val progress = useCase(USER_WALLET_ID).toList()

            // Assert
            assertThat(progress.first()).isEqualTo(PolymarketOnboardingProgress.AwaitingSignature)
            assertThat((progress.last() as PolymarketOnboardingProgress.Failed).error)
                .isEqualTo(PolymarketSigningError.UserCancelled.toOnboardingError())
            assertThat(progress).hasSize(2)
            coVerify(exactly = 0) { getWalletStatus(any()) }
        }

        @Test
        fun `GIVEN approvals in flight and no credentials WHEN collected THEN signs only ClobAuth without a nonce`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                    walletState(PolymarketWalletStatus.APPROVALS_IN_PROGRESS).right(),
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
                )

                // Act
                useCase(USER_WALLET_ID).test { cancelAndConsumeRemainingEvents() }

                // Assert
                assertThat(session.signedPayloads.single().single())
                    .isInstanceOf(PolymarketTypedPayload.ClobAuth::class.java)
                coVerify(exactly = 0) { submitApprovals(any(), any()) }
            }

        @Test
        fun `GIVEN a likely fresh account WHEN collected THEN the nonce is read while the status is in flight`() =
            runTest {
                // Arrange
                val reads = mutableListOf<String>()
                coEvery { getWalletStatus(ADDRESSES) } coAnswers {
                    reads += "status started"
                    delay(STATUS_LATENCY_MILLIS)
                    reads += "status answered"
                    walletState(PolymarketWalletStatus.NOT_CREATED).right()
                } andThenMany listOf(
                    walletState(PolymarketWalletStatus.DEPLOYED).right(),
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
                )
                coEvery { getRelayerNonce(ADDRESSES) } coAnswers {
                    reads += "nonce"
                    NONCE.right()
                }

                // Act
                val last = useCase(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(last).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true))
                assertThat(reads.indexOf("nonce")).isLessThan(reads.indexOf("status answered"))
                assertThat(session.signedPayloads.single().map { it::class })
                    .containsExactly(PolymarketTypedPayload.ClobAuth::class, PolymarketTypedPayload.RelayedBatch::class)
                    .inOrder()
            }

        @Test
        fun `GIVEN the nonce read ahead fails and no approvals are owed WHEN collected THEN the run still reaches Ready`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } coAnswers {
                    delay(STATUS_LATENCY_MILLIS)
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
                }
                coEvery { getRelayerNonce(ADDRESSES) } returns PolymarketOnboardingError.Network.left()

                // Act
                val actual = useCase(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                assertThat(session.signedPayloads).containsExactly(listOf(CLOB_AUTH_PAYLOAD))
                coVerify(exactly = 1) { getRelayerNonce(ADDRESSES) }
            }

        @Test
        fun `GIVEN the nonce read ahead hangs and no approvals are owed WHEN collected THEN Ready without waiting for it`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } coAnswers {
                    delay(STATUS_LATENCY_MILLIS)
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
                }
                coEvery { getRelayerNonce(ADDRESSES) } coAnswers { awaitCancellation() }

                // Act
                val actual = useCase(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                assertThat(currentTime).isLessThan(IN_SESSION_TIMEOUT_MILLIS)
                coVerify(exactly = 1) { getRelayerNonce(ADDRESSES) }
            }

        @Test
        fun `GIVEN previous approvals failed and credentials are stored WHEN collected THEN re-signs and resubmits the batch`() =
            runTest {
                // Arrange
                coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
                coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                    walletState(PolymarketWalletStatus.APPROVALS_FAILED).right(),
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
                )

                // Act
                useCase(USER_WALLET_ID).test { cancelAndConsumeRemainingEvents() }

                // Assert
                assertThat(session.signedPayloads.single().single())
                    .isInstanceOf(PolymarketTypedPayload.RelayedBatch::class.java)
                coVerify(exactly = 1) { submitApprovals(ADDRESSES, any()) }
            }

        @Test
        fun `GIVEN the backend reports another deposit wallet WHEN collected THEN nothing is signed`() = runTest {
            // Arrange
            val mismatch = PolymarketOnboardingError.AddressMismatch(expected = DEPOSIT_WALLET, actual = OWNER)
            coEvery { getWalletStatus(ADDRESSES) } returns mismatch.left()

            // Act
            val progress = useCase(USER_WALLET_ID).toList()

            // Assert
            assertThat(progress).containsExactly(
                PolymarketOnboardingProgress.AwaitingSignature,
                PolymarketOnboardingProgress.Failed(error = mismatch, isRetryable = false),
            ).inOrder()
            assertThat(session.signedPayloads).isEmpty()
            coVerify(exactly = 0) { getRelayerNonce(any()) }
        }

        @Test
        fun `GIVEN nothing is owed and credentials are stored WHEN collected THEN the session signs nothing`() =
            runTest {
                // Arrange
                coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
                coEvery { getWalletStatus(ADDRESSES) } returns
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right()

                // Act
                useCase(USER_WALLET_ID).test { cancelAndConsumeRemainingEvents() }

                // Assert
                assertThat(session.runs).isEqualTo(1)
                assertThat(session.signedPayloads).isEmpty()
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FastTrading {

        @Test
        fun `GIVEN a fresh wallet WHEN fast trading is requested THEN one session also signs the authorization after the approvals`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                    walletState(PolymarketWalletStatus.NOT_CREATED).right(),
                    walletState(PolymarketWalletStatus.DEPLOYED).right(),
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
                )
                arrangeRelayer()
                session.signing = { payloads -> payloads.indices.map { index -> "0xs$index" }.right() }
                val signedApprovals = PolymarketSignedOnboarding.SignedApprovals(payload = APPROVALS, signature = "0xs1")
                coEvery { deriveApiCredentials(USER_WALLET_ID, OWNER, "0xs0", TIMESTAMP) } returns CREDENTIALS.right()

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(session.signedPayloads.single()).containsExactly(
                    CLOB_AUTH_PAYLOAD,
                    BATCH_PAYLOAD,
                    PolymarketTypedPayload.RelayedBatch(AUTHORIZATION_AFTER_APPROVALS),
                ).inOrder()
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = true,
                        fastTrading = signedAuthorization(AUTHORIZATION_AFTER_APPROVALS, signature = "0xs2"),
                    ),
                )
                coVerify(exactly = 1) { submitApprovals(ADDRESSES, signedApprovals) }
            }

        @ParameterizedTest
        @MethodSource("fastTradingRows")
        fun `GIVEN a backend status WHEN fast trading is requested THEN the authorization takes the nonce the wallet has once ready`(
            row: FastTradingRow,
        ) = runTest {
            // Arrange
            coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS.takeIf { row.hasCredentials }
            coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                walletState(row.status).right(),
                walletState(PolymarketWalletStatus.DEPLOYED).right(),
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
            )
            arrangeRelayer()

            // Act
            val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

            // Assert
            assertThat(session.signedPayloads.flatten()).containsExactlyElementsIn(row.signed).inOrder()
            assertThat(last).isEqualTo(
                PolymarketOnboardingProgress.Ready(
                    isNewAccount = row.status != PolymarketWalletStatus.READY_TO_TRADE,
                    fastTrading = row.fastTrading,
                ),
            )
        }

        @Test
        fun `GIVEN approvals are in flight WHEN fast trading is requested THEN nothing is authorized and the nonce is not read`() =
            runTest {
                // Arrange
                coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
                coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                    walletState(PolymarketWalletStatus.APPROVALS_IN_PROGRESS).right(),
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
                )

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = true,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
                assertThat(session.signedPayloads).isEmpty()
                coVerify(exactly = 0) { getRelayerNonce(any()) }
            }

        @Test
        fun `GIVEN a ready wallet and a failing nonce read WHEN fast trading is requested THEN Ready without a tap and fast trading off`() =
            runTest {
                // Arrange
                coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
                coEvery { getRelayerNonce(ADDRESSES) } returns PolymarketOnboardingError.Network.left()

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = false,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
                assertThat(session.signedPayloads).isEmpty()
            }

        @Test
        fun `GIVEN a ready wallet and a hanging nonce read WHEN fast trading is requested THEN the session is held only for the fast trading timeout`() =
            runTest {
                // Arrange
                coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
                coEvery { getRelayerNonce(ADDRESSES) } coAnswers { awaitCancellation() }

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = false,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
                assertThat(currentTime).isEqualTo(FAST_TRADING_NONCE_TIMEOUT_MILLIS)
            }

        @Test
        fun `GIVEN the session key cannot be read WHEN fast trading is requested THEN the run signs as without it`() =
            runTest {
                // Arrange
                coEvery { sessionKeyStore.getOrCreate(USER_WALLET_ID) } returns
                    PolymarketSessionKeyError.Failure(IllegalStateException("unreadable")).left()
                arrangeFreshWalletRun()

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(session.signedPayloads.single()).containsExactly(CLOB_AUTH_PAYLOAD, BATCH_PAYLOAD).inOrder()
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = true,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
            }

        @Test
        fun `GIVEN the device id cannot be read WHEN fast trading is requested THEN the run signs as without it`() =
            runTest {
                // Arrange
                coEvery { deviceIdProvider.deviceId() } throws IllegalStateException("unreadable")
                arrangeFreshWalletRun()

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(session.signedPayloads.single()).containsExactly(CLOB_AUTH_PAYLOAD, BATCH_PAYLOAD).inOrder()
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = true,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
            }

        @Test
        fun `GIVEN fast trading is not requested WHEN collected THEN no session key is created or signed for`() =
            runTest {
                // Arrange
                arrangeFreshWalletRun()

                // Act
                val last = useCase(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(session.signedPayloads.single()).containsExactly(CLOB_AUTH_PAYLOAD, BATCH_PAYLOAD).inOrder()
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = true,
                        fastTrading = PolymarketOnboardingFastTrading.NotRequested,
                    ),
                )
                coVerify(exactly = 0) { sessionKeyStore.getOrCreate(any()) }
            }

        @ParameterizedTest
        @CsvSource("1160000, true", "1180000, false")
        fun `GIVEN the wallet gets ready late WHEN fast trading is requested THEN the authorization is handed over only before its deadline`(
            readyAtMillis: Long,
            isHandedOver: Boolean,
        ) = runTest {
            // Arrange
            var reads = 0
            coEvery { getWalletStatus(ADDRESSES) } coAnswers {
                when {
                    reads++ == 0 -> walletState(PolymarketWalletStatus.NOT_CREATED).right()
                    currentTime < readyAtMillis -> walletState(PolymarketWalletStatus.DEPLOYED).right()
                    else -> walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
                }
            }
            arrangeRelayer()
            val useCase = createUseCase(nowMillis = { NOW_MILLIS + currentTime })

            // Act
            val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

            // Assert
            val expected = if (isHandedOver) {
                signedAuthorization(AUTHORIZATION_AFTER_APPROVALS)
            } else {
                PolymarketOnboardingFastTrading.NotEnabled
            }
            assertThat(last).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = true, fastTrading = expected))
        }

        @Test
        fun `GIVEN the approvals fail after signing WHEN fast trading is requested THEN the run fails and hands nothing over`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
                coEvery { submitApprovals(ADDRESSES, SIGNED_APPROVALS) } returns
                    PolymarketWalletStatus.APPROVALS_FAILED.right()

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Failed(
                        error = PolymarketOnboardingError.ApprovalsFailed,
                        isRetryable = true,
                    ),
                )
            }

        @Test
        fun `GIVEN the deploy answers READY_TO_TRADE WHEN fast trading is requested THEN the authorization after unsent approvals is not handed over`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.NOT_CREATED).right()
                coEvery { deployDepositWallet(ADDRESSES) } returns PolymarketWalletStatus.READY_TO_TRADE.right()
                arrangeRelayer()

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(session.signedPayloads.single()).contains(
                    PolymarketTypedPayload.RelayedBatch(AUTHORIZATION_AFTER_APPROVALS),
                )
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = true,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
                coVerify(exactly = 0) { submitApprovals(any(), any()) }
            }

        @Test
        fun `GIVEN a ready wallet whose nonce moves on WHEN fast trading is requested THEN the authorization on the taken nonce is not handed over`() =
            runTest {
                // Arrange
                coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
                coEvery { getRelayerNonce(ADDRESSES) } returnsMany listOf(NONCE.right(), (NONCE + BigInteger.ONE).right())

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(session.signedPayloads.single())
                    .containsExactly(PolymarketTypedPayload.RelayedBatch(AUTHORIZATION_ALONE))
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = false,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
            }

        @Test
        fun `GIVEN the nonce cannot be read again WHEN the wallet is ready THEN the unverified authorization is not handed over`() =
            runTest {
                // Arrange
                arrangeFreshWalletRun()
                coEvery { getRelayerNonce(ADDRESSES) } returnsMany listOf(
                    NONCE.right(),
                    PolymarketOnboardingError.Network.left(),
                )

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = true,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
            }

        @Test
        fun `GIVEN a ready wallet and a negative nonce WHEN fast trading is requested THEN Ready without a tap and fast trading off`() =
            runTest {
                // Arrange
                coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
                coEvery { getRelayerNonce(ADDRESSES) } returns BigInteger.valueOf(-1).right()

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = false,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
                assertThat(session.signedPayloads).isEmpty()
            }

        @Test
        fun `GIVEN the nonce read hangs WHEN the wallet is ready THEN the run reports Ready without the authorization after the timeout`() =
            runTest {
                // Arrange
                arrangeFreshWalletRun()
                var reads = 0
                coEvery { getRelayerNonce(ADDRESSES) } coAnswers {
                    if (reads++ == 0) NONCE.right() else awaitCancellation()
                }

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = true,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
                assertThat(currentTime).isEqualTo(FAST_TRADING_HANDOVER_TIMEOUT_MILLIS)
            }

        @Test
        fun `GIVEN the approvals answer READY_TO_TRADE without being relayed WHEN fast trading is requested THEN the authorization is not handed over`() =
            runTest {
                // Arrange
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
                coEvery { submitApprovals(ADDRESSES, any()) } returns PolymarketWalletStatus.READY_TO_TRADE.right()

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = true,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
                coVerify(exactly = 1) { submitApprovals(ADDRESSES, any()) }
            }

        @ParameterizedTest
        @CsvSource("560000, true", "580000, false")
        fun `GIVEN a ready wallet that finishes late WHEN fast trading is requested THEN the lone authorization is handed over only before its deadline`(
            finishAtMillis: Long,
            isHandedOver: Boolean,
        ) = runTest {
            // Arrange
            coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS
            coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
            coEvery { syncBalanceAllowance(OWNER, CREDENTIALS) } coAnswers {
                delay(finishAtMillis)
                Unit.right()
            }
            val useCase = createUseCase(nowMillis = { NOW_MILLIS + currentTime })

            // Act
            val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

            // Assert
            val expected = if (isHandedOver) {
                signedAuthorization(AUTHORIZATION_ALONE)
            } else {
                PolymarketOnboardingFastTrading.NotEnabled
            }
            assertThat(last).isEqualTo(PolymarketOnboardingProgress.Ready(isNewAccount = false, fastTrading = expected))
        }

        @Test
        fun `GIVEN the session key store hangs WHEN fast trading is requested THEN the run goes on without it after the device timeout`() =
            runTest {
                // Arrange
                coEvery { sessionKeyStore.getOrCreate(USER_WALLET_ID) } coAnswers { awaitCancellation() }
                arrangeFreshWalletRun()

                // Act
                val last = useCase(USER_WALLET_ID, isFastTradingRequested = true).toList().last()

                // Assert
                assertThat(session.signedPayloads.single()).containsExactly(CLOB_AUTH_PAYLOAD, BATCH_PAYLOAD).inOrder()
                assertThat(last).isEqualTo(
                    PolymarketOnboardingProgress.Ready(
                        isNewAccount = true,
                        fastTrading = PolymarketOnboardingFastTrading.NotEnabled,
                    ),
                )
                assertThat(currentTime).isEqualTo(FAST_TRADING_DEVICE_TIMEOUT_MILLIS)
            }

        @Test
        fun `GIVEN a signed authorization WHEN the progress is printed THEN the signature stays out of the text`() {
            // Arrange
            val ready = PolymarketOnboardingProgress.Ready(
                isNewAccount = true,
                fastTrading = signedAuthorization(AUTHORIZATION_AFTER_APPROVALS, signature = "0xfeedbeef"),
            )

            // Act
            val text = ready.toString()

            // Assert
            assertThat(text).isEqualTo("Ready(isNewAccount=true, fastTrading=Signed(nonce=8, deadline=1735690800))")
        }

        @Test
        fun `GIVEN a skewed server clock WHEN fast trading is requested THEN deadlines and the hold follow it`() =
            runTest {
                // Arrange
                val serverNow = { NOW_MILLIS + SERVER_AHEAD_MILLIS + currentTime }
                val serverClock = PolymarketServerClock(serverNow).asClock()
                val lock = PolymarketDepositWalletLock(
                    pendingAuthorizations = FakePolymarketPendingAuthorizationStore(),
                    withdrawals = FakePredictionWithdrawalStore(),
                    appScope = backgroundScope,
                    clock = serverClock,
                )
                coEvery { getWalletStatus(ADDRESSES) } returns walletState(PolymarketWalletStatus.DEPLOYED).right()
                coEvery { deriveApiCredentials(USER_WALLET_ID, OWNER, any(), SERVER_TIMESTAMP) } returns
                    CREDENTIALS.right()
                coEvery { submitApprovals(ADDRESSES, any()) } returns PolymarketOnboardingError.Network.left()
                val useCase = createUseCase(nowMillis = serverNow, depositWalletLock = lock, clock = serverClock)

                // Act
                useCase(USER_WALLET_ID, isFastTradingRequested = true).toList()
                val heldBeforeDeadline = run {
                    advanceTimeBy(APPROVALS_DEADLINE_WINDOW_MILLIS - currentTime - 1_000)
                    lock.heldBy(USER_WALLET_ID)
                }
                advanceTimeBy(1_000)

                // Assert
                val signed = session.signedPayloads.single()
                assertThat((signed[0] as PolymarketTypedPayload.ClobAuth).data.timestamp).isEqualTo(SERVER_TIMESTAMP)
                assertThat((signed[1] as PolymarketTypedPayload.RelayedBatch).batch.deadline).isEqualTo("1735690320")
                assertThat((signed[2] as PolymarketTypedPayload.RelayedBatch).batch.deadline).isEqualTo("1735690920")
                assertThat(heldBeforeDeadline).isEqualTo(Busy.APPROVALS)
                assertThat(lock.heldBy(USER_WALLET_ID)).isNull()
            }

        /** The wallet nonce moves on once this run's approvals are relayed, as the relayer's own does. */
        private fun arrangeRelayer() {
            var nonce = NONCE
            coEvery { getRelayerNonce(ADDRESSES) } answers { nonce.right() }
            coEvery { submitApprovals(ADDRESSES, any()) } answers {
                nonce += BigInteger.ONE
                PolymarketWalletStatus.APPROVALS_IN_PROGRESS.right()
            }
        }

        private fun arrangeFreshWalletRun() {
            coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
                walletState(PolymarketWalletStatus.NOT_CREATED).right(),
                walletState(PolymarketWalletStatus.DEPLOYED).right(),
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
            )
        }

        private fun fastTradingRows(): List<FastTradingRow> = PolymarketWalletStatus.entries.flatMap { status ->
            listOf(false, true).map { hasCredentials ->
                val owesApprovals = status != PolymarketWalletStatus.READY_TO_TRADE &&
                    status != PolymarketWalletStatus.APPROVALS_IN_PROGRESS
                val authorization = when {
                    status == PolymarketWalletStatus.APPROVALS_IN_PROGRESS -> null
                    owesApprovals -> AUTHORIZATION_AFTER_APPROVALS
                    else -> AUTHORIZATION_ALONE
                }
                FastTradingRow(
                    status = status,
                    hasCredentials = hasCredentials,
                    signed = listOfNotNull(
                        CLOB_AUTH_PAYLOAD.takeIf { !hasCredentials },
                        BATCH_PAYLOAD.takeIf { owesApprovals },
                        authorization?.let(PolymarketTypedPayload::RelayedBatch),
                    ),
                    fastTrading = authorization?.let(::signedAuthorization) ?: PolymarketOnboardingFastTrading.NotEnabled,
                )
            }
        }
    }

    data class FastTradingRow(
        val status: PolymarketWalletStatus,
        val hasCredentials: Boolean,
        val signed: List<PolymarketTypedPayload>,
        val fastTrading: PolymarketOnboardingFastTrading,
    )

    @ParameterizedTest
    @MethodSource("stateMachine")
    fun `GIVEN a backend status and stored credentials WHEN collected THEN signs and settles exactly what is owed`(
        row: StateMachineRow,
    ) = runTest {
        assertSettles(row)
    }

    @ParameterizedTest
    @MethodSource("pinnedRows")
    fun `GIVEN a pinned backend status WHEN collected THEN signs and settles exactly the pinned steps`(
        row: StateMachineRow,
    ) = runTest {
        assertSettles(row)
    }

    private suspend fun TestScope.assertSettles(row: StateMachineRow) {
        // Arrange
        coEvery { getApiCredentials(USER_WALLET_ID) } returns CREDENTIALS.takeIf { row.hasCredentials }
        coEvery { getWalletStatus(ADDRESSES) } returnsMany listOf(
            walletState(row.status).right(),
            walletState(PolymarketWalletStatus.DEPLOYED).right(),
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right(),
        )
        coEvery { submitApprovals(ADDRESSES, any()) } returns PolymarketWalletStatus.APPROVALS_IN_PROGRESS.right()

        // Act
        val last = useCase(USER_WALLET_ID).toList().last()

        // Assert
        assertThat(last).isEqualTo(
            PolymarketOnboardingProgress.Ready(isNewAccount = row.status != PolymarketWalletStatus.READY_TO_TRADE),
        )
        if (row.signed.isEmpty()) {
            assertThat(session.signedPayloads).isEmpty()
        } else {
            assertThat(session.signedPayloads).hasSize(1)
            assertThat(session.signedPayloads.single().map { it::class }).containsExactlyElementsIn(row.signed).inOrder()
        }
        if (row.readsNonce || row.hasCredentials) {
            coVerify(exactly = if (row.readsNonce) 1 else 0) { getRelayerNonce(ADDRESSES) }
        }
        coVerify(exactly = if (row.deploys) 1 else 0) { deployDepositWallet(ADDRESSES) }
        coVerify(exactly = if (row.hasCredentials) 0 else 1) { deriveApiCredentials(any(), any(), any(), any()) }
        coVerify(exactly = if (row.submitsApprovals) 1 else 0) { submitApprovals(ADDRESSES, any()) }
    }

    data class StateMachineRow(
        val status: PolymarketWalletStatus,
        val hasCredentials: Boolean,
        val signed: List<KClass<out PolymarketTypedPayload>>,
        val readsNonce: Boolean,
        val deploys: Boolean,
        val submitsApprovals: Boolean,
    )

    private fun stateMachine(): List<StateMachineRow> = PolymarketWalletStatus.entries.flatMap { status ->
        listOf(false, true).map { hasCredentials ->
            val owes = status != PolymarketWalletStatus.READY_TO_TRADE &&
                status != PolymarketWalletStatus.APPROVALS_IN_PROGRESS
            StateMachineRow(
                status = status,
                hasCredentials = hasCredentials,
                signed = listOfNotNull(
                    PolymarketTypedPayload.ClobAuth::class.takeIf { !hasCredentials },
                    PolymarketTypedPayload.RelayedBatch::class.takeIf { owes },
                ),
                readsNonce = owes,
                deploys = status == PolymarketWalletStatus.NOT_CREATED ||
                    status == PolymarketWalletStatus.DEPLOYMENT_FAILED,
                submitsApprovals = owes,
            )
        }
    }

    private fun pinnedRows(): List<StateMachineRow> = listOf(
        StateMachineRow(
            status = PolymarketWalletStatus.DEPLOYMENT_FAILED,
            hasCredentials = false,
            signed = listOf(PolymarketTypedPayload.ClobAuth::class, PolymarketTypedPayload.RelayedBatch::class),
            readsNonce = true,
            deploys = true,
            submitsApprovals = true,
        ),
        StateMachineRow(
            status = PolymarketWalletStatus.NOT_CREATED,
            hasCredentials = false,
            signed = listOf(PolymarketTypedPayload.ClobAuth::class, PolymarketTypedPayload.RelayedBatch::class),
            readsNonce = true,
            deploys = true,
            submitsApprovals = true,
        ),
        StateMachineRow(
            status = PolymarketWalletStatus.READY_TO_TRADE,
            hasCredentials = false,
            signed = listOf(PolymarketTypedPayload.ClobAuth::class),
            readsNonce = false,
            deploys = false,
            submitsApprovals = false,
        ),
        StateMachineRow(
            status = PolymarketWalletStatus.READY_TO_TRADE,
            hasCredentials = true,
            signed = emptyList(),
            readsNonce = false,
            deploys = false,
            submitsApprovals = false,
        ),
        StateMachineRow(
            status = PolymarketWalletStatus.APPROVALS_IN_PROGRESS,
            hasCredentials = false,
            signed = listOf(PolymarketTypedPayload.ClobAuth::class),
            readsNonce = false,
            deploys = false,
            submitsApprovals = false,
        ),
        StateMachineRow(
            status = PolymarketWalletStatus.APPROVALS_FAILED,
            hasCredentials = true,
            signed = listOf(PolymarketTypedPayload.RelayedBatch::class),
            readsNonce = true,
            deploys = false,
            submitsApprovals = true,
        ),
    )
}