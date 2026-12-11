package com.tangem.domain.polymarket.interactor

import com.tangem.domain.polymarket.sessionkey.FakePolymarketPendingAuthorizationStore
import arrow.core.Either
import arrow.core.NonEmptyList
import arrow.core.left
import arrow.core.nonEmptyListOf
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.core.error.DataError
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.FakePredictionWithdrawalStore
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.PolymarketDepositWalletLock.Busy
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketSessionKeyRepository
import com.tangem.domain.polymarket.SchedulerClock
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PolymarketSessionCredentialsError
import com.tangem.domain.polymarket.model.PolymarketSessionKey
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.domain.polymarket.model.PolymarketSessionKeyBatch
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyLifecycleError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyProgress
import com.tangem.domain.polymarket.model.PolymarketSessionKeyRevocation
import com.tangem.domain.polymarket.model.PolymarketSessionKeyStatus
import com.tangem.domain.polymarket.model.PolymarketSessionSigner
import com.tangem.domain.polymarket.model.PolymarketSignedOnboarding
import com.tangem.domain.polymarket.model.PolymarketSignedSessionKeyBatches
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.PolymarketWalletState
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.model.PredictionWithdrawalBatch
import com.tangem.domain.polymarket.model.PredictionWithdrawalRecord
import com.tangem.domain.polymarket.sessionkey.PolymarketDeviceIdProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketPendingAuthorization
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.usecase.DeriveApiCredentialsUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketApiCredentialsUseCase
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigInteger
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
internal class ManagePolymarketSessionKeyInteractorTest {

    private val signBatches: SignPolymarketSessionKeyBatchesInteractor = mockk()
    private val sessionKeyRepository: PolymarketSessionKeyRepository = mockk()
    private val polymarketRepository: PolymarketRepository = mockk()
    private val sessionKeyStore: PolymarketSessionKeyStore = mockk()
    private val deviceIdProvider: PolymarketDeviceIdProvider = mockk()
    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider = mockk()
    private val tradingStore: PolymarketSessionKeyTradingStore = mockk(relaxed = true)
    private val getApiCredentials: GetPolymarketApiCredentialsUseCase = mockk()
    private val deriveApiCredentials: DeriveApiCredentialsUseCase = mockk()
    private val pendingAuthorizations = FakePolymarketPendingAuthorizationStore()
    private val withdrawals = FakePredictionWithdrawalStore()
    private val depositWalletLocks = mutableMapOf<TestCoroutineScheduler, PolymarketDepositWalletLock>()
    private val TestScope.depositWalletLock: PolymarketDepositWalletLock
        get() = depositWalletLocks.getOrPut(testScheduler) {
            PolymarketDepositWalletLock(
                pendingAuthorizations = pendingAuthorizations,
                withdrawals = withdrawals,
                appScope = backgroundScope,
                clock = SchedulerClock(testScheduler, NOW),
            )
        }
    private val walletRelinker: PolymarketWalletRelinker = mockk()

    @BeforeEach
    fun setup() {
        clearMocks(
            signBatches,
            sessionKeyRepository,
            polymarketRepository,
            sessionKeyStore,
            deviceIdProvider,
            sessionCredentialsProvider,
            tradingStore,
            getApiCredentials,
            deriveApiCredentials,
            walletRelinker,
        )
        pendingAuthorizations.afterClear = {}
        coEvery { walletRelinker.relink(USER_WALLET_ID) } returns false
        every { walletRelinker.stopAsking(USER_WALLET_ID) } returns Unit
        coEvery { sessionKeyStore.getOrCreate(USER_WALLET_ID) } returns KEY.right()
        coEvery { sessionKeyStore.heldAddress(USER_WALLET_ID) } returns KEY
        coEvery { deviceIdProvider.deviceId() } returns DEVICE_ID
        every { deviceIdProvider.deviceName } returns DEVICE_NAME
        coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns
            PolymarketClobIdentity.Session(address = KEY, credentials = SESSION_CREDENTIALS).right()
        coEvery { getApiCredentials(USER_WALLET_ID) } returns OWNER_CREDENTIALS
        coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns listOf(signer(KEY)).right()
        coEvery { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) } returns
            walletState(emptyList()).right()
    }

    @ParameterizedTest
    @EnumSource(LifecycleEntry::class)
    fun `GIVEN a withdrawal record holds the wallet WHEN a lifecycle op starts THEN OperationInProgress, nothing sent`(
        entry: LifecycleEntry,
    ) = runTest {
        // Arrange
        withdrawals.save(USER_WALLET_ID, heldWithdrawal())
        val interactor = createInteractor()

        // Act
        val actual = when (entry) {
            LifecycleEntry.ENABLE -> interactor.enable(USER_WALLET_ID)
            LifecycleEntry.REVOKE -> interactor.revoke(USER_WALLET_ID, KEY)
            LifecycleEntry.RESUME -> interactor.resume(USER_WALLET_ID)
            LifecycleEntry.RENEW -> interactor.renew(USER_WALLET_ID)
            LifecycleEntry.REPLACE -> interactor.replace(
                userWalletId = USER_WALLET_ID,
                replacement = PolymarketSessionKeyDeviceState.Replace.ByRevocation(key(address = PREVIOUS)),
            )
        }.toList().last()

        // Assert
        assertThat(actual).isEqualTo(
            PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
        )
        coVerify(exactly = 0) { signBatches(any(), any()) }
        coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
        coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
    }

    enum class LifecycleEntry { ENABLE, REVOKE, RESUME, RENEW, REPLACE }

    @Nested
    inner class DepositWalletHold {

        @Test
        fun `GIVEN a revocation accepted WHEN a batch starts THEN it is busy until the key is revoked`() = runTest {
            // Arrange
            val revocation = revocation(address = FOREIGN)
            givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(FOREIGN)), signed(revocation))
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKING).right()
            givenWalletReads(listOf(key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKED)))
            val interactor = createInteractor()

            // Act
            val revoking = launch { interactor.revoke(USER_WALLET_ID, FOREIGN).toList() }
            runCurrent()
            val whileRevoking = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}
            revoking.join()
            val afterRevoked = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}

            // Assert
            assertThat(whileRevoking).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
            assertThat(afterRevoked).isEqualTo(Unit.right())
        }

        @Test
        fun `GIVEN an authorization accepted WHEN enable THEN the wallet is held until the key is active`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization()) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.PENDING)), listOf(key()))
            val interactor = createInteractor()

            // Act
            val enabling = launch { interactor.enable(USER_WALLET_ID).toList() }
            runCurrent()
            val whilePending = depositWalletLock.heldBy(USER_WALLET_ID)
            enabling.join()
            val afterActive = depositWalletLock.heldBy(USER_WALLET_ID)

            // Assert
            assertThat(whilePending).isEqualTo(Busy.FAST_TRADING_CHANGE)
            assertThat(afterActive).isNull()
        }

        @Test
        fun `GIVEN the authorization goes unanswered WHEN enable again THEN it is in progress until the deadline`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                    PolymarketSessionKeyError.Network.left()
                val interactor = createInteractor()

                // Act
                val first = interactor.enable(USER_WALLET_ID).toList().last()
                val second = interactor.enable(USER_WALLET_ID).toList().last()
                advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime - 1)
                val heldBeforeDeadline = depositWalletLock.heldBy(USER_WALLET_ID)
                advanceTimeBy(1)
                val heldAtDeadline = depositWalletLock.heldBy(USER_WALLET_ID)

                // Assert
                assertThat(first).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network).left(),
                    ),
                )
                assertThat(second).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
                )
                assertThat(heldBeforeDeadline).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(heldAtDeadline).isNull()
                coVerify(exactly = 1) { signBatches(any(), any()) }
            }

        @Test
        fun `GIVEN the signed authorization goes unanswered WHEN enableSigned THEN the wallet stays held`() =
            runTest {
                // Arrange
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                    PolymarketSessionKeyError.Network.left()

                // Act
                createInteractor().enableSigned(USER_WALLET_ID, authorization()).toList()

                // Assert
                assertThat(depositWalletLock.heldBy(USER_WALLET_ID)).isEqualTo(Busy.FAST_TRADING_CHANGE)
            }

        @Test
        fun `GIVEN the BFF refuses the key WHEN enable THEN the wallet is free`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                PolymarketSessionKeyError.SessionKeyLimitReached.left()

            // Act
            createInteractor().enable(USER_WALLET_ID).toList()
            val batch = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}

            // Assert
            assertThat(batch).isEqualTo(Unit.right())
        }

        @Test
        fun `GIVEN the nonce is reported used WHEN enable THEN the wallet stays held`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                PolymarketSessionKeyError.NonceAlreadyUsed.left()

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()
            val batch = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.StaleSignature(PolymarketSessionKeyError.NonceAlreadyUsed).left(),
                ),
            )
            assertThat(batch).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
        }

        @Test
        fun `GIVEN the revocation ends unsettled WHEN revoke THEN the wallet stays held`() = runTest {
            // Arrange
            givenDroppedWhileRevoking()
            coEvery { getApiCredentials(USER_WALLET_ID) } returns null

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Unsettled(key(status = PolymarketSessionKeyStatus.REVOKING))
                        .left(),
                ),
            )
            assertThat(depositWalletLock.heldBy(USER_WALLET_ID)).isEqualTo(Busy.FAST_TRADING_CHANGE)
        }

        @Test
        fun `GIVEN the authorization fails WHEN enable THEN the wallet is free`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.FAILED)))

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.AuthorizationFailed(
                        key(status = PolymarketSessionKeyStatus.FAILED),
                    ).left(),
                ),
            )
            assertThat(depositWalletLock.heldBy(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN the renewal authorization accepted WHEN renew THEN the wallet is held until the key is active`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(emptyList(), listOf(key(status = PolymarketSessionKeyStatus.REVOKED)), listOf(key()))
                val authorizing = CompletableDeferred<Unit>()
                val interactor = createInteractor()

                // Act
                val renewing = launch {
                    interactor.renew(USER_WALLET_ID).collect { progress ->
                        if (progress is PolymarketSessionKeyProgress.Authorizing) authorizing.await()
                    }
                }
                advanceUntilIdle()
                val whileAuthorizing = depositWalletLock.heldBy(USER_WALLET_ID)
                val pairWhileAuthorizing = pendingAuthorizations.stored(USER_WALLET_ID)
                authorizing.complete(Unit)
                renewing.join()
                val afterActive = depositWalletLock.heldBy(USER_WALLET_ID)

                // Assert
                assertThat(whileAuthorizing).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(pairWhileAuthorizing).isNull()
                assertThat(afterActive).isNull()
            }

        @Test
        fun `GIVEN renew is cancelled while the accepted pair is cleared WHEN a batch starts THEN the wallet is held`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(emptyList(), listOf(key(status = PolymarketSessionKeyStatus.REVOKED)), listOf(key()))
                pendingAuthorizations.afterClear = { awaitCancellation() }
                val renewing = launch { createInteractor().renew(USER_WALLET_ID).toList() }
                advanceUntilIdle()

                // Act
                renewing.cancel()
                advanceUntilIdle()

                // Assert
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
                assertThat(depositWalletLock.heldBy(USER_WALLET_ID)).isEqualTo(Busy.FAST_TRADING_CHANGE)
            }

        @Test
        fun `GIVEN renew failed with the pair kept WHEN resume THEN it runs while a batch is refused`() = runTest {
            // Arrange
            val revocation = revocation(nonce = "7")
            val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                signed(revocation, authorization),
            )
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            var isAuthorizationAnswered = false
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } coAnswers {
                if (isAuthorizationAnswered) {
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                } else {
                    PolymarketSessionKeyError.Network.left()
                }
            }
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
            givenWalletReads(
                emptyList(),
                listOf(key(status = PolymarketSessionKeyStatus.REVOKED)),
                listOf(key(status = PolymarketSessionKeyStatus.REVOKED)),
                listOf(key()),
            )
            val interactor = createInteractor()
            val renewed = interactor.renew(USER_WALLET_ID).toList().last()

            // Act
            val batch = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}
            val heldAfterRenew = depositWalletLock.heldBy(USER_WALLET_ID)
            isAuthorizationAnswered = true
            val resumed = interactor.resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(renewed).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network).left(),
                ),
            )
            assertThat(batch).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
            assertThat(heldAfterRenew).isNull()
            assertThat(resumed).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
        }

        @Test
        fun `GIVEN enable cancelled while awaiting the key WHEN the deadline passes THEN it is held until then`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                coEvery { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) } returns
                    walletState(listOf(key(status = PolymarketSessionKeyStatus.PENDING))).right()
                val interactor = createInteractor()
                val enabling = launch { interactor.enable(USER_WALLET_ID).toList() }
                advanceTimeBy(RELAY_POLL_MILLIS * 2)

                // Act
                enabling.cancel()
                enabling.join()
                val heldAfterCancel = depositWalletLock.heldBy(USER_WALLET_ID)
                advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime - 1)
                val heldBeforeDeadline = depositWalletLock.heldBy(USER_WALLET_ID)
                advanceTimeBy(1)
                val heldAtDeadline = depositWalletLock.heldBy(USER_WALLET_ID)

                // Assert
                assertThat(heldAfterCancel).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(heldBeforeDeadline).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(heldAtDeadline).isNull()
            }

        @Test
        fun `GIVEN revoke cancelled while awaiting WHEN the deadline passes THEN it is held until then`() =
            runTest {
                // Arrange
                val revocation = revocation(address = FOREIGN)
                givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(FOREIGN)), signed(revocation))
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKING).right()
                coEvery { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) } returns
                    walletState(listOf(key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKING))).right()
                val interactor = createInteractor()
                val revoking = launch { interactor.revoke(USER_WALLET_ID, FOREIGN).toList() }
                advanceTimeBy(RELAY_POLL_MILLIS * 2)

                // Act
                revoking.cancel()
                revoking.join()
                val heldAfterCancel = depositWalletLock.heldBy(USER_WALLET_ID)
                advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime - 1)
                val heldBeforeDeadline = depositWalletLock.heldBy(USER_WALLET_ID)
                advanceTimeBy(1)
                val heldAtDeadline = depositWalletLock.heldBy(USER_WALLET_ID)

                // Assert
                assertThat(heldAfterCancel).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(heldBeforeDeadline).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(heldAtDeadline).isNull()
            }

        @Test
        fun `GIVEN a resumed authorization accepted WHEN resume THEN the wallet is held until the key is active`() =
            runTest {
                // Arrange
                val pending = PolymarketPendingAuthorization(
                    revocation = revocation(nonce = "7"),
                    authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE),
                    purpose = PolymarketPendingAuthorization.Purpose.EXTEND,
                )
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)), listOf(key()))
                val interactor = createInteractor()

                // Act
                val resuming = launch { interactor.resume(USER_WALLET_ID).toList() }
                runCurrent()
                val whilePending = depositWalletLock.heldBy(USER_WALLET_ID)
                resuming.join()
                val afterActive = depositWalletLock.heldBy(USER_WALLET_ID)

                // Assert
                assertThat(whilePending).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(afterActive).isNull()
            }

        @Test
        fun `GIVEN the authorization goes unanswered then unauthorized WHEN enable THEN the wallet stays held`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returnsMany listOf(
                    PolymarketSessionKeyError.Network.left(),
                    PolymarketSessionKeyError.Unauthorized.left(),
                )

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()
                val heldAfterRefusal = depositWalletLock.heldBy(USER_WALLET_ID)
                advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime)
                val heldAtDeadline = depositWalletLock.heldBy(USER_WALLET_ID)

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Unauthorized).left(),
                    ),
                )
                assertThat(heldAfterRefusal).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(heldAtDeadline).isNull()
            }

        @Test
        fun `GIVEN the revocation goes unanswered then unauthorized WHEN revoke THEN the wallet stays held`() =
            runTest {
                // Arrange
                val revocation = revocation(address = FOREIGN)
                givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(FOREIGN)), signed(revocation))
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returnsMany listOf(
                    PolymarketSessionKeyError.Network.left(),
                    PolymarketSessionKeyError.Unauthorized.left(),
                )

                // Act
                val actual = createInteractor().revoke(USER_WALLET_ID, FOREIGN).toList().last()
                val heldAfterRefusal = depositWalletLock.heldBy(USER_WALLET_ID)
                advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime)
                val heldAtDeadline = depositWalletLock.heldBy(USER_WALLET_ID)

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Unauthorized).left(),
                    ),
                )
                assertThat(heldAfterRefusal).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(heldAtDeadline).isNull()
            }

        @Test
        fun `GIVEN the authorization goes unanswered then the wallet is not ready WHEN enable THEN it stays held`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returnsMany listOf(
                    PolymarketSessionKeyError.Network.left(),
                    PolymarketSessionKeyError.WalletNotReady.left(),
                )

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()
                val heldAfterRefusal = depositWalletLock.heldBy(USER_WALLET_ID)
                advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime)
                val heldAtDeadline = depositWalletLock.heldBy(USER_WALLET_ID)

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.WalletNotReady).left(),
                    ),
                )
                assertThat(heldAfterRefusal).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(heldAtDeadline).isNull()
            }

        @Test
        fun `GIVEN the wallet is linked and the resend goes unanswered WHEN enable THEN it stays held`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returnsMany listOf(
                    PolymarketSessionKeyError.WalletNotAuthorized.left(),
                    PolymarketSessionKeyError.Network.left(),
                )

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()
                val heldAfterResend = depositWalletLock.heldBy(USER_WALLET_ID)
                advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime)
                val heldAtDeadline = depositWalletLock.heldBy(USER_WALLET_ID)

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network).left(),
                    ),
                )
                coVerify(exactly = 1) { walletRelinker.relink(USER_WALLET_ID) }
                assertThat(heldAfterResend).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(heldAtDeadline).isNull()
            }

        @Test
        fun `GIVEN an expired previous key WHEN replace THEN the wallet is held until the new key is active`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization()) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.PENDING)), listOf(key()))
                val interactor = createInteractor()

                // Act
                val replacing = launch {
                    interactor.replace(
                        userWalletId = USER_WALLET_ID,
                        replacement = PolymarketSessionKeyDeviceState.Replace.ByRevocation(
                            key(address = PREVIOUS, validUntil = null),
                        ),
                    ).toList()
                }
                runCurrent()
                val whilePending = depositWalletLock.heldBy(USER_WALLET_ID)
                replacing.join()
                val afterActive = depositWalletLock.heldBy(USER_WALLET_ID)

                // Assert
                assertThat(whilePending).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(afterActive).isNull()
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization()) }
            }

        @Test
        fun `GIVEN the renewal authorization goes unanswered then not ready WHEN renew THEN the pair is kept`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returnsMany listOf(
                    PolymarketSessionKeyError.Network.left(),
                    PolymarketSessionKeyError.WalletNotReady.left(),
                )
                givenWalletReads(emptyList(), listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

                // Act
                val actual = createInteractor().renew(USER_WALLET_ID).toList().last()
                val batch = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.WalletNotReady).left(),
                    ),
                )
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(
                    PolymarketPendingAuthorization(
                        revocation = revocation,
                        authorization = authorization,
                        purpose = PolymarketPendingAuthorization.Purpose.EXTEND,
                    ),
                )
                assertThat(batch).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
            }

        @Test
        fun `GIVEN the send in flight WHEN enable is cancelled THEN the wallet stays held until the deadline`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } coAnswers {
                    awaitCancellation()
                }
                val interactor = createInteractor()
                val enabling = launch { interactor.enable(USER_WALLET_ID).toList() }
                runCurrent()

                // Act
                val heldWhileSending = depositWalletLock.heldBy(USER_WALLET_ID)
                enabling.cancel()
                enabling.join()
                val heldAfterCancel = depositWalletLock.heldBy(USER_WALLET_ID)
                advanceTimeBy(DEADLINE_MILLIS - testScheduler.currentTime)
                val heldAtDeadline = depositWalletLock.heldBy(USER_WALLET_ID)

                // Assert
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) }
                assertThat(heldWhileSending).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(heldAfterCancel).isEqualTo(Busy.FAST_TRADING_CHANGE)
                assertThat(heldAtDeadline).isNull()
            }

        @Test
        fun `GIVEN a claim holds the wallet WHEN enable THEN it is in progress and nothing is signed`() = runTest {
            // Arrange
            depositWalletLock.withBatchOrBusy(USER_WALLET_ID) { hold(by = Busy.CLAIM, deadline = DEADLINE) }

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
            )
            coVerify(exactly = 0) { signBatches(any(), any()) }
            assertThat(depositWalletLock.heldBy(USER_WALLET_ID)).isEqualTo(Busy.CLAIM)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MayStillExecute {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a failed send WHEN mayStillExecute THEN only an unanswered or echoed one may execute`(
            model: MayStillExecuteModel,
        ) {
            // Act
            val actual = model.error.mayStillExecute()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels(): List<MayStillExecuteModel> {
            val echoes = listOf(
                PolymarketSessionKeyError.Network,
                PolymarketSessionKeyError.UpstreamUnavailable,
                PolymarketSessionKeyError.WalletBusy(retryAfter = null),
                PolymarketSessionKeyError.SessionKeyBusy,
                PolymarketSessionKeyError.Unknown(httpCode = 500, reason = null, detail = null),
                PolymarketSessionKeyError.Failure(IllegalStateException("boom")),
                PolymarketSessionKeyError.NonceAlreadyUsed,
                PolymarketSessionKeyError.RelayerRejected(detail = null),
                PolymarketSessionKeyError.Unauthorized,
                PolymarketSessionKeyError.WalletNotAuthorized,
                PolymarketSessionKeyError.WalletNotReady,
            )
            val refusals = listOf(
                PolymarketSessionKeyError.KeyMissing,
                PolymarketSessionKeyError.InvalidDigest,
                PolymarketSessionKeyError.InvalidAddress(address = KEY),
                PolymarketSessionKeyError.PreparationFailed(PolymarketOnboardingError.Network),
                PolymarketSessionKeyError.SigningFailed(PolymarketSigningError.UserCancelled),
                PolymarketSessionKeyError.InvalidWalletId,
                PolymarketSessionKeyError.MalformedRequest,
                PolymarketSessionKeyError.InvalidDeadline,
                PolymarketSessionKeyError.InvalidValidUntil,
                PolymarketSessionKeyError.InvalidCall,
                PolymarketSessionKeyError.InvalidSignature,
                PolymarketSessionKeyError.WalletNotOwned,
                PolymarketSessionKeyError.SessionKeyNotFound,
                PolymarketSessionKeyError.SessionKeyOwnedByAnotherWallet,
                PolymarketSessionKeyError.DeviceHasSessionKey,
                PolymarketSessionKeyError.InvalidReplacement,
                PolymarketSessionKeyError.SessionKeyLimitReached,
                PolymarketSessionKeyError.SessionKeyNotToggleable,
            )
            val staleEchoes = listOf(
                null,
                PolymarketSessionKeyError.NonceAlreadyUsed,
                PolymarketSessionKeyError.RelayerRejected(detail = null),
            )
            val staleRefusals = listOf(
                PolymarketSessionKeyError.InvalidDeadline,
                PolymarketSessionKeyError.InvalidValidUntil,
            )
            val others = listOf(
                PolymarketSessionKeyLifecycleError.KeyMissing,
                PolymarketSessionKeyLifecycleError.OperationInProgress,
                PolymarketSessionKeyLifecycleError.AuthorizationFailed(key()),
                PolymarketSessionKeyLifecycleError.RevocationFailed(key()),
                PolymarketSessionKeyLifecycleError.Unsettled(key()),
                PolymarketSessionKeyLifecycleError.CredentialsUnavailable(
                    sessionKey = key(),
                    cause = PolymarketSessionCredentialsError.Key(PolymarketSessionKeyError.KeyMissing),
                ),
                PolymarketSessionKeyLifecycleError.OwnerCredentialsUnavailable(key()),
            )
            return echoes.map { MayStillExecuteModel(PolymarketSessionKeyLifecycleError.Failed(it), expected = true) } +
                refusals.map { MayStillExecuteModel(PolymarketSessionKeyLifecycleError.Failed(it), expected = false) } +
                staleEchoes.map {
                    MayStillExecuteModel(PolymarketSessionKeyLifecycleError.StaleSignature(it), expected = true)
                } +
                staleRefusals.map {
                    MayStillExecuteModel(PolymarketSessionKeyLifecycleError.StaleSignature(it), expected = false)
                } +
                others.map { MayStillExecuteModel(it, expected = false) }
        }
    }

    data class MayStillExecuteModel(val error: PolymarketSessionKeyLifecycleError, val expected: Boolean)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SettlesHold {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an awaited outcome WHEN settlesHold THEN only a settled or refused one frees the wallet`(
            model: SettlesHoldModel,
        ) {
            // Act
            val actual = model.outcome.settlesHold()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SettlesHoldModel(outcome = key().right(), expected = true),
            SettlesHoldModel(
                outcome = PolymarketSessionKeyLifecycleError.AuthorizationFailed(key()).left(),
                expected = true,
            ),
            SettlesHoldModel(
                outcome = PolymarketSessionKeyLifecycleError.RevocationFailed(key()).left(),
                expected = true,
            ),
            SettlesHoldModel(
                outcome = PolymarketSessionKeyLifecycleError.CredentialsUnavailable(
                    sessionKey = key(),
                    cause = PolymarketSessionCredentialsError.Key(PolymarketSessionKeyError.KeyMissing),
                ).left(),
                expected = true,
            ),
            SettlesHoldModel(
                outcome = PolymarketSessionKeyLifecycleError.OwnerCredentialsUnavailable(key()).left(),
                expected = true,
            ),
            SettlesHoldModel(outcome = PolymarketSessionKeyLifecycleError.Unsettled(key()).left(), expected = false),
            SettlesHoldModel(
                outcome = PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network).left(),
                expected = false,
            ),
            SettlesHoldModel(
                outcome = PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                expected = false,
            ),
            SettlesHoldModel(
                outcome = PolymarketSessionKeyLifecycleError.StaleSignature(
                    cause = PolymarketSessionKeyError.InvalidDeadline,
                ).left(),
                expected = false,
            ),
            SettlesHoldModel(
                outcome = PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.InvalidSignature).left(),
                expected = false,
            ),
            SettlesHoldModel(outcome = PolymarketSessionKeyLifecycleError.KeyMissing.left(), expected = false),
            SettlesHoldModel(outcome = PolymarketSessionKeyLifecycleError.OperationInProgress.left(), expected = false),
        )
    }

    data class SettlesHoldModel(
        val outcome: Either<PolymarketSessionKeyLifecycleError, PolymarketSessionKey>,
        val expected: Boolean,
    )

    @Nested
    inner class Enable {

        @Test
        fun `GIVEN the relayer authorizes and Polymarket lists the key WHEN enable THEN the key is marked ready`() =
            runTest {
                // Arrange
                val authorization = authorization()
                givenSigned(nonEmptyListOf(authorize()), signed(authorization))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(
                    listOf(key(status = PolymarketSessionKeyStatus.PENDING)),
                    listOf(key(status = PolymarketSessionKeyStatus.ACTIVE)),
                )
                coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returnsMany listOf(
                    emptyList<PolymarketSessionSigner>().right(),
                    listOf(signer(KEY)).right(),
                )

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Signing,
                    PolymarketSessionKeyProgress.Authorizing(key(status = PolymarketSessionKeyStatus.PENDING)),
                    PolymarketSessionKeyProgress.CheckingReadiness(key()),
                    PolymarketSessionKeyProgress.Finished(key().right()),
                ).inOrder()
                coVerify(exactly = 1) { tradingStore.markReadyOnExchange(USER_WALLET_ID, KEY, VALID_UNTIL) }
            }

        @Test
        fun `GIVEN the key listed with every scope and its own expiry WHEN enable THEN it finishes not ready`() =
            runTest {
                // Arrange
                val authorization = authorization()
                givenSigned(nonEmptyListOf(authorize()), signed(authorization))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(listOf(key()))
                coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns listOf(
                    signer(KEY, validUntil = VALID_UNTIL.minusSeconds(60)).copy(scopes = listOf("all")),
                ).right()

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 0) { tradingStore.markReadyOnExchange(any(), any(), any()) }
            }

        @Test
        fun `GIVEN the key listed with CLOB and another expiry WHEN enable THEN it finishes not ready`() =
            runTest {
                // Arrange
                val authorization = authorization()
                givenSigned(nonEmptyListOf(authorize()), signed(authorization))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(listOf(key()))
                coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns
                    listOf(signer(KEY, validUntil = VALID_UNTIL.plusSeconds(1))).right()

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 0) { tradingStore.markReadyOnExchange(any(), any(), any()) }
            }

        @Test
        fun `GIVEN the key listed in the recorded second WHEN enable THEN it is marked ready`() =
            runTest {
                // Arrange
                val authorization = authorization()
                givenSigned(nonEmptyListOf(authorize()), signed(authorization))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(listOf(key()))
                coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns
                    listOf(signer(KEY, validUntil = VALID_UNTIL.plusMillis(500))).right()

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 1) { tradingStore.markReadyOnExchange(USER_WALLET_ID, KEY, VALID_UNTIL) }
            }

        @Test
        fun `GIVEN the first send goes unanswered WHEN enable THEN the same request is sent again`() = runTest {
            // Arrange
            val authorization = authorization()
            givenSigned(nonEmptyListOf(authorize()), signed(authorization))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returnsMany listOf(
                PolymarketSessionKeyError.Network.left(),
                PolymarketSessionKeyError.UpstreamUnavailable.left(),
                key(status = PolymarketSessionKeyStatus.PENDING).right(),
            )
            givenWalletReads(listOf(key()))

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            coVerify(exactly = 1) { signBatches(any(), any()) }
            coVerify(exactly = 3) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
        }

        @Test
        fun `GIVEN the wallet is not linked and the link succeeds WHEN enable THEN the same authorization is sent again`() =
            runTest {
                // Arrange
                val authorization = authorization()
                givenSigned(nonEmptyListOf(authorize()), signed(authorization))
                coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returnsMany listOf(
                    PolymarketSessionKeyError.WalletNotAuthorized.left(),
                    key(status = PolymarketSessionKeyStatus.PENDING).right(),
                )
                givenWalletReads(listOf(key()))

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 2) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
                coVerify(exactly = 1) { walletRelinker.relink(USER_WALLET_ID) }
            }

        @Test
        fun `GIVEN the wallet is not linked and the link is refused WHEN enable THEN it fails and nothing is resent`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                    PolymarketSessionKeyError.WalletNotAuthorized.left()

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.WalletNotAuthorized).left(),
                    ),
                )
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
                coVerify(exactly = 1) { walletRelinker.relink(USER_WALLET_ID) }
            }

        @Test
        fun `GIVEN the wallet is still not authorized after linking WHEN enable THEN it stops asking and fails`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                    PolymarketSessionKeyError.WalletNotAuthorized.left()

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.WalletNotAuthorized).left(),
                    ),
                )
                coVerify(exactly = 2) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
                verify(exactly = 1) { walletRelinker.stopAsking(USER_WALLET_ID) }
            }

        @Test
        fun `GIVEN the wallet is busy twice and then not linked WHEN enable THEN the same authorization is sent after one link`() =
            runTest {
                // Arrange
                val authorization = authorization()
                givenSigned(nonEmptyListOf(authorize()), signed(authorization))
                coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returnsMany listOf(
                    PolymarketSessionKeyError.WalletBusy(5.seconds).left(),
                    PolymarketSessionKeyError.WalletBusy(5.seconds).left(),
                    PolymarketSessionKeyError.WalletNotAuthorized.left(),
                    key(status = PolymarketSessionKeyStatus.PENDING).right(),
                )
                givenWalletReads(listOf(key()))

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 4) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
                coVerify(exactly = 1) { walletRelinker.relink(USER_WALLET_ID) }
            }

        @Test
        fun `GIVEN the deadline passes while the link sheet is open WHEN enable THEN the authorization is not sent again`() =
            runTest {
                // Arrange
                val authorization = authorization()
                givenSigned(nonEmptyListOf(authorize()), signed(authorization))
                coEvery { walletRelinker.relink(USER_WALLET_ID) } coAnswers {
                    delay(REVOCATION_WINDOW_MILLIS)
                    true
                }
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    PolymarketSessionKeyError.WalletNotAuthorized.left()

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.WalletNotAuthorized).left(),
                    ),
                )
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
                coVerify(exactly = 1) { walletRelinker.relink(USER_WALLET_ID) }
                verify(exactly = 0) { walletRelinker.stopAsking(any()) }
            }

        @Test
        fun `GIVEN the BFF refuses the key WHEN enable THEN nothing is resent`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                PolymarketSessionKeyError.SessionKeyLimitReached.left()

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Signing,
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.SessionKeyLimitReached).left(),
                ),
            ).inOrder()
            coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
        }

        @Test
        fun `GIVEN the wallet is busy once WHEN enable THEN the same authorization is sent again after the pause`() =
            runTest {
                // Arrange
                val authorization = authorization()
                val sendTimes = mutableListOf<Long>()
                givenSigned(nonEmptyListOf(authorize()), signed(authorization))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } coAnswers {
                    sendTimes += testScheduler.currentTime
                    if (sendTimes.size == 1) {
                        PolymarketSessionKeyError.WalletBusy(5.seconds).left()
                    } else {
                        key(status = PolymarketSessionKeyStatus.PENDING).right()
                    }
                }
                givenWalletReads(listOf(key()))

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                assertThat(sendTimes[1] - sendTimes[0]).isAtLeast(5_000L)
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 2) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
            }

        @Test
        fun `GIVEN the wallet is busy without a pause WHEN enable THEN the same authorization is sent again after the default pause`() =
            runTest {
                // Arrange
                val authorization = authorization()
                val sendTimes = mutableListOf<Long>()
                givenSigned(nonEmptyListOf(authorize()), signed(authorization))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } coAnswers {
                    sendTimes += testScheduler.currentTime
                    if (sendTimes.size == 1) {
                        PolymarketSessionKeyError.WalletBusy(retryAfter = null).left()
                    } else {
                        key(status = PolymarketSessionKeyStatus.PENDING).right()
                    }
                }
                givenWalletReads(listOf(key()))

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                assertThat(sendTimes[1] - sendTimes[0]).isAtLeast(5_000L)
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 2) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
            }

        @Test
        fun `GIVEN a long pause outlasts the deadline WHEN enable THEN it fails busy and nothing is resent`() = runTest {
            // Arrange
            val busy = PolymarketSessionKeyError.WalletBusy(120.seconds)
            val authorization = authorization(deadline = (NOW.epochSecond + SECONDS_INSIDE_BUSY_PAUSE).toString())
            givenSigned(nonEmptyListOf(authorize()), signed(authorization))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns busy.left()

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(busy).left()),
            )
            coVerify(exactly = 1) { signBatches(any(), any()) }
            coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
        }

        @Test
        fun `GIVEN the wallet is busy without a pause and the deadline is inside the default pause WHEN enable THEN it fails busy and nothing is resent`() =
            runTest {
                // Arrange
                val busy = PolymarketSessionKeyError.WalletBusy(retryAfter = null)
                val authorization = authorization(deadline = (NOW.epochSecond + SECONDS_INSIDE_DEFAULT_PAUSE).toString())
                givenSigned(nonEmptyListOf(authorize()), signed(authorization))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns busy.left()

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(busy).left()),
                )
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            }

        @Test
        fun `GIVEN the signing is cancelled WHEN enable THEN nothing is sent`() = runTest {
            // Arrange
            val error = PolymarketSessionKeyError.SigningFailed(PolymarketSigningError.UserCancelled)
            coEvery { signBatches(USER_WALLET_ID, any()) } returns error.left()

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(error).left()),
            )
            coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
        }

        @Test
        fun `GIVEN the pending key is dropped while revoking WHEN enable THEN the authorization failed`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(emptyList(), listOf(key(status = PolymarketSessionKeyStatus.REVOKING)), emptyList())

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.AuthorizationFailed(
                        key(status = PolymarketSessionKeyStatus.REVOKING),
                    ).left(),
                ),
            )
            coVerify(exactly = 0) { sessionKeyRepository.getSessionSigners(any()) }
        }

        @Test
        fun `GIVEN the relayer fails the authorization WHEN enable THEN the key is not marked ready`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.FAILED)))

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.AuthorizationFailed(
                        key(status = PolymarketSessionKeyStatus.FAILED),
                    ).left(),
                ),
            )
            coVerify(exactly = 0) { tradingStore.markReadyOnExchange(any(), any(), any()) }
            coVerify(exactly = 0) { tradingStore.markAuthorized(any(), any()) }
        }

        @Test
        fun `GIVEN the key stays pending for 29 minutes WHEN enable THEN polling waits for the backend`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            val pendingReads = List(size = 29 * 20) { listOf(key(status = PolymarketSessionKeyStatus.PENDING)) }
            givenWalletReads(*(pendingReads + listOf(listOf(key()))).toTypedArray())

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
        }

        @Test
        fun `GIVEN the key never leaves pending WHEN enable THEN it ends unsettled`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.PENDING)))

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Unsettled(key(status = PolymarketSessionKeyStatus.PENDING))
                        .left(),
                ),
            )
            assertThat(testScheduler.currentTime).isAtLeast(SETTLE_TIMEOUT_MILLIS)
        }

        @Test
        fun `GIVEN Polymarket never lists the active key WHEN enable THEN it succeeds without being marked ready`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns key().right()
                coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns
                    listOf(signer(FOREIGN)).right()

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Signing,
                    PolymarketSessionKeyProgress.Authorizing(key()),
                    PolymarketSessionKeyProgress.CheckingReadiness(key()),
                    PolymarketSessionKeyProgress.Finished(key().right()),
                ).inOrder()
                coVerify(exactly = LISTING_ATTEMPTS) { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) }
                assertThat(testScheduler.currentTime).isEqualTo(LISTING_WAIT_MILLIS)
                coVerify(exactly = 0) { tradingStore.markReadyOnExchange(any(), any(), any()) }
                coVerify(exactly = 1) { tradingStore.markAuthorized(USER_WALLET_ID, KEY) }
            }

        @Test
        fun `GIVEN the active key has no expiry WHEN enable THEN it succeeds without asking Polymarket`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                key(validUntil = null).right()

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key(validUntil = null).right()))
            coVerify(exactly = 0) { sessionKeyRepository.getSessionSigners(any()) }
            coVerify(exactly = 0) { tradingStore.markReadyOnExchange(any(), any(), any()) }
        }

        @Test
        fun `GIVEN the session credentials cannot be derived WHEN enable THEN the key is not marked ready`() =
            runTest {
                // Arrange
                val cause = PolymarketSessionCredentialsError.Key(PolymarketSessionKeyError.KeyMissing)
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns key().right()
                coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns cause.left()

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.CredentialsUnavailable(key(), cause).left(),
                    ),
                )
            }

        @Test
        fun `GIVEN the owner had no credentials WHEN enable THEN the ClobAuth signed with it derives them`() =
            runTest {
                // Arrange
                val clobAuth = PolymarketSignedOnboarding.SignedClobAuth(l1Signature = "0xl1", timestamp = "100")
                givenSigned(nonEmptyListOf(authorize()), signed(authorization(), ownerClobAuth = clobAuth))
                coEvery { deriveApiCredentials(USER_WALLET_ID, OWNER, "0xl1", "100") } returns
                    OWNER_CREDENTIALS.right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns key().right()

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 1) { deriveApiCredentials(USER_WALLET_ID, OWNER, "0xl1", "100") }
            }

        @Test
        fun `GIVEN the owner has no credentials WHEN enable THEN readiness cannot be checked`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns key().right()
            coEvery { getApiCredentials(USER_WALLET_ID) } returns null

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.OwnerCredentialsUnavailable(key()).left(),
                ),
            )
        }

        @Test
        fun `GIVEN a signing in progress WHEN a deposit wallet batch starts THEN it is busy at once`() =
            runTest {
                // Arrange
                val signing = CompletableDeferred<Unit>()
                coEvery { signBatches(USER_WALLET_ID, any()) } coAnswers {
                    signing.await()
                    signed(authorization()).right()
                }
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns key().right()
                var isBatchRun = false
                val interactor = createInteractor()

                // Act
                val enabling = launch { interactor.enable(USER_WALLET_ID).toList() }
                runCurrent()
                val batch = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) { isBatchRun = true }
                signing.complete(Unit)
                advanceUntilIdle()

                // Assert
                assertThat(batch).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
                assertThat(isBatchRun).isFalse()
                enabling.join()
            }

        @Test
        fun `GIVEN the collector is slow on authorizing WHEN a deposit wallet batch starts THEN it is busy until active`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns key().right()
                val collecting = CompletableDeferred<Unit>()
                val interactor = createInteractor()

                // Act
                val enabling = launch {
                    interactor.enable(USER_WALLET_ID).collect { progress ->
                        if (progress is PolymarketSessionKeyProgress.Authorizing) collecting.await()
                    }
                }
                runCurrent()
                val whileCollecting = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}
                collecting.complete(Unit)
                enabling.join()
                val afterActive = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}

                // Assert
                assertThat(whileCollecting).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
                assertThat(afterActive).isEqualTo(Unit.right())
            }
    }

    @Nested
    inner class EnableSigned {

        @Test
        fun `GIVEN the wallet is on the signed nonce WHEN enableSigned THEN the authorization is sent without signing`() =
            runTest {
                // Arrange
                val authorization = authorization(nonce = "7")
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(
                    listOf(key(status = PolymarketSessionKeyStatus.PENDING)),
                    listOf(key(status = PolymarketSessionKeyStatus.ACTIVE)),
                )

                // Act
                val actual = createInteractor().enableSigned(USER_WALLET_ID, authorization).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Authorizing(key(status = PolymarketSessionKeyStatus.PENDING)),
                    PolymarketSessionKeyProgress.CheckingReadiness(key()),
                    PolymarketSessionKeyProgress.Finished(key().right()),
                ).inOrder()
                coVerify(exactly = 0) { signBatches(any(), any()) }
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
                coVerify(exactly = 1) { tradingStore.markReadyOnExchange(USER_WALLET_ID, KEY, VALID_UNTIL) }
            }

        @Test
        fun `GIVEN the wallet is not authorized WHEN enableSigned THEN the link is never asked`() = runTest {
            // Arrange
            val authorization = authorization(nonce = "7")
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                PolymarketSessionKeyError.WalletNotAuthorized.left()

            // Act
            val actual = createInteractor().enableSigned(USER_WALLET_ID, authorization).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.WalletNotAuthorized).left(),
                ),
            )
            coVerify(exactly = 0) { walletRelinker.relink(any()) }
        }

        @Test
        fun `GIVEN the wallet moved off the signed nonce WHEN enableSigned THEN it ends stale and nothing is sent`() =
            runTest {
                // Arrange
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()

                // Act
                val actual = createInteractor().enableSigned(USER_WALLET_ID, authorization(nonce = "7")).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                    ),
                )
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            }

        @Test
        fun `GIVEN the approvals it follows were never relayed WHEN enableSigned THEN it ends stale and nothing is sent`() =
            runTest {
                // Arrange
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()

                // Act
                val actual = createInteractor().enableSigned(USER_WALLET_ID, authorization(nonce = "8")).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                    ),
                )
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            }

        @Test
        fun `GIVEN the wallet nonce cannot be read WHEN enableSigned THEN it fails and nothing is sent`() = runTest {
            // Arrange
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns
                DataError.NetworkError.NoInternetConnection().left()

            // Act
            val actual = createInteractor().enableSigned(USER_WALLET_ID, authorization()).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network).left(),
                ),
            )
            coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
        }

        @Test
        fun `GIVEN the deadline is inside the send margin WHEN enableSigned THEN it ends stale and nothing is sent`() =
            runTest {
                // Arrange
                val authorization = authorization(deadline = (NOW.epochSecond + SECONDS_INSIDE_SEND_MARGIN).toString())
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()

                // Act
                val actual = createInteractor().enableSigned(USER_WALLET_ID, authorization).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                    ),
                )
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            }

        @Test
        fun `GIVEN an expired authorization and an unreadable nonce WHEN enableSigned THEN it ends stale, not as a network error`() =
            runTest {
                // Arrange
                val authorization = authorization(deadline = (NOW.epochSecond + SECONDS_INSIDE_SEND_MARGIN).toString())
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns
                    DataError.NetworkError.NoInternetConnection().left()

                // Act
                val actual = createInteractor().enableSigned(USER_WALLET_ID, authorization).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                    ),
                )
            }

        @ParameterizedTest
        @ValueSource(strings = [PREVIOUS, ""])
        fun `GIVEN this device no longer holds the signed key WHEN enableSigned THEN nothing is sent`(held: String) =
            runTest {
                // Arrange
                coEvery { sessionKeyStore.heldAddress(USER_WALLET_ID) } returns held.ifEmpty { null }
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()

                // Act
                val actual = createInteractor().enableSigned(USER_WALLET_ID, authorization()).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.KeyMissing.left()),
                )
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            }

        @Test
        fun `GIVEN the relayer rejects the signed authorization WHEN enableSigned THEN it ends stale after one send`() =
            runTest {
                // Arrange
                val authorization = authorization(nonce = "7")
                val rejection = PolymarketSessionKeyError.RelayerRejected(detail = "nonce")
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    rejection.left()

                // Act
                val actual = createInteractor().enableSigned(USER_WALLET_ID, authorization).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = rejection).left(),
                    ),
                )
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
            }

        @Test
        fun `GIVEN the wallet nonce is being read WHEN a deposit wallet batch starts THEN it is busy at once`() =
            runTest {
                // Arrange
                val reading = CompletableDeferred<Unit>()
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } coAnswers {
                    reading.await()
                    BigInteger.valueOf(8).right()
                }
                val operation = backgroundScope.launch {
                    createInteractor().enableSigned(USER_WALLET_ID, authorization(nonce = "7")).toList()
                }
                runCurrent()

                // Act
                val whileReading = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) { Unit }
                reading.complete(Unit)
                operation.join()
                val afterStale = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) { Unit }

                // Assert
                assertThat(whileReading.isLeft()).isTrue()
                assertThat(afterStale.isRight()).isTrue()
            }

        @Test
        fun `GIVEN a renewal pair still in flight WHEN enableSigned THEN it is refused before the nonce is read`() =
            runTest {
                // Arrange
                pendingAuthorizations.store(
                    USER_WALLET_ID,
                    PolymarketPendingAuthorization(
                        revocation = revocation(nonce = "7"),
                        authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE),
                        purpose = PolymarketPendingAuthorization.Purpose.EXTEND,
                    ),
                )

                // Act
                val actual = createInteractor().enableSigned(USER_WALLET_ID, authorization()).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
                )
                coVerify(exactly = 0) { polymarketRepository.getRelayerNonce(any()) }
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
                pendingAuthorizations.clear(USER_WALLET_ID)
            }

        @Test
        fun `GIVEN the authorization is being sent WHEN a deposit wallet batch starts THEN it is busy at once`() =
            runTest {
                // Arrange
                val authorization = authorization(nonce = "7")
                val sending = CompletableDeferred<Unit>()
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } coAnswers {
                    sending.await()
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                }
                givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.ACTIVE)))
                val operation = backgroundScope.launch {
                    createInteractor().enableSigned(USER_WALLET_ID, authorization).toList()
                }
                runCurrent()

                // Act
                val batch = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) { Unit }

                // Assert
                assertThat(batch.isLeft()).isTrue()
                sending.complete(Unit)
                operation.join()
            }
    }

    @Nested
    inner class SingleFlight {

        @Test
        fun `GIVEN an enable in progress WHEN renew on the same wallet THEN it ends in progress without signing`() =
            runTest {
                // Arrange
                val signing = givenSigningSuspended()
                val interactor = createInteractor()
                val enabling = launch { interactor.enable(USER_WALLET_ID).toList() }
                runCurrent()

                // Act
                val actual = interactor.renew(USER_WALLET_ID).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
                )
                coVerify(exactly = 1) { signBatches(any(), any()) }
                signing.complete(Unit)
                enabling.join()
            }

        @Test
        fun `GIVEN an operation ended in an error WHEN another starts on the wallet THEN it runs`() = runTest {
            // Arrange
            coEvery { sessionKeyStore.heldAddress(USER_WALLET_ID) } returns null
            val interactor = createInteractor()
            interactor.renew(USER_WALLET_ID).toList()

            // Act
            val actual = interactor.renew(USER_WALLET_ID).toList()

            // Assert
            assertThat(actual.last()).isNotEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
            )
        }

        @Test
        fun `GIVEN an operation threw WHEN another starts on the wallet THEN it runs`() = runTest {
            // Arrange
            coEvery { signBatches(USER_WALLET_ID, any()) } throws IllegalStateException("signer crashed")
            val interactor = createInteractor()
            runCatching { interactor.enable(USER_WALLET_ID).toList() }
            coEvery { sessionKeyStore.heldAddress(USER_WALLET_ID) } returns null

            // Act
            val actual = interactor.renew(USER_WALLET_ID).toList()

            // Assert
            assertThat(actual.last()).isNotEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
            )
        }

        @Test
        fun `GIVEN an operation was cancelled WHEN another starts on the wallet THEN it runs`() = runTest {
            // Arrange
            givenSigningSuspended()
            val interactor = createInteractor()
            val enabling = launch { interactor.enable(USER_WALLET_ID).toList() }
            runCurrent()
            enabling.cancel()
            enabling.join()
            coEvery { sessionKeyStore.heldAddress(USER_WALLET_ID) } returns null

            // Act
            val actual = interactor.renew(USER_WALLET_ID).toList()

            // Assert
            assertThat(actual.last()).isNotEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StaleSignature {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the signature is refused as stale WHEN enable THEN it ends stale without a second signing`(
            model: StaleModel,
        ) = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns model.error.left()

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.StaleSignature(cause = model.error).left(),
                ),
            )
            coVerify(exactly = 1) { signBatches(any(), any()) }
            coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the signature is refused as stale WHEN revoke THEN it ends stale without a second signing`(
            model: StaleModel,
        ) = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(FOREIGN)), signed(revocation(FOREIGN)))
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, any()) } returns model.error.left()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, FOREIGN).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.StaleSignature(cause = model.error).left(),
                ),
            )
            coVerify(exactly = 1) { signBatches(any(), any()) }
        }

        private fun provideTestModels() = listOf(
            StaleModel(error = PolymarketSessionKeyError.NonceAlreadyUsed),
            StaleModel(error = PolymarketSessionKeyError.InvalidDeadline),
            StaleModel(error = PolymarketSessionKeyError.InvalidValidUntil),
            StaleModel(error = PolymarketSessionKeyError.RelayerRejected(detail = "nonce reused")),
        )
    }

    data class StaleModel(val error: PolymarketSessionKeyError)

    @Nested
    inner class Renew {

        @Test
        fun `GIVEN the revocation settles WHEN renew THEN the same key is authorized again`() = runTest {
            // Arrange
            val revocation = revocation(nonce = "7")
            val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                signed(revocation, authorization),
            )
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(
                emptyList(),
                listOf(key(status = PolymarketSessionKeyStatus.REVOKED)),
                listOf(key()),
            )

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Signing,
                PolymarketSessionKeyProgress.Revoking(key(status = PolymarketSessionKeyStatus.REVOKING)),
                PolymarketSessionKeyProgress.Revoked(key(status = PolymarketSessionKeyStatus.REVOKED)),
                PolymarketSessionKeyProgress.Authorizing(key(status = PolymarketSessionKeyStatus.PENDING)),
                PolymarketSessionKeyProgress.CheckingReadiness(key()),
                PolymarketSessionKeyProgress.Finished(key().right()),
            ).inOrder()
            coVerify(exactly = 1) { signBatches(any(), any()) }
            coVerify(exactly = 1) { tradingStore.markReadyOnExchange(USER_WALLET_ID, KEY, VALID_UNTIL) }
        }

        @Test
        fun `GIVEN the link is made after the revocation and the authorization is refused WHEN renew THEN it asks once`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization),
                )
                coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returnsMany listOf(
                    PolymarketSessionKeyError.WalletNotAuthorized.left(),
                    key(status = PolymarketSessionKeyStatus.REVOKING).right(),
                )
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    PolymarketSessionKeyError.WalletNotAuthorized.left()
                givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

                // Act
                createInteractor().renew(USER_WALLET_ID).toList()

                // Assert
                coVerify(exactly = 2) { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) }
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 1) { walletRelinker.relink(USER_WALLET_ID) }
                verify(exactly = 1) { walletRelinker.stopAsking(USER_WALLET_ID) }
            }

        @Test
        fun `GIVEN Polymarket does not list the renewed key yet WHEN renew THEN it is authorized not ready`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(
                    emptyList(),
                    listOf(key(status = PolymarketSessionKeyStatus.REVOKED)),
                    listOf(key()),
                )
                coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns
                    emptyList<PolymarketSessionSigner>().right()

                // Act
                val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 0) { tradingStore.markReadyOnExchange(any(), any(), any()) }
                coVerify(exactly = 1) { tradingStore.markAuthorized(USER_WALLET_ID, KEY) }
            }

        @Test
        fun `GIVEN the revoking key is missing twice in a row WHEN renew THEN it is taken as revoked and authorized`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(emptyList(), emptyList(), emptyList(), listOf(key()))
                coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returnsMany listOf(
                    emptyList<PolymarketSessionSigner>().right(),
                    listOf(signer(KEY)).right(),
                )

                // Act
                val actual = createInteractor().renew(USER_WALLET_ID).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Signing,
                    PolymarketSessionKeyProgress.Revoking(key(status = PolymarketSessionKeyStatus.REVOKING)),
                    PolymarketSessionKeyProgress.Revoked(key(status = PolymarketSessionKeyStatus.REVOKED)),
                    PolymarketSessionKeyProgress.Authorizing(key(status = PolymarketSessionKeyStatus.PENDING)),
                    PolymarketSessionKeyProgress.CheckingReadiness(key()),
                    PolymarketSessionKeyProgress.Finished(key().right()),
                ).inOrder()
                coVerifyOrder {
                    polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue)
                    polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue)
                    sessionKeyRepository.getSessionSigners(OWNER_IDENTITY)
                    sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization)
                    polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue)
                }
            }

        @Test
        fun `GIVEN Polymarket keeps listing the dropped key WHEN renew THEN the authorization is not sent`() = runTest {
            // Arrange
            val revocation = revocation(nonce = "7")
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                signed(revocation, authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)),
            )
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            givenWalletReads(emptyList())

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Signing,
                PolymarketSessionKeyProgress.Revoking(key(status = PolymarketSessionKeyStatus.REVOKING)),
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Unsettled(
                        key(status = PolymarketSessionKeyStatus.REVOKING),
                    ).left(),
                ),
            ).inOrder()
            coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
        }

        @Test
        fun `GIVEN the authorization fails after the revocation WHEN renew THEN revoked is reported first`() = runTest {
            // Arrange
            val revocation = revocation(nonce = "7")
            val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                signed(revocation, authorization),
            )
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                PolymarketSessionKeyError.SessionKeyLimitReached.left()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Signing,
                PolymarketSessionKeyProgress.Revoking(key(status = PolymarketSessionKeyStatus.REVOKING)),
                PolymarketSessionKeyProgress.Revoked(key(status = PolymarketSessionKeyStatus.REVOKED)),
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.SessionKeyLimitReached).left(),
                ),
            ).inOrder()
        }

        @Test
        fun `GIVEN the session is not authorized after the revocation WHEN renew THEN the pair is kept`() = runTest {
            // Arrange
            val revocation = revocation(nonce = "7")
            val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                signed(revocation, authorization),
            )
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                PolymarketSessionKeyError.Unauthorized.left()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Unauthorized).left(),
                ),
            )
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)?.authorization).isEqualTo(authorization)
        }

        @Test
        fun `GIVEN the wallet stays busy after the revocation WHEN renew THEN the pair is kept`() = runTest {
            // Arrange
            val busy = PolymarketSessionKeyError.WalletBusy(FOLLOW_UP_BUSY_PAUSE)
            val revocation = revocation(nonce = "7")
            val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                signed(revocation, authorization),
            )
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns busy.left()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(busy).left()),
            )
            coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)?.authorization).isEqualTo(authorization)
        }

        @Test
        fun `GIVEN the relayer rejects the authorization once WHEN renew THEN the same authorization is sent again`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returnsMany listOf(
                    PolymarketSessionKeyError.RelayerRejected(detail = "wallet has in-flight action").left(),
                    key(status = PolymarketSessionKeyStatus.PENDING).right(),
                )
                givenWalletReads(
                    emptyList(),
                    listOf(key(status = PolymarketSessionKeyStatus.REVOKED)),
                    listOf(key()),
                )

                // Act
                val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 2) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
            }

        @Test
        fun `GIVEN the relayer keeps rejecting the authorization WHEN renew THEN it ends stale after bounded resends`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
                val rejection = PolymarketSessionKeyError.RelayerRejected(detail = "wallet has in-flight action")
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    rejection.left()
                givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

                // Act
                val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = rejection).left(),
                    ),
                )
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 6) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
            }

        @Test
        fun `GIVEN the revocation is settling WHEN a claim starts THEN it is busy and the authorization keeps its nonce`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(
                    listOf(key(status = PolymarketSessionKeyStatus.REVOKING)),
                    listOf(key(status = PolymarketSessionKeyStatus.REVOKED)),
                    listOf(key()),
                )
                val claimInteractor = SubmitPredictionClaimInteractor(
                    redeemRepository = mockk(),
                    polymarketRepository = mockk(),
                    positionsRepository = mockk(),
                    signer = mockk(),
                    depositWalletLock = depositWalletLock,
                    currentTimeMillis = System::currentTimeMillis,
                )
                val interactor = createInteractor()

                // Act
                val renewing = launch { interactor.renew(USER_WALLET_ID).toList() }
                runCurrent()
                val claim = claimInteractor.claim(claimParams())
                advanceUntilIdle()

                // Assert
                assertThat(claim).isEqualTo(PredictionClaimFailure.WalletBusy(Busy.FAST_TRADING_CHANGE).left())
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) }
                renewing.join()
            }

        @Test
        fun `GIVEN the key returns to active WHEN renew THEN the authorization is not sent`() = runTest {
            // Arrange
            val revocation = revocation(nonce = "7")
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                signed(revocation, authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)),
            )
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            givenWalletReads(listOf(key()))

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Signing,
                PolymarketSessionKeyProgress.Revoking(key(status = PolymarketSessionKeyStatus.REVOKING)),
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.RevocationFailed(key()).left()),
            ).inOrder()
            coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
        }

        @Test
        fun `GIVEN the authorization expired while revoking WHEN renew THEN it ends unsettled after one signing`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                val revokingReads = List(size = 400) { listOf(key(status = PolymarketSessionKeyStatus.REVOKING)) }
                givenWalletReads(*(revokingReads + listOf(listOf(key(status = PolymarketSessionKeyStatus.REVOKED))))
                    .toTypedArray())

                // Act
                val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Unsettled(
                            key(status = PolymarketSessionKeyStatus.REVOKING),
                        ).left(),
                    ),
                )
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            }

        @Test
        fun `GIVEN the revocation outlasts the deadline WHEN renew THEN the wallet is released unsettled at the signed deadline`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                coEvery { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) } returns
                    walletState(listOf(key(status = PolymarketSessionKeyStatus.REVOKING))).right()
                val interactor = createInteractor()
                var progress: List<PolymarketSessionKeyProgress> = emptyList()

                // Act
                val renewing = launch { progress = interactor.renew(USER_WALLET_ID).toList() }
                advanceTimeBy(FOLLOW_UP_DEADLINE_MILLIS - 1)
                val batchBeforeDeadline = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}
                advanceTimeBy(2)
                renewing.join()
                val batchAfterDeadline = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}

                // Assert
                assertThat(batchBeforeDeadline).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
                assertThat(batchAfterDeadline).isEqualTo(Unit.right())
                assertThat(testScheduler.currentTime).isLessThan(FOLLOW_UP_DEADLINE_MILLIS + RELAY_POLL_MILLIS)
                assertThat(progress).containsExactly(
                    PolymarketSessionKeyProgress.Signing,
                    PolymarketSessionKeyProgress.Revoking(key(status = PolymarketSessionKeyStatus.REVOKING)),
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Unsettled(
                            key(status = PolymarketSessionKeyStatus.REVOKING),
                        ).left(),
                    ),
                ).inOrder()
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            }

        @Test
        fun `GIVEN the authorization send outlasts the deadline WHEN renew THEN the wallet is released at the signed deadline`() =
            runTest {
                // Arrange
                val revocation = revocation(nonce = "7")
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(revocation, authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                coEvery { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) } returns
                    walletState(listOf(key(status = PolymarketSessionKeyStatus.REVOKED))).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(any(), any()) } coAnswers {
                    awaitCancellation()
                }
                val interactor = createInteractor()
                var progress: List<PolymarketSessionKeyProgress> = emptyList()

                // Act
                val renewing = launch { progress = interactor.renew(USER_WALLET_ID).toList() }
                advanceTimeBy(FOLLOW_UP_DEADLINE_MILLIS - 1)
                val batchBeforeDeadline = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}
                advanceTimeBy(2)
                renewing.join()
                val batchAfterDeadline = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}

                // Assert
                assertThat(batchBeforeDeadline).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
                assertThat(batchAfterDeadline).isEqualTo(Unit.right())
                assertThat(progress.last()).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Unsettled(
                            key(status = PolymarketSessionKeyStatus.REVOKED),
                        ).left(),
                    ),
                )
                coVerify(exactly = 1) { signBatches(any(), any()) }
            }

        @Test
        fun `GIVEN signing outlasts the authorization deadline WHEN renew THEN it ends stale and nothing is revoked`() =
            runTest {
                // Arrange
                val signed = signed(revocation(nonce = "7"), authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE))
                coEvery {
                    signBatches(USER_WALLET_ID, nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()))
                } coAnswers {
                    delay(SENDABLE_FOLLOW_UP_MILLIS + RELAY_POLL_MILLIS)
                    signed.right()
                }

                // Act
                val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                    ),
                )
                coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            }

        @Test
        fun `GIVEN no key on the device WHEN renew THEN nothing is signed`() = runTest {
            // Arrange
            coEvery { sessionKeyStore.heldAddress(USER_WALLET_ID) } returns null

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.KeyMissing.left()),
            )
            coVerify(exactly = 0) { signBatches(any(), any()) }
        }
    }

    @Nested
    inner class Replace {

        @Test
        fun `GIVEN the previous key is listed WHEN replace THEN it is revoked before the new key is authorized`() =
            runTest {
                // Arrange
                val revocation = revocation(address = PREVIOUS, nonce = "7")
                val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(PREVIOUS), authorize()),
                    signed(revocation, authorization),
                )
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    key(address = PREVIOUS, status = PolymarketSessionKeyStatus.REVOKED).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key().right()
                val replacement = PolymarketSessionKeyDeviceState.Replace.ByRevocation(key(address = PREVIOUS))

                // Act
                val actual = createInteractor().replace(USER_WALLET_ID, replacement).toList()

                // Assert
                assertThat(actual).containsAtLeast(
                    PolymarketSessionKeyProgress.Revoked(
                        key(address = PREVIOUS, status = PolymarketSessionKeyStatus.REVOKED),
                    ),
                    PolymarketSessionKeyProgress.Finished(key().right()),
                ).inOrder()
                coVerify(exactly = 1) { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) }
                coVerify(exactly = 1) { tradingStore.markAuthorized(USER_WALLET_ID, KEY) }
                coVerify(exactly = 0) { tradingStore.markAuthorized(USER_WALLET_ID, PREVIOUS) }
            }

        @Test
        fun `GIVEN the previous key is gone from Polymarket WHEN replace THEN it is overwritten in one batch`() =
            runTest {
                // Arrange
                val authorization = authorization(replaces = PREVIOUS)
                givenSigned(nonEmptyListOf(authorize(replaces = PREVIOUS)), signed(authorization))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns
                    key().right()
                val replacement = PolymarketSessionKeyDeviceState.Replace.ByOverwrite(key(address = PREVIOUS))

                // Act
                val actual = createInteractor().replace(USER_WALLET_ID, replacement).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
            }

        @Test
        fun `GIVEN the previous key expired WHEN replace THEN the new key is plainly enabled`() = runTest {
            // Arrange
            val authorization = authorization()
            givenSigned(nonEmptyListOf(authorize()), signed(authorization))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns key().right()
            val replacement = PolymarketSessionKeyDeviceState.Replace.ByRevocation(
                key(address = PREVIOUS, validUntil = NOW),
            )

            // Act
            val actual = createInteractor().replace(USER_WALLET_ID, replacement).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
        }
    }

    @Nested
    inner class Revoke {

        @Test
        fun `GIVEN a foreign signer WHEN revoke THEN it ends revoked`() = runTest {
            // Arrange
            val revocation = revocation(address = FOREIGN)
            givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(FOREIGN)), signed(revocation))
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKING).right()
            givenWalletReads(listOf(key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKED)))

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, FOREIGN).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Signing,
                PolymarketSessionKeyProgress.Revoking(key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKING)),
                PolymarketSessionKeyProgress.Finished(
                    key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKED).right(),
                ),
            ).inOrder()
        }

        @Test
        fun `GIVEN the wallet is not linked and the link succeeds WHEN revoke THEN the same revocation is sent again`() =
            runTest {
                // Arrange
                val revocation = revocation(address = FOREIGN)
                givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(FOREIGN)), signed(revocation))
                coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returnsMany listOf(
                    PolymarketSessionKeyError.WalletNotAuthorized.left(),
                    key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKING).right(),
                )
                givenWalletReads(listOf(key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKED)))

                // Act
                val actual = createInteractor().revoke(USER_WALLET_ID, FOREIGN).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKED).right(),
                    ),
                )
                coVerify(exactly = 2) { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) }
                coVerify(exactly = 1) { signBatches(any(), any()) }
            }

        @Test
        fun `GIVEN the deadline passes while the link sheet is open WHEN revoke THEN the revocation is not sent again`() =
            runTest {
                // Arrange
                val revocation = revocation(address = FOREIGN)
                givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(FOREIGN)), signed(revocation))
                coEvery { walletRelinker.relink(USER_WALLET_ID) } coAnswers {
                    delay(REVOCATION_WINDOW_MILLIS)
                    true
                }
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                    PolymarketSessionKeyError.WalletNotAuthorized.left()

                // Act
                val actual = createInteractor().revoke(USER_WALLET_ID, FOREIGN).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.WalletNotAuthorized).left(),
                    ),
                )
                coVerify(exactly = 1) { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) }
                coVerify(exactly = 1) { walletRelinker.relink(USER_WALLET_ID) }
                verify(exactly = 0) { walletRelinker.stopAsking(any()) }
            }

        @Test
        fun `GIVEN the wallet is busy and then not linked WHEN revoke THEN the same revocation is sent after one link`() =
            runTest {
                // Arrange
                val revocation = revocation()
                givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation))
                coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returnsMany listOf(
                    PolymarketSessionKeyError.WalletBusy(5.seconds).left(),
                    PolymarketSessionKeyError.WalletNotAuthorized.left(),
                    key(status = PolymarketSessionKeyStatus.REVOKING).right(),
                )
                givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

                // Act
                val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(key(status = PolymarketSessionKeyStatus.REVOKED).right()),
                )
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 3) { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) }
                coVerify(exactly = 1) { walletRelinker.relink(USER_WALLET_ID) }
            }

        @Test
        fun `GIVEN an unknown signer the BFF never lists WHEN revoke THEN it counts as revoked`() = runTest {
            // Arrange
            val revocation = revocation(address = FOREIGN)
            givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(FOREIGN)), signed(revocation))
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKING).right()
            givenWalletReads(emptyList())

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, FOREIGN).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Signing,
                PolymarketSessionKeyProgress.Revoking(key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKING)),
                PolymarketSessionKeyProgress.Finished(
                    key(address = FOREIGN, status = PolymarketSessionKeyStatus.REVOKED).right(),
                ),
            ).inOrder()
        }

        @Test
        fun `GIVEN the active key is missing twice in a row WHEN revoke THEN it counts as revoked`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation()))
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation()) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            givenWalletReads(emptyList(), emptyList(), emptyList(), listOf(key()))
            givenSignersWithoutKey()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Signing,
                PolymarketSessionKeyProgress.Revoking(key(status = PolymarketSessionKeyStatus.REVOKING)),
                PolymarketSessionKeyProgress.Finished(key(status = PolymarketSessionKeyStatus.REVOKED).right()),
            ).inOrder()
            coVerify(exactly = 3) { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) }
        }

        @Test
        fun `GIVEN the key is missing from one read and then listed WHEN revoke THEN the listed record settles it`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation()))
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation()) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                givenWalletReads(
                    emptyList(),
                    listOf(key(status = PolymarketSessionKeyStatus.REVOKING)),
                    emptyList(),
                    listOf(key(status = PolymarketSessionKeyStatus.REVOKED, isEnabled = false)),
                )

                // Act
                val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Signing,
                    PolymarketSessionKeyProgress.Revoking(key(status = PolymarketSessionKeyStatus.REVOKING)),
                    PolymarketSessionKeyProgress.Finished(
                        key(status = PolymarketSessionKeyStatus.REVOKED, isEnabled = false).right(),
                    ),
                ).inOrder()
            }

        @Test
        fun `GIVEN the key is missing from one read and then listed active WHEN revoke THEN the revocation failed`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation()))
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation()) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                givenWalletReads(emptyList(), listOf(key()))

                // Act
                val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

                // Assert
                assertThat(actual).containsExactly(
                    PolymarketSessionKeyProgress.Signing,
                    PolymarketSessionKeyProgress.Revoking(key(status = PolymarketSessionKeyStatus.REVOKING)),
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.RevocationFailed(key()).left(),
                    ),
                ).inOrder()
            }

        @Test
        fun `GIVEN a failed read between two reads without the key WHEN revoke THEN it counts as revoked`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation()))
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation()) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            coEvery { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) } returnsMany listOf(
                walletState(emptyList()).right(),
                walletState(emptyList()).right(),
                PolymarketWalletError.Network.left(),
                walletState(emptyList()).right(),
            )
            givenSignersWithoutKey()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Signing,
                PolymarketSessionKeyProgress.Revoking(key(status = PolymarketSessionKeyStatus.REVOKING)),
                PolymarketSessionKeyProgress.Finished(key(status = PolymarketSessionKeyStatus.REVOKED).right()),
            ).inOrder()
            coVerify(exactly = 4) { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) }
        }

        @Test
        fun `GIVEN a dropped key Polymarket lists once and then not WHEN revoke THEN it counts as revoked`() = runTest {
            // Arrange
            givenDroppedWhileRevoking()
            coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returnsMany listOf(
                listOf(signer(KEY)).right(),
                emptyList<PolymarketSessionSigner>().right(),
            )

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(key(status = PolymarketSessionKeyStatus.REVOKED).right()),
            )
            coVerify(exactly = 2) { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) }
            coVerify(exactly = 3) { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) }
        }

        @Test
        fun `GIVEN Polymarket keeps listing a dropped key WHEN revoke THEN it ends unsettled`() = runTest {
            // Arrange
            givenDroppedWhileRevoking()
            coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns listOf(signer(KEY)).right()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Unsettled(
                        key(status = PolymarketSessionKeyStatus.REVOKING),
                    ).left(),
                ),
            )
            coVerify(exactly = UNLISTING_ATTEMPTS) { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) }
        }

        @Test
        fun `GIVEN a dropped key Polymarket lists as expired WHEN revoke THEN it counts as revoked`() = runTest {
            // Arrange
            givenDroppedWhileRevoking()
            coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns
                listOf(signer(KEY, validUntil = NOW.minusSeconds(1))).right()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(key(status = PolymarketSessionKeyStatus.REVOKED).right()),
            )
            coVerify(exactly = 1) { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) }
        }

        @Test
        fun `GIVEN Polymarket lists a dropped key without expiry WHEN revoke THEN it ends unsettled`() = runTest {
            // Arrange
            givenDroppedWhileRevoking()
            coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns
                listOf(signer(KEY, validUntil = null)).right()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Unsettled(
                        key(status = PolymarketSessionKeyStatus.REVOKING),
                    ).left(),
                ),
            )
        }

        @Test
        fun `GIVEN the signers are refused WHEN revoke of a dropped key THEN it ends unsettled at once`() = runTest {
            // Arrange
            givenDroppedWhileRevoking()
            coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns
                PolymarketAuthError.InvalidSignature.left()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Unsettled(
                        key(status = PolymarketSessionKeyStatus.REVOKING),
                    ).left(),
                ),
            )
            coVerify(exactly = 1) { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) }
        }

        @Test
        fun `GIVEN the signers fail locally WHEN revoke of a dropped key THEN it ends unsettled at once`() = runTest {
            // Arrange
            givenDroppedWhileRevoking()
            coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns
                PolymarketAuthError.Unknown(httpCode = null, detail = "headers").left()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Unsettled(
                        key(status = PolymarketSessionKeyStatus.REVOKING),
                    ).left(),
                ),
            )
            coVerify(exactly = 1) { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) }
        }

        @Test
        fun `GIVEN the signers fail on the server WHEN revoke of a dropped key THEN they are read again`() = runTest {
            // Arrange
            givenDroppedWhileRevoking()
            coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returnsMany listOf(
                PolymarketAuthError.Unknown(httpCode = 503, detail = null).left(),
                emptyList<PolymarketSessionSigner>().right(),
            )

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(key(status = PolymarketSessionKeyStatus.REVOKED).right()),
            )
            coVerify(exactly = 2) { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) }
        }

        @Test
        fun `GIVEN the signers of a dropped key are not read once WHEN revoke THEN they are read again`() = runTest {
            // Arrange
            givenDroppedWhileRevoking()
            coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returnsMany listOf(
                PolymarketAuthError.Network.left(),
                emptyList<PolymarketSessionSigner>().right(),
            )

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(key(status = PolymarketSessionKeyStatus.REVOKED).right()),
            )
            coVerify(exactly = 2) { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) }
        }

        @Test
        fun `GIVEN the signers are never read WHEN revoke of a dropped key THEN it ends unsettled`() = runTest {
            // Arrange
            givenDroppedWhileRevoking()
            coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns
                PolymarketAuthError.Network.left()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Unsettled(
                        key(status = PolymarketSessionKeyStatus.REVOKING),
                    ).left(),
                ),
            )
            coVerify(exactly = UNLISTING_ATTEMPTS) { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) }
        }

        @Test
        fun `GIVEN no owner credentials WHEN revoke of a dropped key THEN it ends unsettled`() = runTest {
            // Arrange
            givenDroppedWhileRevoking()
            coEvery { getApiCredentials(USER_WALLET_ID) } returns null

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Unsettled(
                        key(status = PolymarketSessionKeyStatus.REVOKING),
                    ).left(),
                ),
            )
            coVerify(exactly = 0) { sessionKeyRepository.getSessionSigners(any()) }
        }

        @Test
        fun `GIVEN a failed read after one read without the key WHEN revoke THEN Polymarket is not asked`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation()))
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation()) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            coEvery { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) } returnsMany listOf(
                walletState(emptyList()).right(),
                PolymarketWalletError.Network.left(),
                walletState(listOf(key(status = PolymarketSessionKeyStatus.REVOKED))).right(),
            )

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList()

            // Assert
            assertThat(actual.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(key(status = PolymarketSessionKeyStatus.REVOKED).right()),
            )
            coVerify(exactly = 0) { sessionKeyRepository.getSessionSigners(any()) }
        }

        @Test
        fun `GIVEN the key is busy WHEN revoke THEN the error is returned without resending`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation()))
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, any()) } returns
                PolymarketSessionKeyError.SessionKeyBusy.left()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.SessionKeyBusy).left(),
                ),
            )
            coVerify(exactly = 1) { sessionKeyRepository.revokeSessionKey(any(), any()) }
        }

        @Test
        fun `GIVEN the wallet is busy once WHEN revoke THEN the same revocation is sent again and it ends revoked`() =
            runTest {
                // Arrange
                val revocation = revocation()
                val sendTimes = mutableListOf<Long>()
                givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation))
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } coAnswers {
                    sendTimes += testScheduler.currentTime
                    if (sendTimes.size == 1) {
                        PolymarketSessionKeyError.WalletBusy(5.seconds).left()
                    } else {
                        key(status = PolymarketSessionKeyStatus.REVOKING).right()
                    }
                }
                givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

                // Act
                val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(key(status = PolymarketSessionKeyStatus.REVOKED).right()),
                )
                assertThat(sendTimes[1] - sendTimes[0]).isAtLeast(5_000L)
                coVerify(exactly = 1) { signBatches(any(), any()) }
                coVerify(exactly = 2) { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) }
            }

        @Test
        fun `GIVEN the wallet stays busy WHEN revoke THEN it is sent twice and fails busy`() = runTest {
            // Arrange
            val busy = PolymarketSessionKeyError.WalletBusy(5.seconds)
            givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation()))
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, any()) } returns busy.left()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(busy).left()),
            )
            coVerify(exactly = 2) { sessionKeyRepository.revokeSessionKey(any(), any()) }
        }

        @Test
        fun `GIVEN the wallet is busy without a pause WHEN revoke THEN it is sent twice and fails busy`() = runTest {
            // Arrange
            val busy = PolymarketSessionKeyError.WalletBusy(retryAfter = null)
            givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation()))
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, any()) } returns busy.left()

            // Act
            val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(busy).left()),
            )
            coVerify(exactly = 2) { sessionKeyRepository.revokeSessionKey(any(), any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AnotherChangeSettling {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN another key of the wallet settles WHEN a change is started THEN it fails busy without signing`(
            model: SettlingModel,
        ) = runTest {
            // Arrange
            givenWalletReads(listOf(key(address = FOREIGN, status = model.status)))

            // Act
            val actual = createInteractor().start(model.operation).toList()

            // Assert
            assertThat(actual).containsExactly(
                PolymarketSessionKeyProgress.Signing,
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(
                        PolymarketSessionKeyError.WalletBusy(retryAfter = null),
                    ).left(),
                ),
            ).inOrder()
            coVerify(exactly = 0) { signBatches(any(), any()) }
            coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN only the key being enabled is pending WHEN enable THEN it is signed`() = runTest {
            // Arrange
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.PENDING)), listOf(key()))

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            coVerify(exactly = 1) { signBatches(any(), any()) }
        }

        @Test
        fun `GIVEN the replaced key is revoking WHEN replace THEN it is signed`() = runTest {
            // Arrange
            val revocation = revocation(address = PREVIOUS, nonce = "7")
            val authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE)
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(PREVIOUS), authorize()),
                signed(revocation, authorization),
            )
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation) } returns
                key(address = PREVIOUS, status = PolymarketSessionKeyStatus.REVOKED).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns key().right()
            givenWalletReads(listOf(key(address = PREVIOUS, status = PolymarketSessionKeyStatus.REVOKING)))
            val replacement = PolymarketSessionKeyDeviceState.Replace.ByRevocation(key(address = PREVIOUS))

            // Act
            val actual = createInteractor().replace(USER_WALLET_ID, replacement).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            coVerify(exactly = 1) { signBatches(any(), any()) }
        }

        @Test
        fun `GIVEN the expired replaced key is revoking WHEN replace THEN the new key is signed`() = runTest {
            // Arrange
            val authorization = authorization()
            givenSigned(nonEmptyListOf(authorize()), signed(authorization))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, authorization) } returns key().right()
            givenWalletReads(listOf(key(address = PREVIOUS, status = PolymarketSessionKeyStatus.REVOKING)))
            val replacement = PolymarketSessionKeyDeviceState.Replace.ByRevocation(
                key(address = PREVIOUS, validUntil = NOW),
            )

            // Act
            val actual = createInteractor().replace(USER_WALLET_ID, replacement).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            coVerify(exactly = 1) { signBatches(any(), any()) }
        }

        @Test
        fun `GIVEN another key pending for longer than the settling window WHEN enable THEN it is signed`() =
            runTest {
                // Arrange
                givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns key().right()
                val stalePending = key(address = FOREIGN, status = PolymarketSessionKeyStatus.PENDING)
                    .copy(createdAt = NOW.minusSeconds(STALE_PENDING_AGE_SECONDS))
                givenWalletReads(listOf(stalePending))

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 1) { signBatches(any(), any()) }
            }

        @Test
        fun `GIVEN the session keys cannot be read WHEN enable THEN it fails without signing`() = runTest {
            // Arrange
            coEvery { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) } returns
                PolymarketWalletError.Network.left()

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network).left(),
                ),
            )
            coVerify(exactly = 0) { signBatches(any(), any()) }
        }

        @Test
        fun `GIVEN another key starts settling while the wallet is busy WHEN revoke THEN it is not sent again`() =
            runTest {
                // Arrange
                val busy = PolymarketSessionKeyError.WalletBusy(5.seconds)
                givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation()))
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, any()) } returns busy.left()
                givenWalletReads(emptyList(), listOf(key(address = FOREIGN, status = PolymarketSessionKeyStatus.PENDING)))

                // Act
                val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(busy).left()),
                )
                coVerify(exactly = 1) { sessionKeyRepository.revokeSessionKey(any(), any()) }
            }

        @Test
        fun `GIVEN the session keys cannot be read while the wallet is busy WHEN revoke THEN it is sent again`() =
            runTest {
                // Arrange
                val busy = PolymarketSessionKeyError.WalletBusy(5.seconds)
                givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation()))
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, any()) } returns busy.left()
                coEvery { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) } returnsMany
                    listOf(walletState(emptyList()).right(), PolymarketWalletError.Network.left())

                // Act
                val actual = createInteractor().revoke(USER_WALLET_ID, KEY).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(busy).left()),
                )
                coVerify(exactly = 2) { sessionKeyRepository.revokeSessionKey(any(), any()) }
            }

        private fun provideTestModels() = SettlingOperation.entries.flatMap { operation ->
            listOf(PolymarketSessionKeyStatus.PENDING, PolymarketSessionKeyStatus.REVOKING).map { status ->
                SettlingModel(operation = operation, status = status)
            }
        }

        private fun ManagePolymarketSessionKeyInteractor.start(operation: SettlingOperation) = when (operation) {
            SettlingOperation.ENABLE -> enable(USER_WALLET_ID)
            SettlingOperation.RENEW -> renew(USER_WALLET_ID)
            SettlingOperation.REPLACE -> replace(
                USER_WALLET_ID,
                PolymarketSessionKeyDeviceState.Replace.ByRevocation(key(address = PREVIOUS)),
            )
            SettlingOperation.REVOKE -> revoke(USER_WALLET_ID, KEY)
        }
    }

    enum class SettlingOperation { ENABLE, RENEW, REPLACE, REVOKE }

    data class SettlingModel(val operation: SettlingOperation, val status: PolymarketSessionKeyStatus)

    @Nested
    inner class SetEnabled {

        @Test
        fun `GIVEN the wallet is busy once WHEN setEnabled THEN it is retried after a pause`() = runTest {
            // Arrange
            coEvery { sessionKeyRepository.setSessionKeyEnabled(USER_WALLET_ID, KEY, false) } returnsMany listOf(
                PolymarketSessionKeyError.SessionKeyBusy.left(),
                key(isEnabled = false).right(),
            )

            // Act
            val actual = createInteractor().setEnabled(USER_WALLET_ID, KEY, isEnabled = false)

            // Assert
            assertThat(actual).isEqualTo(key(isEnabled = false).right())
            assertThat(testScheduler.currentTime).isEqualTo(BUSY_RETRY_DELAY_MILLIS)
        }

        @Test
        fun `GIVEN the wallet stays busy WHEN setEnabled THEN it gives up after bounded retries`() = runTest {
            // Arrange
            coEvery { sessionKeyRepository.setSessionKeyEnabled(USER_WALLET_ID, KEY, true) } returns
                PolymarketSessionKeyError.SessionKeyBusy.left()

            // Act
            val actual = createInteractor().setEnabled(USER_WALLET_ID, KEY, isEnabled = true)

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyError.SessionKeyBusy.left())
            coVerify(exactly = 5) { sessionKeyRepository.setSessionKeyEnabled(USER_WALLET_ID, KEY, true) }
        }

        @Test
        fun `GIVEN the wallet is not linked and the link succeeds WHEN setEnabled THEN the toggle is repeated`() =
            runTest {
                // Arrange
                coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true
                coEvery { sessionKeyRepository.setSessionKeyEnabled(USER_WALLET_ID, KEY, true) } returnsMany listOf(
                    PolymarketSessionKeyError.WalletNotAuthorized.left(),
                    key().right(),
                )

                // Act
                val actual = createInteractor().setEnabled(USER_WALLET_ID, KEY, isEnabled = true)

                // Assert
                assertThat(actual).isEqualTo(key().right())
                coVerify(exactly = 2) { sessionKeyRepository.setSessionKeyEnabled(USER_WALLET_ID, KEY, true) }
            }

        @Test
        fun `GIVEN the wallet is not linked and the link is refused WHEN setEnabled THEN the failure is returned`() =
            runTest {
                // Arrange
                coEvery { sessionKeyRepository.setSessionKeyEnabled(USER_WALLET_ID, KEY, true) } returns
                    PolymarketSessionKeyError.WalletNotAuthorized.left()

                // Act
                val actual = createInteractor().setEnabled(USER_WALLET_ID, KEY, isEnabled = true)

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyError.WalletNotAuthorized.left())
                coVerify(exactly = 1) { sessionKeyRepository.setSessionKeyEnabled(USER_WALLET_ID, KEY, true) }
            }

        @Test
        fun `GIVEN the wallet is still not authorized after linking WHEN setEnabled THEN it stops asking`() =
            runTest {
                // Arrange
                coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true
                coEvery { sessionKeyRepository.setSessionKeyEnabled(USER_WALLET_ID, KEY, true) } returns
                    PolymarketSessionKeyError.WalletNotAuthorized.left()

                // Act
                val actual = createInteractor().setEnabled(USER_WALLET_ID, KEY, isEnabled = true)

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyError.WalletNotAuthorized.left())
                coVerify(exactly = 2) { sessionKeyRepository.setSessionKeyEnabled(USER_WALLET_ID, KEY, true) }
                verify(exactly = 1) { walletRelinker.stopAsking(USER_WALLET_ID) }
            }

        @Test
        fun `GIVEN the key is not toggleable WHEN setEnabled THEN it is not retried`() = runTest {
            // Arrange
            coEvery { sessionKeyRepository.setSessionKeyEnabled(USER_WALLET_ID, KEY, true) } returns
                PolymarketSessionKeyError.SessionKeyNotToggleable.left()

            // Act
            val actual = createInteractor().setEnabled(USER_WALLET_ID, KEY, isEnabled = true)

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyError.SessionKeyNotToggleable.left())
            coVerify(exactly = 1) { sessionKeyRepository.setSessionKeyEnabled(any(), any(), any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PendingAuthorization {

        @BeforeEach
        fun resetPendingAuthorizations() = runTest {
            pendingAuthorizations.clear(USER_WALLET_ID)
            pendingAuthorizations.storeResult = Unit.right()
            pendingAuthorizations.readFailure = null
        }

        @Test
        fun `GIVEN the revocation is being sent WHEN renew THEN the pair is already stored and cleared once authorized`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                givenSigned(
                    nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                    signed(pending.revocation, pending.authorization),
                )
                var storedWhenRevoking: PolymarketPendingAuthorization? = null
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, pending.revocation) } coAnswers {
                    storedWhenRevoking = pendingAuthorizations.stored(USER_WALLET_ID)
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                }
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(emptyList(), listOf(key(status = PolymarketSessionKeyStatus.REVOKED)), listOf(key()))

                // Act
                val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                assertThat(storedWhenRevoking).isEqualTo(pending)
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the revocation stays unsettled past the deadline WHEN renew THEN the pair is kept`() = runTest {
            // Arrange
            val pending = pendingOf()
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                signed(pending.revocation, pending.authorization),
            )
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, pending.revocation) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            coEvery { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) } returns
                walletState(listOf(key(status = PolymarketSessionKeyStatus.REVOKING))).right()

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Unsettled(key(status = PolymarketSessionKeyStatus.REVOKING))
                        .left(),
                ),
            )
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        @Test
        fun `GIVEN the relayer refuses the revocation WHEN renew THEN it ends stale and keeps the pair`() = runTest {
            // Arrange
            val pending = pendingOf()
            val error = PolymarketSessionKeyError.RelayerRejected(detail = "expired")
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                signed(pending.revocation, pending.authorization),
            )
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, pending.revocation) } returns
                error.left()

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.StaleSignature(cause = error).left(),
                ),
            )
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        @Test
        fun `GIVEN the store refuses the pair WHEN renew THEN it fails and nothing is sent`() = runTest {
            // Arrange
            val pending = pendingOf()
            val error = PolymarketSessionKeyError.KeyMissing
            pendingAuthorizations.storeResult = error.left()
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                signed(pending.revocation, pending.authorization),
            )

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(error).left()),
            )
            coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
            coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
        }

        @Test
        fun `GIVEN the revocation was executed WHEN resume THEN the stored authorization is sent and the pair cleared`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)), listOf(key()))

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) }
                coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
                coVerify(exactly = 0) { signBatches(any(), any()) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the resumed authorization send outlasts the deadline WHEN resume THEN the wallet is released unsettled`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } coAnswers {
                    awaitCancellation()
                }
                givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))
                val interactor = createInteractor()
                var progress: List<PolymarketSessionKeyProgress> = emptyList()

                // Act
                val resuming = launch { progress = interactor.resume(USER_WALLET_ID).toList() }
                advanceTimeBy(FOLLOW_UP_DEADLINE_MILLIS - 1)
                val batchBeforeDeadline = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}
                advanceTimeBy(2)
                resuming.join()
                val batchAfterDeadline = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}

                // Assert
                assertThat(batchBeforeDeadline).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
                assertThat(batchAfterDeadline).isEqualTo(Unit.right())
                assertThat(progress.last()).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Unsettled(
                            key(status = PolymarketSessionKeyStatus.REVOKED),
                        ).left(),
                    ),
                )
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
            }

        @Test
        fun `GIVEN the revocation was not executed WHEN resume THEN it is sent before the authorization`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, pending.revocation) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(
                listOf(key(validUntil = NOW.plusSeconds(3_600))),
                listOf(key(status = PolymarketSessionKeyStatus.REVOKED)),
                listOf(key()),
            )

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            coVerifyOrder {
                sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, pending.revocation)
                sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization)
            }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the key is already recorded WHEN resume THEN nothing is sent and the pair is cleared`(
            model: RecordedModel,
        ) = runTest {
            // Arrange
            pendingAuthorizations.store(USER_WALLET_ID, pendingOf())
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(9).right()
            givenWalletReads(listOf(key(status = model.status)), listOf(key()))

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
            coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN the authorization expired WHEN resume THEN it ends stale, sends nothing and clears the pair`() =
            runTest {
                // Arrange
                val expired = expiredPendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, expired)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
                givenWalletReads(emptyList())

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                    ),
                )
                coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the authorization is refused for good WHEN resume THEN the pair is cleared`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                PolymarketSessionKeyError.SessionKeyLimitReached.left()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.SessionKeyLimitReached).left(),
                ),
            )
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN the wallet is not authorized for the device WHEN resume THEN the pair is kept`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                PolymarketSessionKeyError.WalletNotAuthorized.left()
            coEvery { walletRelinker.relink(USER_WALLET_ID) } returns true
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.WalletNotAuthorized).left(),
                ),
            )
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
            coVerify(exactly = 0) { walletRelinker.relink(any()) }
            coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) }
        }

        @Test
        fun `GIVEN the session is not authorized WHEN resume THEN the pair is kept`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                PolymarketSessionKeyError.Unauthorized.left()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Unauthorized).left(),
                ),
            )
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        @Test
        fun `GIVEN the wallet stays busy on the unsent revocation WHEN resume THEN it fails busy and the pair is kept`() =
            runTest {
                // Arrange
                val busy = PolymarketSessionKeyError.WalletBusy(5.seconds)
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, pending.revocation) } returns
                    busy.left()
                givenWalletReads(listOf(key(validUntil = NOW.plusSeconds(3_600))))

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(busy).left()),
                )
                coVerify(exactly = 2) { sessionKeyRepository.revokeSessionKey(any(), any()) }
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
            }

        @Test
        fun `GIVEN the revoked key stays active WHEN resume THEN the revocation failed and the pair is cleared`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
                coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, pending.revocation) } returns
                    key(status = PolymarketSessionKeyStatus.REVOKING).right()
                givenWalletReads(listOf(key(validUntil = NOW.plusSeconds(3_600))), listOf(key()))

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.RevocationFailed(key()).left(),
                    ),
                )
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the wallet nonce cannot be read WHEN resume THEN it fails on the network and keeps the pair`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns
                    DataError.UserWalletError.WrongUserWallet(message = "boom").left()
                givenWalletReads(emptyList())

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network).left(),
                    ),
                )
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            }

        @Test
        fun `GIVEN the wallet nonce moved past the authorization WHEN resume THEN it ends stale and clears the pair`() =
            runTest {
                // Arrange
                pendingAuthorizations.store(USER_WALLET_ID, pendingOf())
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(9).right()
                givenWalletReads(emptyList())

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                    ),
                )
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
            }

        @ParameterizedTest
        @MethodSource("provideUnrevokedModels")
        fun `GIVEN the nonce is past the revocation but the key shows none WHEN resume THEN it is unsettled and kept`(
            model: UnrevokedModel,
        ) = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
            givenWalletReads(model.sessionKeys)

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.Unsettled(model.sessionKeys.single()).left(),
                ),
            )
            coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
            coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        @Test
        fun `GIVEN the wallet nonce read hangs WHEN resume THEN the wallet is released at the deadline`() = runTest {
            // Arrange
            pendingAuthorizations.store(USER_WALLET_ID, pendingOf())
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } coAnswers { awaitCancellation() }
            val interactor = createInteractor()
            var progress: List<PolymarketSessionKeyProgress> = emptyList()

            // Act
            val resuming = launch { progress = interactor.resume(USER_WALLET_ID).toList() }
            advanceTimeBy(FOLLOW_UP_DEADLINE_MILLIS - 1)
            val batchBeforeDeadline = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}
            advanceTimeBy(2)
            resuming.join()
            val batchAfterDeadline = depositWalletLock.withBatchOrBusy(USER_WALLET_ID) {}

            // Assert
            assertThat(batchBeforeDeadline).isEqualTo(Busy.FAST_TRADING_CHANGE.left())
            assertThat(batchAfterDeadline).isEqualTo(Unit.right())
            assertThat(progress.last()).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                ),
            )
            coVerify(exactly = 0) { polymarketRepository.getWalletStatusByWalletId(any()) }
        }

        @Test
        fun `GIVEN the revocation nonce is already used WHEN renew THEN it ends stale and keeps the pair`() = runTest {
            // Arrange
            val pending = pendingOf()
            val error = PolymarketSessionKeyError.NonceAlreadyUsed
            givenSigned(
                nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY), authorize()),
                signed(pending.revocation, pending.authorization),
            )
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, pending.revocation) } returns
                error.left()

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(
                    PolymarketSessionKeyLifecycleError.StaleSignature(cause = error).left(),
                ),
            )
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        @Test
        fun `GIVEN the wallet nonce reads behind the revocation WHEN resume THEN it fails on the network and keeps the pair`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(6).right()
                givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKING)))

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network).left(),
                    ),
                )
                coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
            }

        @Test
        fun `GIVEN a replacement whose previous key was revoked WHEN resume THEN the new key is authorized`() = runTest {
            // Arrange
            val pending = replacementPendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(
                listOf(key(address = PREVIOUS, status = PolymarketSessionKeyStatus.REVOKED)),
                listOf(key(address = PREVIOUS, status = PolymarketSessionKeyStatus.REVOKED), key()),
            )

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) }
            coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN a replacement already accepted WHEN resume THEN nothing is sent and the pair is cleared`() = runTest {
            // Arrange
            pendingAuthorizations.store(USER_WALLET_ID, replacementPendingOf())
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(9).right()
            givenWalletReads(
                listOf(
                    key(address = PREVIOUS, status = PolymarketSessionKeyStatus.REVOKED),
                    key(status = PolymarketSessionKeyStatus.PENDING),
                ),
                listOf(key(address = PREVIOUS, status = PolymarketSessionKeyStatus.REVOKED), key()),
            )

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
            coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN the relayer keeps rejecting the authorization WHEN resume THEN the pair is kept`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            val error = PolymarketSessionKeyError.RelayerRejected(detail = "wallet has in-flight action")
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                error.left()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.StaleSignature(error).left()),
            )
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        @Test
        fun `GIVEN the authorization ends with an unknown server error WHEN resume THEN the pair is kept`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            val error = PolymarketSessionKeyError.Unknown(httpCode = 500, reason = null, detail = null)
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                error.left()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(error).left()),
            )
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        @Test
        fun `GIVEN the revoked key record is dropped and unlisted WHEN resume THEN the authorization is sent`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
                coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returnsMany listOf(
                    emptyList<PolymarketSessionSigner>().right(),
                    listOf(signer(KEY)).right(),
                )
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(emptyList(), listOf(key()))

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) }
                coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the revoked key record is dropped but still listed WHEN resume THEN the pair is kept unsettled`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
                coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns listOf(signer(KEY)).right()
                givenWalletReads(emptyList())

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                val error = (actual as PolymarketSessionKeyProgress.Finished).result.leftOrNull()
                assertThat(error).isInstanceOf(PolymarketSessionKeyLifecycleError.Unsettled::class.java)
                val dropped = (error as PolymarketSessionKeyLifecycleError.Unsettled).sessionKey
                assertThat(dropped.address).isEqualTo(KEY)
                assertThat(dropped.status).isEqualTo(PolymarketSessionKeyStatus.REVOKING)
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
            }

        @Test
        fun `GIVEN the revoked key record is dropped and signers unread WHEN resume twice THEN the pair is kept and sent`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
                coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returnsMany
                    List(UNLISTING_ATTEMPTS) { PolymarketAuthError.Network.left() } + listOf(
                        emptyList<PolymarketSessionSigner>().right(),
                        listOf(signer(KEY)).right(),
                    )
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(emptyList(), emptyList(), listOf(key()))
                val interactor = createInteractor()

                // Act
                val first = interactor.resume(USER_WALLET_ID).toList().last()
                val keptAfterFirst = pendingAuthorizations.stored(USER_WALLET_ID)
                val second = interactor.resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(first).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network).left(),
                    ),
                )
                assertThat(keptAfterFirst).isEqualTo(pending)
                assertThat(second).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the revoked key record is dropped and listed for a while WHEN resume THEN the authorization is sent`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
                coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returnsMany listOf(
                    listOf(signer(KEY)).right(),
                    listOf(signer(KEY)).right(),
                    emptyList<PolymarketSessionSigner>().right(),
                    listOf(signer(KEY)).right(),
                )
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                    key(status = PolymarketSessionKeyStatus.PENDING).right()
                givenWalletReads(emptyList(), listOf(key()))

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
                coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN the revoked key record is dropped and unlisted WHEN the authorization fails THEN it follows a revocation`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
                givenSignersWithoutKey()
                coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                    PolymarketSessionKeyError.SessionKeyBusy.left()
                givenWalletReads(emptyList())

                // Act
                val progress = createInteractor().resume(USER_WALLET_ID).toList()

                // Assert
                assertThat(progress.map { it::class }).containsExactly(
                    PolymarketSessionKeyProgress.Revoking::class,
                    PolymarketSessionKeyProgress.Revoked::class,
                    PolymarketSessionKeyProgress.Finished::class,
                ).inOrder()
                val revoked = progress.filterIsInstance<PolymarketSessionKeyProgress.Revoked>().single().sessionKey
                assertThat(revoked.address).isEqualTo(KEY)
                assertThat(revoked.status).isEqualTo(PolymarketSessionKeyStatus.REVOKED)
                assertThat(progress.last()).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.SessionKeyBusy).left(),
                    ),
                )
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
            }

        @Test
        fun `GIVEN the revoked key record is dropped and no owner credentials WHEN resume THEN the pair is kept`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
                coEvery { getApiCredentials(USER_WALLET_ID) } returns null
                givenWalletReads(emptyList())

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                val error = (actual as PolymarketSessionKeyProgress.Finished).result.leftOrNull()
                assertThat(error).isInstanceOf(PolymarketSessionKeyLifecycleError.Unsettled::class.java)
                val dropped = (error as PolymarketSessionKeyLifecycleError.Unsettled).sessionKey
                assertThat(dropped.address).isEqualTo(KEY)
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
                coVerify(exactly = 0) { sessionKeyRepository.getSessionSigners(any()) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
            }

        @Test
        fun `GIVEN the revocation is settling at its nonce WHEN resume THEN it is awaited, not resent`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(
                listOf(key(status = PolymarketSessionKeyStatus.REVOKING)),
                listOf(key(status = PolymarketSessionKeyStatus.REVOKED)),
                listOf(key()),
            )

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
            coVerify(exactly = 1) { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN the revocation has 45 s left WHEN resume THEN it is sent before the authorization`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
            coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, pending.revocation) } returns
                key(status = PolymarketSessionKeyStatus.REVOKING).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(
                listOf(key(validUntil = NOW.plusSeconds(3_600))),
                listOf(key(status = PolymarketSessionKeyStatus.REVOKED)),
                listOf(key()),
            )
            delay(REVOCATION_45_SECONDS_LEFT_MILLIS)

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            coVerifyOrder {
                sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, pending.revocation)
                sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization)
            }
        }

        @Test
        fun `GIVEN the revocation is within its send margin WHEN resume THEN it ends stale and the pair is kept`() =
            runTest {
                // Arrange
                val pending = pendingOf()
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
                givenWalletReads(listOf(key(validUntil = NOW.plusSeconds(3_600))))
                delay(REVOCATION_EXPIRED_AFTER_MILLIS)

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                    ),
                )
                coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
            }

        @Test
        fun `GIVEN the revocation deadline passed while the authorization is alive WHEN resume THEN the pair is cleared`() =
            runTest {
                // Arrange
                pendingAuthorizations.store(USER_WALLET_ID, pendingOf())
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(7).right()
                givenWalletReads(listOf(key(validUntil = NOW.plusSeconds(3_600))))
                delay(REVOCATION_DEADLINE_PASSED_AFTER_MILLIS)

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                    ),
                )
                coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
            }

        @Test
        fun `GIVEN an executable pair WHEN enable THEN it is refused as in progress and the pair is kept`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
            )
            coVerify(exactly = 0) { signBatches(any(), any()) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        @Test
        fun `GIVEN an executable pair WHEN renew THEN it is refused as in progress and the pair is kept`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)

            // Act
            val actual = createInteractor().renew(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
            )
            coVerify(exactly = 0) { signBatches(any(), any()) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        @Test
        fun `GIVEN an expired pair WHEN enable THEN it proceeds and the pair is cleared`() = runTest {
            // Arrange
            val expired = expiredPendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, expired)
            givenSigned(nonEmptyListOf(authorize()), signed(authorization()))
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns key().right()

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(PolymarketSessionKeyProgress.Finished(key().right()))
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isNull()
        }

        @Test
        fun `GIVEN a pair 20 s before its deadline WHEN enable THEN it is refused as in progress and kept`() = runTest {
            // Arrange
            val pending = pendingDueIn(seconds = 20)
            pendingAuthorizations.store(USER_WALLET_ID, pending)

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
            )
            coVerify(exactly = 0) { signBatches(any(), any()) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        @Test
        fun `GIVEN the pair cannot be read WHEN enable THEN it is refused as in progress and nothing is signed`() =
            runTest {
                // Arrange
                pendingAuthorizations.readFailure = PolymarketSessionKeyError.Failure(IllegalStateException("locked"))

                // Act
                val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.OperationInProgress.left(),
                    ),
                )
                coVerify(exactly = 0) { signBatches(any(), any()) }
            }

        @Test
        fun `GIVEN the pair cannot be read WHEN resume THEN it fails, sends nothing and keeps the pair`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            val error = PolymarketSessionKeyError.Failure(IllegalStateException("locked"))
            pendingAuthorizations.readFailure = error

            // Act
            val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.Failed(error).left()),
            )
            coVerify(exactly = 0) { sessionKeyRepository.revokeSessionKey(any(), any()) }
            coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        @Test
        fun `GIVEN a pair 20 s before its deadline WHEN resume THEN it ends stale and keeps the pair until the deadline`() =
            runTest {
                // Arrange
                val pending = pendingDueIn(seconds = 20)
                pendingAuthorizations.store(USER_WALLET_ID, pending)
                coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
                givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)))

                // Act
                val actual = createInteractor().resume(USER_WALLET_ID).toList().last()

                // Assert
                assertThat(actual).isEqualTo(
                    PolymarketSessionKeyProgress.Finished(
                        PolymarketSessionKeyLifecycleError.StaleSignature(cause = null).left(),
                    ),
                )
                coVerify(exactly = 0) { sessionKeyRepository.authorizeSessionKey(any(), any()) }
                assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
            }

        @Test
        fun `GIVEN a stored pair WHEN resume THEN the wallet nonce is read before the session keys`() = runTest {
            // Arrange
            val pending = pendingOf()
            pendingAuthorizations.store(USER_WALLET_ID, pending)
            coEvery { polymarketRepository.getRelayerNonce(OWNER) } returns BigInteger.valueOf(8).right()
            coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, pending.authorization) } returns
                key(status = PolymarketSessionKeyStatus.PENDING).right()
            givenWalletReads(listOf(key(status = PolymarketSessionKeyStatus.REVOKED)), listOf(key()))

            // Act
            createInteractor().resume(USER_WALLET_ID).toList()

            // Assert
            coVerifyOrder {
                polymarketRepository.getRelayerNonce(OWNER)
                polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue)
            }
        }

        @Test
        fun `GIVEN a pair 40 s before its deadline WHEN enable THEN it is refused as in progress and kept`() = runTest {
            // Arrange
            val pending = pendingDueIn(seconds = 40)
            pendingAuthorizations.store(USER_WALLET_ID, pending)

            // Act
            val actual = createInteractor().enable(USER_WALLET_ID).toList().last()

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketSessionKeyProgress.Finished(PolymarketSessionKeyLifecycleError.OperationInProgress.left()),
            )
            coVerify(exactly = 0) { signBatches(any(), any()) }
            assertThat(pendingAuthorizations.stored(USER_WALLET_ID)).isEqualTo(pending)
        }

        private fun pendingDueIn(seconds: Long) =
            pendingOf(authorization = authorization(nonce = "8", deadline = (NOW.epochSecond + seconds).toString()))

        private fun provideTestModels() = listOf(
            RecordedModel(status = PolymarketSessionKeyStatus.PENDING),
            RecordedModel(status = PolymarketSessionKeyStatus.ACTIVE),
        )

        private fun provideUnrevokedModels() = listOf(
            UnrevokedModel(sessionKeys = listOf(key(validUntil = NOW.plusSeconds(3_600)))),
        )

        private fun expiredPendingOf(): PolymarketPendingAuthorization {
            val pastDeadline = (NOW.epochSecond - 1).toString()
            return pendingOf(
                revocation = revocation(nonce = "7").copy(deadline = pastDeadline),
                authorization = authorization(nonce = "8", deadline = pastDeadline),
            )
        }

        private fun replacementPendingOf() = pendingOf(
            revocation = revocation(address = PREVIOUS, nonce = "7"),
            authorization = authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE, replaces = PREVIOUS),
        ).copy(purpose = PolymarketPendingAuthorization.Purpose.REPLACE)

        private fun pendingOf(
            revocation: PolymarketSessionKeyRevocation = revocation(nonce = "7"),
            authorization: PolymarketSessionKeyAuthorization =
                authorization(nonce = "8", deadline = FOLLOW_UP_DEADLINE),
        ) = PolymarketPendingAuthorization(
            revocation = revocation,
            authorization = authorization,
            purpose = PolymarketPendingAuthorization.Purpose.EXTEND,
        )
    }

    data class RecordedModel(val status: PolymarketSessionKeyStatus)

    data class UnrevokedModel(val sessionKeys: List<PolymarketSessionKey>)

    private fun TestScope.createInteractor() = ManagePolymarketSessionKeyInteractor(
        signBatches = signBatches,
        sessionKeyRepository = sessionKeyRepository,
        polymarketRepository = polymarketRepository,
        sessionKeyStore = sessionKeyStore,
        deviceIdProvider = deviceIdProvider,
        sessionCredentialsProvider = sessionCredentialsProvider,
        tradingStore = tradingStore,
        getApiCredentials = getApiCredentials,
        deriveApiCredentials = deriveApiCredentials,
        depositWalletLock = depositWalletLock,
        pendingAuthorizations = pendingAuthorizations,
        walletRelinker = walletRelinker,
        clock = SchedulerClock(testScheduler, NOW),
    )

    private fun givenSigned(
        batches: NonEmptyList<PolymarketSessionKeyBatch>,
        signed: PolymarketSignedSessionKeyBatches,
    ) {
        coEvery { signBatches(USER_WALLET_ID, batches) } returns signed.right()
    }

    private fun givenSigningSuspended(): CompletableDeferred<Unit> {
        val signing = CompletableDeferred<Unit>()
        coEvery { signBatches(USER_WALLET_ID, any()) } coAnswers {
            signing.await()
            signed(authorization()).right()
        }
        coEvery { sessionKeyRepository.authorizeSessionKey(USER_WALLET_ID, any()) } returns key().right()
        return signing
    }

    private fun givenWalletReads(vararg sessionKeys: List<PolymarketSessionKey>) {
        coEvery { polymarketRepository.getWalletStatusByWalletId(USER_WALLET_ID.stringValue) } returnsMany
            sessionKeys.map { keys -> walletState(keys).right() }
    }

    private fun givenDroppedWhileRevoking() {
        givenSigned(nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(KEY)), signed(revocation()))
        coEvery { sessionKeyRepository.revokeSessionKey(USER_WALLET_ID, revocation()) } returns
            key(status = PolymarketSessionKeyStatus.REVOKING).right()
        givenWalletReads(emptyList())
    }

    private fun givenSignersWithoutKey() {
        coEvery { sessionKeyRepository.getSessionSigners(OWNER_IDENTITY) } returns
            emptyList<PolymarketSessionSigner>().right()
    }

    private fun walletState(sessionKeys: List<PolymarketSessionKey>) = PolymarketWalletState(
        depositWalletAddress = DEPOSIT_WALLET,
        status = PolymarketWalletStatus.READY_TO_TRADE,
        sessionKeys = sessionKeys,
    )

    private fun heldWithdrawal() = PredictionWithdrawalRecord(
        batch = PredictionWithdrawalBatch(
            ownerAddress = "0xowner",
            depositWalletAddress = "0xdeposit",
            nonce = "9",
            deadline = (Instant.now().epochSecond + 600).toString(),
            call = PolymarketApprovalCall(target = "0xtarget", value = "0", data = "0xa9059cbb"),
            signature = "0xsignature",
        ),
        transactionId = "0x4f2c",
    )

    private fun claimParams() = SubmitPredictionClaimInteractor.Params(
        userWalletId = USER_WALLET_ID,
        walletId = USER_WALLET_ID.stringValue,
        ownerAddress = OWNER,
        depositWalletAddress = OWNER,
        conditionId = "0xcondition",
        assetId = "1",
        isNegRisk = false,
        version = null,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val OWNER = "0x1111111111111111111111111111111111111111"
        const val DEPOSIT_WALLET = "0x2222222222222222222222222222222222222222"
        const val KEY = "0x5e55000000000000000000000000000000000001"
        const val PREVIOUS = "0x5e55000000000000000000000000000000000002"
        const val FOREIGN = "0x5e55000000000000000000000000000000000003"
        const val DEVICE_ID = "device"
        const val DEVICE_NAME = "Pixel"
        const val SETTLE_TIMEOUT_MILLIS = 30 * 60 * 1_000L
        const val SECONDS_INSIDE_SEND_MARGIN = 20L
        const val STALE_PENDING_AGE_SECONDS = 11 * 60L
        const val SECONDS_INSIDE_BUSY_PAUSE = 85L
        const val SECONDS_INSIDE_DEFAULT_PAUSE = 34L
        val FOLLOW_UP_BUSY_PAUSE = 2_000.seconds
        const val BUSY_RETRY_DELAY_MILLIS = 1_500L
        const val LISTING_ATTEMPTS = 10
        const val LISTING_WAIT_MILLIS = (LISTING_ATTEMPTS - 1) * 3_000L
        const val UNLISTING_ATTEMPTS = 20
        const val RELAY_POLL_MILLIS = 3_000L
        const val SENDABLE_FOLLOW_UP_MILLIS = 1_200_000L - 30_000L
        const val FOLLOW_UP_DEADLINE_MILLIS = 1_200_000L
        const val REVOCATION_EXPIRED_AFTER_MILLIS = 600_000L - 30_000L
        const val REVOCATION_45_SECONDS_LEFT_MILLIS = 600_000L - 45_000L
        const val REVOCATION_DEADLINE_PASSED_AFTER_MILLIS = 601_000L
        val NOW: Instant = Instant.ofEpochSecond(1_789_430_000)
        val VALID_UNTIL: Instant = NOW.plusSeconds(180L * 24 * 60 * 60)
        val DEADLINE = (NOW.epochSecond + 600).toString()
        val FOLLOW_UP_DEADLINE = (NOW.epochSecond + 1_200).toString()
        const val REVOCATION_WINDOW_MILLIS = 600_000L
        const val DEADLINE_MILLIS = 600_000L
        val CALL = PolymarketApprovalCall(target = DEPOSIT_WALLET, value = "0", data = "0x")
        val OWNER_CREDENTIALS = PolymarketApiCredentials(apiKey = "owner", secret = "s", passphrase = "p")
        val SESSION_CREDENTIALS = PolymarketApiCredentials(apiKey = "session", secret = "s", passphrase = "p")
        val OWNER_IDENTITY = PolymarketClobIdentity.Owner(address = OWNER, credentials = OWNER_CREDENTIALS)

        fun key(
            address: String = KEY,
            status: PolymarketSessionKeyStatus = PolymarketSessionKeyStatus.ACTIVE,
            isEnabled: Boolean = true,
            validUntil: Instant? = VALID_UNTIL,
        ) = PolymarketSessionKey(
            address = address,
            deviceId = DEVICE_ID,
            deviceName = DEVICE_NAME,
            isEnabled = isEnabled,
            status = status,
            scopes = listOf("CLOB"),
            validUntil = validUntil,
            renewAfter = null,
            authorizedAt = null,
            createdAt = NOW,
        )

        fun signer(address: String, validUntil: Instant? = VALID_UNTIL) =
            PolymarketSessionSigner(address = address, scopes = listOf("CLOB"), validUntil = validUntil)

        fun authorize(replaces: String? = null) = PolymarketSessionKeyBatch.Authorize(
            sessionKeyAddress = KEY,
            deviceId = DEVICE_ID,
            deviceName = DEVICE_NAME,
            replacesSessionKeyAddress = replaces,
        )

        fun authorization(nonce: String = "7", deadline: String = DEADLINE, replaces: String? = null) =
            PolymarketSessionKeyAuthorization(
                ownerAddress = OWNER,
                depositWalletAddress = DEPOSIT_WALLET,
                sessionKeyAddress = KEY,
                deviceId = DEVICE_ID,
                deviceName = DEVICE_NAME,
                validUntil = VALID_UNTIL.epochSecond.toString(),
                nonce = nonce,
                deadline = deadline,
                call = CALL,
                signature = "0xsig$nonce",
                replacesSessionKeyAddress = replaces,
            )

        fun revocation(address: String = KEY, nonce: String = "7") = PolymarketSessionKeyRevocation(
            ownerAddress = OWNER,
            depositWalletAddress = DEPOSIT_WALLET,
            sessionKeyAddress = address,
            nonce = nonce,
            deadline = DEADLINE,
            call = CALL,
            signature = "0xrevoke$nonce",
        )

        fun signed(
            authorization: PolymarketSessionKeyAuthorization,
            ownerClobAuth: PolymarketSignedOnboarding.SignedClobAuth? = null,
        ) = PolymarketSignedSessionKeyBatches(
            ownerClobAuth = ownerClobAuth,
            batches = listOf(PolymarketSignedSessionKeyBatches.Signed.Authorization(authorization)),
        )

        fun signed(revocation: PolymarketSessionKeyRevocation) = PolymarketSignedSessionKeyBatches(
            ownerClobAuth = null,
            batches = listOf(PolymarketSignedSessionKeyBatches.Signed.Revocation(revocation)),
        )

        fun signed(
            revocation: PolymarketSessionKeyRevocation,
            authorization: PolymarketSessionKeyAuthorization,
        ) = PolymarketSignedSessionKeyBatches(
            ownerClobAuth = null,
            batches = listOf(
                PolymarketSignedSessionKeyBatches.Signed.Revocation(revocation),
                PolymarketSignedSessionKeyBatches.Signed.Authorization(authorization),
            ),
        )
    }
}