package com.tangem.domain.polymarket.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.interactor.PolymarketSessionKeyOverview
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketSessionCredentialsError
import com.tangem.domain.polymarket.model.PolymarketSessionKey
import com.tangem.domain.polymarket.model.PolymarketSessionKeyStatus
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.PolymarketWalletState
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.model.PredictionOrderSessionKeyWindow
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PreparedSessionKeySigning
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyAssessment
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyReconciliation
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStateService
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperation
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationOutcome
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRunner
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationStage
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationState
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
internal class ObservePredictionOrderSessionKeyWindowUseCaseTest {

    private val overview = MutableStateFlow<Either<PolymarketWalletError, PolymarketSessionKeyOverview>>(
        tradableOverview().right(),
    )
    private val operations = MutableStateFlow(PolymarketSessionKeyOperationState.IDLE)
    private var isInFlight = false

    private var isRefused = false

    private val stateService: PolymarketSessionKeyStateService = mockk {
        every { observeRefreshed(USER_WALLET_ID) } returns overview
    }
    private val operationRunner: PolymarketSessionKeyOperationRunner = mockk()
    private val tradingStore: PolymarketSessionKeyTradingStore = mockk {
        every { isRefused(USER_WALLET_ID, SESSION_KEY) } answers { isRefused }
    }
    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider = mockk()
    private val fixedClockUseCase = createUseCase(clock = Clock.fixed(NOW, ZoneOffset.UTC))

    @BeforeEach
    fun setUp() {
        overview.value = tradableOverview().right()
        operations.value = PolymarketSessionKeyOperationState.IDLE
        isInFlight = false
        isRefused = false
        clearMocks(operationRunner, sessionCredentialsProvider)
        coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, any()) } returns true
        coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns CREDENTIALS_ERROR.left()
        every { operationRunner.observe(USER_WALLET_ID) } returns operations
        coEvery { operationRunner.isInFlight(USER_WALLET_ID, SESSION_KEY) } answers { isInFlight }
    }

    @Test
    fun `GIVEN a tradable key and nothing in flight WHEN observed THEN an open window is emitted`() =
        runTest {
            // Act
            val windows = collect()

            // Assert
            assertThat(windows).containsExactly(OPEN)
        }

    @Test
    fun `GIVEN the route is prepared WHEN observed THEN the window comes first and then with the prepared route`() =
        runTest {
            // Arrange
            coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns SESSION_IDENTITY.right()

            // Act
            val windows = collect()

            // Assert
            assertThat(windows).containsExactly(
                OPEN,
                PredictionOrderSessionKeyWindow(prepared = PREPARED, closesAt = CLOSES_AT),
            ).inOrder()
        }

    @Test
    fun `GIVEN an open window WHEN the signing margin is not reached yet THEN the window stays open`() = runTest {
        // Arrange
        val windows = collect()

        // Act
        advanceTimeBy(delayTimeMillis = WINDOW.toMillis())

        // Assert
        assertThat(windows).containsExactly(OPEN)
    }

    @Test
    fun `GIVEN an open window WHEN the signing margin is reached THEN the window closes`() = runTest {
        // Arrange
        val windows = collect()

        // Act
        advanceTimeBy(delayTimeMillis = WINDOW.toMillis() + 1)

        // Assert
        assertThat(windows).containsExactly(OPEN, null).inOrder()
    }

    @Test
    fun `GIVEN a prepared route WHEN the signing margin is reached THEN the window closes with it`() = runTest {
        // Arrange
        coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns SESSION_IDENTITY.right()
        val windows = collect()

        // Act
        advanceTimeBy(delayTimeMillis = WINDOW.toMillis() + 1)

        // Assert
        assertThat(windows).containsExactly(OPEN, PredictionOrderSessionKeyWindow(prepared = PREPARED, closesAt = CLOSES_AT), null).inOrder()
    }

    @Test
    fun `GIVEN an open window WHEN the key is extended before the margin THEN the old margin closes nothing`() = runTest {
        // Arrange
        val extendedUntil = VALID_UNTIL + Duration.ofDays(1)
        val windows = collect(useCase = createUseCase(clock = virtualClock()))

        // Act
        overview.value = tradableOverview(validUntil = extendedUntil).right()
        runCurrent()
        advanceTimeBy(delayTimeMillis = WINDOW.toMillis() + 1)

        // Assert
        assertThat(windows).containsExactly(
            OPEN,
            PredictionOrderSessionKeyWindow(prepared = null, closesAt = extendedUntil - SIGNING_MARGIN),
        ).inOrder()
    }

    @Test
    fun `GIVEN the session credentials hang WHEN the signing margin is reached THEN the window closes`() = runTest {
        // Arrange
        coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } coAnswers { awaitCancellation() }
        val windows = collect(useCase = createUseCase(clock = virtualClock()))

        // Act
        advanceTimeBy(delayTimeMillis = WINDOW.toMillis() + 1)

        // Assert
        assertThat(windows).containsExactly(OPEN, null).inOrder()
    }

    @Test
    fun `GIVEN the session credentials hang WHEN observed THEN the window is emitted without a prepared route`() =
        runTest {
            // Arrange
            coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } coAnswers { awaitCancellation() }

            // Act
            val windows = collect()

            // Assert
            assertThat(windows).containsExactly(OPEN)
        }

    @Test
    fun `GIVEN the matching credentials in another case WHEN observed THEN the route is prepared with them`() =
        runTest {
            // Arrange
            val identity = SESSION_IDENTITY.copy(address = SESSION_KEY.uppercase().replace("0X", "0x"))
            coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns identity.right()

            // Act
            val windows = collect()

            // Assert
            assertThat(windows.last()?.prepared?.route).isEqualTo(PredictionOrderSigningRoute.Session(identity))
        }

    @Test
    fun `GIVEN the credentials cannot be derived WHEN observed THEN only the window without a prepared route`() =
        runTest {
            // Act
            val windows = collect()

            // Assert
            assertThat(windows).containsExactly(OPEN)
            coVerify(exactly = 1) { sessionCredentialsProvider.get(USER_WALLET_ID) }
        }

    @Test
    fun `GIVEN the credentials of another key WHEN observed THEN only the window without a prepared route`() =
        runTest {
            // Arrange
            coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns
                SESSION_IDENTITY.copy(address = OTHER_KEY).right()

            // Act
            val windows = collect()

            // Assert
            assertThat(windows).containsExactly(OPEN)
        }

    @Test
    fun `GIVEN Polymarket readiness is not recorded WHEN observed THEN no window is emitted and nothing is prepared`() =
        runTest {
            // Arrange
            coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, VALID_UNTIL) } returns false

            // Act
            val windows = collect()

            // Assert
            assertThat(windows).containsExactly(null)
            coVerify(exactly = 0) { sessionCredentialsProvider.get(any()) }
        }

    @Test
    fun `GIVEN an emitted window WHEN the readiness is forgotten and the runner re-emits THEN no window is emitted`() =
        runTest {
            // Arrange
            val windows = collect()

            // Act
            coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, VALID_UNTIL) } returns false
            operations.value = PolymarketSessionKeyOperationState(running = REVOKING_OTHER, finished = null)
            runCurrent()

            // Assert
            assertThat(windows).containsExactly(OPEN, null).inOrder()
        }

    @Test
    fun `GIVEN a tradable overview WHEN the exchange has refused the key THEN no window is emitted`() = runTest {
        // Arrange
        isRefused = true

        // Act
        val windows = collect()

        // Assert
        assertThat(windows).containsExactly(null)
    }

    @Test
    fun `GIVEN a tradable key whose record has no expiry WHEN observed THEN no window is emitted`() = runTest {
        // Arrange
        val tradable = tradableOverview()
        val keys = tradable.wallet.sessionKeys.map { key -> key.copy(validUntil = null) }
        overview.value = tradable.copy(wallet = tradable.wallet.copy(sessionKeys = keys)).right()

        // Act
        val windows = collect()

        // Assert
        assertThat(windows).containsExactly(null)
    }

    @Test
    fun `GIVEN a usable key WHEN an operation on another key runs THEN the window is kept`() = runTest {
        // Arrange
        val windows = collect()

        // Act
        operations.value = PolymarketSessionKeyOperationState(running = REVOKING_OTHER, finished = null)
        runCurrent()

        // Assert
        assertThat(windows).containsExactly(OPEN)
        coVerify(exactly = 2) { operationRunner.isInFlight(USER_WALLET_ID, SESSION_KEY) }
    }

    @Test
    fun `GIVEN a kept renewal pair in flight WHEN the key stops being tradable meanwhile THEN no window is emitted`() =
        runTest {
            // Arrange
            isInFlight = true
            val windows = collect()

            // Act
            overview.value = tradableOverview().copy(isTradable = false).right()
            isInFlight = false
            advanceTimeBy(delayTimeMillis = IN_FLIGHT_RECHECK_MILLIS + 1)
            runCurrent()

            // Assert
            assertThat(windows).containsExactly(null)
        }

    @Test
    fun `GIVEN a key the overview does not trade WHEN observed THEN no window is emitted`() = runTest {
        // Arrange
        overview.value = tradableOverview().copy(isTradable = false).right()

        // Act
        val windows = collect()

        // Assert
        assertThat(windows).containsExactly(null)
    }

    @Test
    fun `GIVEN no key on the device WHEN observed THEN no window is emitted`() = runTest {
        // Arrange
        overview.value = tradableOverview().copy(localKeyAddress = null).right()

        // Act
        val windows = collect()

        // Assert
        assertThat(windows).containsExactly(null)
    }

    @Test
    fun `GIVEN the overview failed to load WHEN observed THEN no window is emitted`() = runTest {
        // Arrange
        overview.value = PolymarketWalletError.Network.left()

        // Act
        val windows = collect()

        // Assert
        assertThat(windows).containsExactly(null)
    }

    @Test
    fun `GIVEN a key at the signing margin WHEN observed THEN no window is emitted`() = runTest {
        // Arrange
        overview.value = tradableOverview(validUntil = NOW + SIGNING_MARGIN).right()

        // Act
        val windows = collect()

        // Assert
        assertThat(windows).containsExactly(null)
    }

    @Test
    fun `GIVEN a settling key WHEN a reconcile publishes it tradable THEN the window is emitted`() = runTest {
        // Arrange
        overview.value = tradableOverview().copy(isTradable = false).right()
        val windows = collect()

        // Act
        overview.value = tradableOverview().right()
        runCurrent()

        // Assert
        assertThat(windows).containsExactly(null, OPEN).inOrder()
    }

    @Test
    fun `GIVEN a kept renewal pair in flight WHEN it stops being in flight THEN the window is emitted without an operation`() =
        runTest {
            // Arrange
            isInFlight = true
            val windows = collect()

            // Act
            isInFlight = false
            advanceTimeBy(delayTimeMillis = IN_FLIGHT_RECHECK_MILLIS + 1)
            runCurrent()

            // Assert
            assertThat(windows).containsExactly(null, OPEN).inOrder()
        }

    @Test
    fun `GIVEN a kept renewal pair in flight WHEN it is still in flight at the recheck THEN no window is emitted`() =
        runTest {
            // Arrange
            isInFlight = true
            val windows = collect()

            // Act
            advanceTimeBy(delayTimeMillis = IN_FLIGHT_RECHECK_MILLIS + 1)
            runCurrent()

            // Assert
            assertThat(windows).containsExactly(null)
        }

    @Test
    fun `GIVEN a usable key WHEN an operation on it starts THEN no window is emitted at once`() = runTest {
        // Arrange
        val windows = collect()

        // Act
        isInFlight = true
        operations.value = PolymarketSessionKeyOperationState(running = REVOKING, finished = null)
        runCurrent()

        // Assert
        assertThat(windows).containsExactly(OPEN, null).inOrder()
    }

    @Test
    fun `GIVEN an operation on the key WHEN it finishes THEN the window is emitted`() = runTest {
        // Arrange
        isInFlight = true
        operations.value = PolymarketSessionKeyOperationState(running = REVOKING, finished = null)
        val windows = collect()

        // Act
        isInFlight = false
        operations.value = PolymarketSessionKeyOperationState(running = null, finished = OUTCOME)
        runCurrent()

        // Assert
        assertThat(windows).containsExactly(null, OPEN).inOrder()
    }

    @Test
    fun `GIVEN an operation outcome WHEN only it is acknowledged THEN nothing is checked again`() = runTest {
        // Arrange
        operations.value = PolymarketSessionKeyOperationState(running = null, finished = OUTCOME)
        val windows = collect()

        // Act
        operations.value = PolymarketSessionKeyOperationState.IDLE
        runCurrent()

        // Assert
        assertThat(windows).containsExactly(OPEN)
        coVerify(exactly = 1) { operationRunner.isInFlight(USER_WALLET_ID, SESSION_KEY) }
    }

    private fun createUseCase(clock: Clock) = ObservePredictionOrderSessionKeyWindowUseCase(
        stateService = stateService,
        operationRunner = operationRunner,
        tradingStore = tradingStore,
        sessionCredentialsProvider = sessionCredentialsProvider,
        clock = clock,
    )

    private fun TestScope.virtualClock(): Clock = object : Clock() {
        override fun instant(): Instant = NOW.plusMillis(testScheduler.currentTime)

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = this
    }

    private fun TestScope.collect(
        useCase: ObservePredictionOrderSessionKeyWindowUseCase = fixedClockUseCase,
    ): List<PredictionOrderSessionKeyWindow?> {
        val windows = mutableListOf<PredictionOrderSessionKeyWindow?>()
        backgroundScope.launch { useCase(USER_WALLET_ID).collect(windows::add) }
        runCurrent()
        return windows
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val SESSION_KEY = "0x5e55000000000000000000000000000000000001"
        const val OTHER_KEY = "0x5e55000000000000000000000000000000000002"
        const val IN_FLIGHT_RECHECK_MILLIS = 5_000L
        val NOW: Instant = Instant.ofEpochSecond(1_790_000_000)
        val SIGNING_MARGIN: Duration = Duration.ofMinutes(10)
        val VALID_UNTIL: Instant = NOW + Duration.ofDays(30)
        val CLOSES_AT: Instant = VALID_UNTIL - SIGNING_MARGIN
        val WINDOW: Duration = Duration.between(NOW, CLOSES_AT)
        val OPEN = PredictionOrderSessionKeyWindow(prepared = null, closesAt = CLOSES_AT)
        val SESSION_IDENTITY = PolymarketClobIdentity.Session(
            address = SESSION_KEY,
            credentials = PolymarketApiCredentials(apiKey = "session", secret = "c2VjcmV0", passphrase = "pass"),
        )
        val CREDENTIALS_ERROR = PolymarketSessionCredentialsError.Auth(PolymarketAuthError.Network)
        val PREPARED = PreparedSessionKeySigning(
            route = PredictionOrderSigningRoute.Session(identity = SESSION_IDENTITY),
            validUntil = VALID_UNTIL,
        )
        val REVOKING = PolymarketSessionKeyOperation(
            id = 1L,
            request = PolymarketSessionKeyOperationRequest.Revoke(sessionKeyAddress = SESSION_KEY),
            targetAddress = SESSION_KEY,
            stage = PolymarketSessionKeyOperationStage.REVOKING,
        )
        val REVOKING_OTHER = PolymarketSessionKeyOperation(
            id = 2L,
            request = PolymarketSessionKeyOperationRequest.Revoke(sessionKeyAddress = OTHER_KEY),
            targetAddress = OTHER_KEY,
            stage = PolymarketSessionKeyOperationStage.REVOKING,
        )
        val OUTCOME = PolymarketSessionKeyOperationOutcome(
            id = 1L,
            request = REVOKING.request,
            result = PolymarketSessionKey(
                address = SESSION_KEY,
                deviceId = "device",
                deviceName = "Pixel",
                isEnabled = true,
                status = PolymarketSessionKeyStatus.REVOKED,
                scopes = listOf("CLOB"),
                validUntil = VALID_UNTIL,
                renewAfter = null,
                authorizedAt = null,
                createdAt = NOW,
            ).right(),
        )

        fun tradableOverview(validUntil: Instant = VALID_UNTIL) = PolymarketSessionKeyOverview(
            wallet = PolymarketWalletState(
                depositWalletAddress = "0x2222222222222222222222222222222222222222",
                status = PolymarketWalletStatus.READY_TO_TRADE,
                sessionKeys = listOf(
                    PolymarketSessionKey(
                        address = SESSION_KEY,
                        deviceId = "device",
                        deviceName = "Pixel",
                        isEnabled = true,
                        status = PolymarketSessionKeyStatus.ACTIVE,
                        scopes = listOf("CLOB"),
                        validUntil = validUntil,
                        renewAfter = null,
                        authorizedAt = null,
                        createdAt = NOW,
                    ),
                ),
            ),
            localKeyAddress = SESSION_KEY,
            deviceId = "device",
            assessment = PolymarketSessionKeyAssessment(
                deviceState = PolymarketSessionKeyDeviceState.OfferEnable,
                reconciliation = PolymarketSessionKeyReconciliation.Unavailable,
                nextChangeAt = null,
            ),
            isTradable = true,
            isSignersReadFailed = false,
        )
    }
}