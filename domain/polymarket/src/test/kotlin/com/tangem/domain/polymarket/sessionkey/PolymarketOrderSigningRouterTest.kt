package com.tangem.domain.polymarket.sessionkey

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketSessionCredentialsError
import com.tangem.domain.polymarket.model.PolymarketSessionKey
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyStatus
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.PolymarketWalletState
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRunner
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

internal class PolymarketOrderSigningRouterTest {

    private val repository: PolymarketRepository = mockk()
    private val sessionKeyStore: PolymarketSessionKeyStore = mockk()
    private val tradingStore: PolymarketSessionKeyTradingStore = mockk(relaxUnitFun = true)
    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider = mockk()
    private val operationRunner: PolymarketSessionKeyOperationRunner = mockk()
    private var isOperationInFlight = false

    private val router = PolymarketOrderSigningRouter(
        polymarketRepository = repository,
        sessionKeyStore = sessionKeyStore,
        tradingStore = tradingStore,
        sessionCredentialsProvider = sessionCredentialsProvider,
        operationRunner = operationRunner,
        clock = Clock.fixed(NOW, ZoneOffset.UTC),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            repository,
            sessionKeyStore,
            tradingStore,
            sessionCredentialsProvider,
            operationRunner,
        )
        isOperationInFlight = false
        coEvery { operationRunner.isInFlight(any(), any()) } answers { isOperationInFlight }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Route {

        @BeforeEach
        fun arrangeTradableKey() {
            coEvery { sessionKeyStore.heldAddress(USER_WALLET_ID) } returns SESSION_KEY
            every { tradingStore.isRefused(USER_WALLET_ID, SESSION_KEY) } returns false
            every { tradingStore.isMissingOnExchange(USER_WALLET_ID, SESSION_KEY) } returns false
            coEvery { repository.getWalletStatusByWalletId(WALLET_ID) } returns walletState().right()
            coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, VALID_UNTIL) } returns true
            coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns SESSION_IDENTITY.right()
        }

        @Test
        fun `GIVEN every condition holds WHEN route THEN signs with the session key`() = runTest {
            // Act
            val actual = router.route(addresses = ADDRESSES)

            // Assert
            assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Session(identity = SESSION_IDENTITY))
        }

        @Test
        fun `GIVEN an operation runs WHEN route THEN asks the runner about the held key only`() = runTest {
            // Arrange
            coEvery { operationRunner.isInFlight(USER_WALLET_ID, any()) } answers { secondArg<String>() != SESSION_KEY }

            // Act
            val actual = router.route(addresses = ADDRESSES)

            // Assert
            assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Session(identity = SESSION_IDENTITY))
            coVerify { operationRunner.isInFlight(USER_WALLET_ID, SESSION_KEY) }
        }

        @Test
        fun `GIVEN no session key on the device WHEN route THEN signs with the owner key and reads nothing`() =
            runTest {
                // Arrange
                coEvery { sessionKeyStore.heldAddress(USER_WALLET_ID) } returns null

                // Act
                val actual = router.route(addresses = ADDRESSES)

                // Assert
                assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Owner)
                coVerify(exactly = 0) { repository.getWalletStatusByWalletId(any()) }
                coVerify(exactly = 0) { sessionCredentialsProvider.get(any()) }
            }

        @Test
        fun `GIVEN an own session key operation is in progress WHEN route THEN signs with the owner key`() = runTest {
            // Arrange
            isOperationInFlight = true

            // Act
            val actual = router.route(addresses = ADDRESSES)

            // Assert
            assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Owner)
            coVerify(exactly = 0) { sessionCredentialsProvider.get(any()) }
        }

        @Test
        fun `GIVEN an own operation starts while the credentials are derived WHEN route THEN signs with the owner key`() =
            runTest {
                // Arrange
                coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } coAnswers {
                    isOperationInFlight = true
                    SESSION_IDENTITY.right()
                }

                // Act
                val actual = router.route(addresses = ADDRESSES)

                // Assert
                assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Owner)
            }

        @Test
        fun `GIVEN the exchange refused the key WHEN route THEN signs with the owner key`() = runTest {
            // Arrange
            every { tradingStore.isRefused(USER_WALLET_ID, SESSION_KEY) } returns true

            // Act
            val actual = router.route(addresses = ADDRESSES)

            // Assert
            assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Owner)
            coVerify(exactly = 0) { repository.getWalletStatusByWalletId(any()) }
        }

        @Test
        fun `GIVEN the last reconciliation found the key gone WHEN route THEN signs with the owner key`() = runTest {
            // Arrange
            every { tradingStore.isMissingOnExchange(USER_WALLET_ID, SESSION_KEY) } returns true

            // Act
            val actual = router.route(addresses = ADDRESSES)

            // Assert
            assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Owner)
        }

        @Test
        fun `GIVEN the wallet cannot be read WHEN route THEN signs with the owner key`() = runTest {
            // Arrange
            coEvery { repository.getWalletStatusByWalletId(WALLET_ID) } returns
                PolymarketWalletError.Network.left()

            // Act
            val actual = router.route(addresses = ADDRESSES)

            // Assert
            assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Owner)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the BFF state WHEN route THEN signs with the session key only when it lets the key trade`(
            model: BffModel,
        ) = runTest {
            // Arrange
            coEvery { repository.getWalletStatusByWalletId(WALLET_ID) } returns model.state.right()
            coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, any()) } returns true

            // Act
            val actual = router.route(addresses = ADDRESSES)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            BffModel(
                case = "tradable record",
                state = walletState(),
                expected = PredictionOrderSigningRoute.Session(identity = SESSION_IDENTITY),
            ),
            BffModel(
                case = "record matched ignoring case",
                state = walletState(keys = listOf(sessionKey(address = SESSION_KEY.uppercase().replace("0X", "0x")))),
                expected = PredictionOrderSigningRoute.Session(identity = SESSION_IDENTITY),
            ),
            BffModel(
                case = "wallet not ready to trade",
                state = walletState(status = PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
                expected = PredictionOrderSigningRoute.Owner,
            ),
            BffModel(
                case = "no record of the key",
                state = walletState(keys = listOf(sessionKey(address = OTHER_KEY))),
                expected = PredictionOrderSigningRoute.Owner,
            ),
            BffModel(
                case = "record pending",
                state = walletState(keys = listOf(sessionKey(status = PolymarketSessionKeyStatus.PENDING))),
                expected = PredictionOrderSigningRoute.Owner,
            ),
            BffModel(
                case = "record revoked",
                state = walletState(keys = listOf(sessionKey(status = PolymarketSessionKeyStatus.REVOKED))),
                expected = PredictionOrderSigningRoute.Owner,
            ),
            BffModel(
                case = "record disabled",
                state = walletState(keys = listOf(sessionKey(isEnabled = false))),
                expected = PredictionOrderSigningRoute.Owner,
            ),
            BffModel(
                case = "record without validUntil",
                state = walletState(keys = listOf(sessionKey(validUntil = null))),
                expected = PredictionOrderSigningRoute.Owner,
            ),
            BffModel(
                case = "record without scopes",
                state = walletState(keys = listOf(sessionKey(scopes = emptyList()))),
                expected = PredictionOrderSigningRoute.Owner,
            ),
            BffModel(
                case = "record scoped to ALL",
                state = walletState(keys = listOf(sessionKey(scopes = listOf("ALL")))),
                expected = PredictionOrderSigningRoute.Owner,
            ),
            BffModel(
                case = "record scoped to CLOB and ALL",
                state = walletState(keys = listOf(sessionKey(scopes = listOf("CLOB", "ALL")))),
                expected = PredictionOrderSigningRoute.Owner,
            ),
            BffModel(
                case = "record scoped to clob in lowercase",
                state = walletState(keys = listOf(sessionKey(scopes = listOf("clob")))),
                expected = PredictionOrderSigningRoute.Session(identity = SESSION_IDENTITY),
            ),
            BffModel(
                case = "record expiring exactly in ten minutes",
                state = walletState(keys = listOf(sessionKey(validUntil = NOW + Duration.ofMinutes(10)))),
                expected = PredictionOrderSigningRoute.Owner,
            ),
            BffModel(
                case = "record valid for ten minutes and a second",
                state = walletState(
                    keys = listOf(sessionKey(validUntil = NOW + Duration.ofMinutes(10).plusSeconds(1))),
                ),
                expected = PredictionOrderSigningRoute.Session(identity = SESSION_IDENTITY),
            ),
        )

        @Test
        fun `GIVEN Polymarket has not listed the key since its authorization WHEN route THEN signs with the owner key`() =
            runTest {
                // Arrange
                coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, VALID_UNTIL) } returns false

                // Act
                val actual = router.route(addresses = ADDRESSES)

                // Assert
                assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Owner)
                coVerify(exactly = 0) { sessionCredentialsProvider.get(any()) }
            }

        @Test
        fun `GIVEN the session credentials cannot be derived WHEN route THEN signs with the owner key`() = runTest {
            // Arrange
            coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns
                PolymarketSessionCredentialsError.Auth(cause = PolymarketAuthError.Network).left()

            // Act
            val actual = router.route(addresses = ADDRESSES)

            // Assert
            assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Owner)
        }

        @Test
        fun `GIVEN the session credentials of another key WHEN route THEN signs with the owner key`() = runTest {
            // Arrange
            coEvery { sessionCredentialsProvider.get(USER_WALLET_ID) } returns
                SESSION_IDENTITY.copy(address = OTHER_KEY).right()

            // Act
            val actual = router.route(addresses = ADDRESSES)

            // Assert
            assertThat(actual).isEqualTo(PredictionOrderSigningRoute.Owner)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SessionKeySigningWindow {

        @BeforeEach
        fun arrangeTradableKey() {
            coEvery { sessionKeyStore.heldAddress(USER_WALLET_ID) } returns SESSION_KEY
            every { tradingStore.isRefused(USER_WALLET_ID, SESSION_KEY) } returns false
            every { tradingStore.isMissingOnExchange(USER_WALLET_ID, SESSION_KEY) } returns false
            coEvery { repository.getWalletStatusByWalletId(WALLET_ID) } returns walletState().right()
            coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, VALID_UNTIL) } returns true
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a session key condition WHEN sessionKeySigningWindow THEN answers as route without side effects`(
            model: PeekModel,
        ) = runTest {
            // Arrange
            model.arrange()

            // Act
            val actual = router.sessionKeySigningWindow(userWalletId = USER_WALLET_ID)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
            coVerify(exactly = 0) { sessionCredentialsProvider.get(any()) }
            coVerify(exactly = 0) { tradingStore.markRefused(any(), any()) }
            verify(exactly = 0) { tradingStore.setReconciliation(any(), any()) }
        }

        private fun provideTestModels() = listOf(
            PeekModel(case = "every condition holds", expected = Duration.between(NOW, VALID_UNTIL - SIGNING_MARGIN)),
            PeekModel(case = "a second is left before the margin", expected = Duration.ofSeconds(1)) {
                arrangeKeyValidUntil(validUntil = NOW + SIGNING_MARGIN + Duration.ofSeconds(1))
            },
            PeekModel(case = "the key reached the margin", expected = null) {
                arrangeKeyValidUntil(validUntil = NOW + SIGNING_MARGIN)
            },
            PeekModel(case = "no session key on the device", expected = null) {
                coEvery { sessionKeyStore.heldAddress(USER_WALLET_ID) } returns null
            },
            PeekModel(case = "the exchange refused the key", expected = null) {
                every { tradingStore.isRefused(USER_WALLET_ID, SESSION_KEY) } returns true
            },
            PeekModel(case = "an own session key operation is in progress", expected = null) {
                isOperationInFlight = true
            },
            PeekModel(case = "an own operation starts while the wallet is read", expected = null) {
                coEvery { repository.getWalletStatusByWalletId(WALLET_ID) } coAnswers {
                    isOperationInFlight = true
                    walletState().right()
                }
            },
            PeekModel(case = "the key is gone from Polymarket", expected = null) {
                every { tradingStore.isMissingOnExchange(USER_WALLET_ID, SESSION_KEY) } returns true
            },
            PeekModel(case = "the wallet cannot be read", expected = null) {
                coEvery { repository.getWalletStatusByWalletId(WALLET_ID) } returns
                    PolymarketWalletError.Network.left()
            },
            PeekModel(case = "the BFF does not let the key trade", expected = null) {
                coEvery { repository.getWalletStatusByWalletId(WALLET_ID) } returns
                    walletState(keys = listOf(sessionKey(status = PolymarketSessionKeyStatus.REVOKED))).right()
            },
            PeekModel(case = "Polymarket has not listed the key", expected = null) {
                coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, VALID_UNTIL) } returns false
            },
        )

        private fun arrangeKeyValidUntil(validUntil: Instant) {
            coEvery { repository.getWalletStatusByWalletId(WALLET_ID) } returns
                walletState(keys = listOf(sessionKey(validUntil = validUntil))).right()
            coEvery { tradingStore.isReadyOnExchange(USER_WALLET_ID, SESSION_KEY, validUntil) } returns true
        }
    }

    @Nested
    inner class IsOperationInFlight {

        @Test
        fun `GIVEN an own operation runs WHEN isOperationInFlight THEN it is in flight`() = runTest {
            // Arrange
            isOperationInFlight = true

            // Act
            val actual = router.isOperationInFlight(userWalletId = USER_WALLET_ID, sessionKeyAddress = SESSION_KEY)

            // Assert
            assertThat(actual).isTrue()
        }

        @Test
        fun `GIVEN no own operation runs WHEN isOperationInFlight THEN nothing is in flight`() = runTest {
            // Act
            val actual = router.isOperationInFlight(userWalletId = USER_WALLET_ID, sessionKeyAddress = SESSION_KEY)

            // Assert
            assertThat(actual).isFalse()
        }
    }

    @Nested
    inner class ReportRefused {

        @Test
        fun `GIVEN a refusal WHEN reportRefused THEN marks the key refused without reading the wallet`() = runTest {
            // Act
            router.reportRefused(addresses = ADDRESSES, identity = SESSION_IDENTITY, error = UNAUTHORIZED)

            // Assert
            coVerify(exactly = 1) { tradingStore.markRefused(USER_WALLET_ID, SESSION_KEY) }
            coVerify(exactly = 0) { repository.getWalletStatusByWalletId(any()) }
        }

        @Test
        fun `GIVEN a local signing failure WHEN reportSigningFailed THEN marks the key refused`() = runTest {
            // Arrange
            val failure = PredictionOrderFailure.Signing(
                error = PolymarketSigningError.SessionKey(error = PolymarketSessionKeyError.KeyMissing),
            )

            // Act
            router.reportSigningFailed(addresses = ADDRESSES, identity = SESSION_IDENTITY, failure = failure)

            // Assert
            coVerify(exactly = 1) { tradingStore.markRefused(USER_WALLET_ID, SESSION_KEY) }
            coVerify(exactly = 0) { repository.getWalletStatusByWalletId(any()) }
        }
    }

    data class BffModel(
        val case: String,
        val state: PolymarketWalletState,
        val expected: PredictionOrderSigningRoute,
    )

    class PeekModel(
        private val case: String,
        val expected: Duration?,
        val arrange: suspend () -> Unit = {},
    ) {
        override fun toString(): String = case
    }

    private companion object {
        const val WALLET_ID = "011"
        const val SESSION_KEY = "0x5e55000000000000000000000000000000000001"
        const val OTHER_KEY = "0x01d0000000000000000000000000000000000009"
        const val OWNER = "0x00000000000000000000000000000000000000aa"
        const val DEPOSIT_WALLET = "0x00000000000000000000000000000000000000bb"
        const val DEVICE_ID = "device"

        val USER_WALLET_ID = UserWalletId(WALLET_ID)
        val ADDRESSES = PolymarketAddresses(
            ownerAddress = OWNER,
            depositWalletAddress = DEPOSIT_WALLET,
            userWalletId = USER_WALLET_ID,
        )
        val NOW: Instant = Instant.ofEpochSecond(1_790_000_000)
        val VALID_UNTIL: Instant = NOW + Duration.ofDays(30)
        val SIGNING_MARGIN: Duration = Duration.ofMinutes(10)
        val SESSION_IDENTITY = PolymarketClobIdentity.Session(
            address = SESSION_KEY,
            credentials = PolymarketApiCredentials(apiKey = "session", secret = "c2VjcmV0", passphrase = "pass"),
        )
        val UNAUTHORIZED = PredictionPlaceOrderError.Unauthorized(detail = "Unauthorized/Invalid api key")

        fun sessionKey(
            address: String = SESSION_KEY,
            status: PolymarketSessionKeyStatus = PolymarketSessionKeyStatus.ACTIVE,
            isEnabled: Boolean = true,
            validUntil: Instant? = VALID_UNTIL,
            authorizedAt: Instant? = NOW - Duration.ofDays(1),
            scopes: List<String> = listOf("CLOB"),
        ) = PolymarketSessionKey(
            address = address,
            deviceId = DEVICE_ID,
            deviceName = "Pixel 9",
            isEnabled = isEnabled,
            status = status,
            scopes = scopes,
            validUntil = validUntil,
            renewAfter = validUntil?.minus(Duration.ofDays(3)),
            authorizedAt = authorizedAt,
            createdAt = NOW - Duration.ofDays(2),
        )

        fun walletState(
            status: PolymarketWalletStatus = PolymarketWalletStatus.READY_TO_TRADE,
            keys: List<PolymarketSessionKey> = listOf(sessionKey()),
        ) = PolymarketWalletState(depositWalletAddress = DEPOSIT_WALLET, status = status, sessionKeys = keys)
    }
}