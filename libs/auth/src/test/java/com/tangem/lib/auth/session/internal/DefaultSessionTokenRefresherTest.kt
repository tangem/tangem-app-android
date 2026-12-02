package com.tangem.lib.auth.session.internal

import arrow.core.None
import arrow.core.Some
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.lib.auth.api.AuthApi
import com.tangem.lib.auth.api.models.request.AuthApiRequest
import com.tangem.lib.auth.api.models.request.RefreshApiRequest
import com.tangem.lib.auth.api.models.response.NonceApiResponse
import com.tangem.lib.auth.api.models.response.TokenApiResponse
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.lib.auth.attestation.AttestationProvider
import com.tangem.lib.auth.devicekey.DeviceKeyManager
import com.tangem.lib.auth.nonce.AuthNonceDecryptor
import com.tangem.lib.auth.session.DeviceRegistrar
import com.tangem.lib.auth.session.SessionRefreshError
import com.tangem.lib.auth.session.SessionTokens
import com.tangem.lib.auth.session.SessionTokensStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import com.tangem.utils.info.AppInfoProvider
import dagger.Lazy
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DefaultSessionTokenRefresherTest {

    private val authApi: AuthApi = mockk()
    private val store: SessionTokensStore = mockk(relaxUnitFun = true)
    private val deviceKeyManager: DeviceKeyManager = mockk()
    private val nonceDecryptor: AuthNonceDecryptor = mockk()
    private val appInfoProvider: AppInfoProvider = mockk(relaxed = true)
    private val signedRequestPayload = SignedRequestPayload(appInfoProvider)
    private val attestationProvider: AttestationProvider = mockk()
    private val deviceRegistrar: DeviceRegistrar = mockk()
    private val errorConverter = AuthErrorConverter()
    private val dispatchers = TestingCoroutineDispatcherProvider()
    private val fixedClock = object : Clock {
        override fun now(): Instant = Instant.fromEpochSeconds(1_700_000_000)
    }

    private lateinit var refresher: DefaultSessionTokenRefresher

    @BeforeEach
    fun setup() {
        clearMocks(authApi, store, deviceKeyManager, nonceDecryptor, attestationProvider, deviceRegistrar)
        // the store answers with the set that ends up in effect
        coEvery { store.save(any()) } answers { firstArg() }
        mockkStatic(android.util.Base64::class)
        every { android.util.Base64.encodeToString(any(), any()) } answers {
            java.util.Base64.getEncoder().encodeToString(firstArg())
        }
        coEvery { attestationProvider.getAttestationToken(any()) } returns null
        coEvery { deviceKeyManager.hasPendingMigration() } returns false
        refresher = DefaultSessionTokenRefresher(
            authApi = authApi,
            store = store,
            deviceKeyManager = deviceKeyManager,
            nonceDecryptor = nonceDecryptor,
            signedRequestPayload = signedRequestPayload,
            attestationProvider = attestationProvider,
            errorConverter = errorConverter,
            nonceRequestTracker = { _, request -> request() },
            deviceRegistrar = Lazy { deviceRegistrar },
            clock = fixedClock,
            dispatchers = dispatchers,
        )
    }

    @AfterEach
    fun teardown() = unmockkAll()

    @Test
    fun `refresh hits refresh endpoint when refresh token valid`() = runTest {
        val stored = SessionTokens(
            accessToken = "old-access",
            accessTokenExpiresAt = fixedClock.now().plus(60),
            refreshToken = "rt-1",
            refreshTokenExpiresAt = fixedClock.now().plus(3600),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(stored)
        coEvery { authApi.refresh(RefreshApiRequest("rt-1")) } returns ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "new-access",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "rt-2",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = listOf("w1", "w2"),
            ),
        )

        val result = refresher.refresh()

        assertThat(result.isRight()).isTrue()
        val tokens = result.getOrNull()!!
        assertThat(tokens.accessToken).isEqualTo("new-access")
        assertThat(tokens.refreshToken).isEqualTo("rt-2")
        assertThat(tokens.walletIds).containsExactly("w1", "w2")
        coVerify { store.save(tokens) }
        coVerify(exactly = 0) { authApi.authenticate(any()) }
    }

    @Test
    fun `refresh returns the tokens the store kept, not the ones it was given`() = runTest {
        val stored = SessionTokens(
            accessToken = "old-access",
            accessTokenExpiresAt = fixedClock.now().plus(60),
            refreshToken = "rt-1",
            refreshTokenExpiresAt = fixedClock.now().plus(3600),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(stored)
        coEvery { authApi.refresh(RefreshApiRequest("rt-1")) } returns ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "lost-the-race",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "rt-2",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = listOf("w1"),
            ),
        )
        // another rotation won; the store keeps its own set and reports it back
        val winner = stored.copy(accessToken = "won-the-race", refreshToken = "rt-3")
        coEvery { store.save(any()) } returns winner

        val result = refresher.refresh()

        // the authenticator retries the original request with this, so a superseded token here 401s again
        assertThat(result.getOrNull()).isEqualTo(winner)
    }

    @Test
    fun `refresh falls back to authenticate when refresh returns 401`() = runTest {
        val stored = SessionTokens(
            accessToken = "old-access",
            accessTokenExpiresAt = fixedClock.now().plus(60),
            refreshToken = "rt-1",
            refreshTokenExpiresAt = fixedClock.now().plus(3600),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(stored)
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.refresh(any()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.UNAUTHORIZED,
                message = "revoked",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>
        stubAuthenticateHappyPath()

        val result = refresher.refresh()

        assertThat(result.isRight()).isTrue()
        assertThat(result.getOrNull()?.accessToken).isEqualTo("post-auth-access")
        coVerify { authApi.refresh(any()) }
        coVerify { authApi.requestAuthNonce(any()) }
        coVerify { authApi.authenticate(any()) }
    }

    @Test
    fun `refresh returns DeviceBlocked when refresh returns 403 — does not call authenticate`() = runTest {
        val stored = SessionTokens(
            accessToken = "old-access",
            accessTokenExpiresAt = fixedClock.now().plus(60),
            refreshToken = "rt-1",
            refreshTokenExpiresAt = fixedClock.now().plus(3600),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(stored)
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.refresh(any()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.FORBIDDEN,
                message = "RED tier",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>

        val result = refresher.refresh()

        // 403 means device is server-side blocked; /authenticate would also fail with 403.
        // Don't fall through.
        assertThat(result.leftOrNull()).isEqualTo(SessionRefreshError.DeviceBlocked)
        coVerify(exactly = 0) { authApi.requestAuthNonce(any()) }
        coVerify(exactly = 0) { authApi.authenticate(any()) }
    }

    @Test
    fun `refresh clears store when authenticate returns 403`() = runTest {
        coEvery { store.get() } returns None

        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        coEvery { authApi.requestAuthNonce(any()) } returns ApiResponse.Success(
            data = NonceApiResponse(cipheredNonce = "abc", expiresAt = "2024-01-01T00:00:00Z"),
        )
        coEvery { nonceDecryptor.decryptNonce("abc") } returns "nonce-decrypted"
        coEvery { deviceKeyManager.signDer(any()) } returns ByteArray(64)
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.authenticate(any<AuthApiRequest>()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.FORBIDDEN,
                message = "RED",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>

        val result = refresher.refresh()

        assertThat(result.isLeft()).isTrue()
        assertThat(result.leftOrNull()).isEqualTo(SessionRefreshError.SessionRevoked)
        coVerify { store.clear() }
    }

    @Test
    fun `refresh returns DeviceKeyUnavailable when authenticate fallback has no key`() = runTest {
        coEvery { store.get() } returns None
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns None

        val result = refresher.refresh()

        assertThat(result.leftOrNull()).isEqualTo(SessionRefreshError.DeviceKeyUnavailable)
        coVerify(exactly = 0) { authApi.requestAuthNonce(any()) }
    }

    @Test
    fun `concurrent callers share a single refresh round-trip — both get same result`() = runTest {
        val stored = SessionTokens(
            accessToken = "old-access",
            accessTokenExpiresAt = fixedClock.now().plus(60),
            refreshToken = "rt-1",
            refreshTokenExpiresAt = fixedClock.now().plus(3600),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(stored)

        // Gate the network call so both callers reach the single-flight check before the owner
        // completes the in-flight Deferred.
        val networkGate = CompletableDeferred<Unit>()
        coEvery { authApi.refresh(RefreshApiRequest("rt-1")) } coAnswers {
            networkGate.await()
            ApiResponse.Success(
                data = TokenApiResponse(
                    accessToken = "new-access",
                    accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                    refreshToken = "rt-2",
                    refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                    walletIds = listOf("w1"),
                ),
            )
        }

        val a = async(start = CoroutineStart.UNDISPATCHED) { refresher.refresh() }
        val b = async(start = CoroutineStart.UNDISPATCHED) { refresher.refresh() }

        networkGate.complete(Unit)

        val resultA = a.await()
        val resultB = b.await()

        assertThat(resultA).isEqualTo(resultB)
        assertThat(resultA.getOrNull()?.accessToken).isEqualTo("new-access")
        coVerify(exactly = 1) { authApi.refresh(any()) }
    }

    @Test
    fun `concurrent callers share a transient failure — only one network call is made`() = runTest {
        val stored = SessionTokens(
            accessToken = "old-access",
            accessTokenExpiresAt = fixedClock.now().plus(60),
            refreshToken = "rt-1",
            refreshTokenExpiresAt = fixedClock.now().plus(3600),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(stored)

        val networkGate = CompletableDeferred<Unit>()
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.refresh(any()) } coAnswers {
            networkGate.await()
            ApiResponse.Error(
                cause = ApiResponseError.HttpException(
                    code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR,
                    message = "boom",
                    errorBody = null,
                ),
            ) as ApiResponse<TokenApiResponse>
        }

        val a = async(start = CoroutineStart.UNDISPATCHED) { refresher.refresh() }
        val b = async(start = CoroutineStart.UNDISPATCHED) { refresher.refresh() }

        networkGate.complete(Unit)

        val resultA = a.await()
        val resultB = b.await()

        // Both waiters receive the same transient failure; the failing network call wasn't repeated
        // — protects against amplifying outages or replaying a possibly-consumed refresh token.
        assertThat(resultA).isEqualTo(resultB)
        assertThat(resultA.leftOrNull()).isInstanceOf(SessionRefreshError.Api::class.java)
        coVerify(exactly = 1) { authApi.refresh(any()) }
    }

    @Test
    fun `concurrent waiters receive the same exception when the owner's refresh throws`() = runTest {
        val stored = SessionTokens(
            accessToken = "old-access",
            accessTokenExpiresAt = fixedClock.now().plus(60),
            refreshToken = "rt-1",
            refreshTokenExpiresAt = fixedClock.now().plus(3600),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(stored)

        val networkGate = CompletableDeferred<Unit>()
        coEvery { authApi.refresh(any()) } coAnswers {
            networkGate.await()
            throw IllegalStateException("boom")
        }

        val a = async(start = CoroutineStart.UNDISPATCHED) { runCatching { refresher.refresh() } }
        val b = async(start = CoroutineStart.UNDISPATCHED) { runCatching { refresher.refresh() } }

        networkGate.complete(Unit)

        val resultA = a.await()
        val resultB = b.await()

        // Both the owner and the waiter receive the same `IllegalStateException` — proves waiters
        // can't suspend forever when the owner throws (deferred is completed exceptionally).
        assertThat(resultA.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        assertThat(resultB.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        coVerify(exactly = 1) { authApi.refresh(any()) }

        // The inFlight slot must be cleared so the next call can start a fresh attempt.
        coEvery { authApi.refresh(any()) } returns ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "after-recovery",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "rt-2",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = listOf("w1"),
            ),
        )
        val recovered = refresher.refresh()
        assertThat(recovered.getOrNull()?.accessToken).isEqualTo("after-recovery")
    }

    @Test
    fun `refresh skips refresh endpoint when refresh token expired`() = runTest {
        val stored = SessionTokens(
            accessToken = "old-access",
            accessTokenExpiresAt = fixedClock.now().minus(60),
            refreshToken = "rt-1",
            refreshTokenExpiresAt = fixedClock.now().minus(1),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(stored)
        stubAuthenticateHappyPath()

        val result = refresher.refresh()

        assertThat(result.isRight()).isTrue()
        coVerify(exactly = 0) { authApi.refresh(any()) }
        coVerify { authApi.authenticate(any()) }
    }

    @Test
    fun `authenticate attaches attestation token from provider to the signed payload`() = runTest {
        val stored = SessionTokens(
            accessToken = "old-access",
            accessTokenExpiresAt = fixedClock.now().minus(60),
            refreshToken = "rt-1",
            refreshTokenExpiresAt = fixedClock.now().minus(1),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(stored)
        stubAuthenticateHappyPath()
        coEvery { attestationProvider.getAttestationToken("nonce-decrypted") } returns "attest-token"
        val slot = slot<AuthApiRequest>()
        coEvery { authApi.authenticate(capture(slot)) } returns ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "post-auth-access",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "post-auth-rt",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = listOf("w1"),
            ),
        )

        val result = refresher.refresh()

        assertThat(result.isRight()).isTrue()
        assertThat(slot.captured.payload.attestationToken).isEqualTo("attest-token")
        coVerify { attestationProvider.getAttestationToken("nonce-decrypted") }
    }

    @Test
    fun `authenticate device-not-found re-registers the device and returns the fresh session`() = runTest {
        // Arrange — no stored tokens, so refresh goes straight to /authenticate, which 404s "Device not found".
        val reregistered = SessionTokens(
            accessToken = "reregistered-access",
            accessTokenExpiresAt = fixedClock.now().plus(60),
            refreshToken = "reregistered-rt",
            refreshTokenExpiresAt = fixedClock.now().plus(3600),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returnsMany listOf(None, Some(reregistered))
        stubAuthenticateHappyPath()
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.authenticate(any<AuthApiRequest>()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.NOT_FOUND,
                message = "not found",
                errorBody = """{"detail":"Device not found","status":404,"title":"Not Found","instance":"/authenticate"}""",
            ),
        ) as ApiResponse<TokenApiResponse>
        coEvery { deviceRegistrar.reregister() } returns Unit.right()

        // Act
        val result = refresher.refresh()

        // Assert — re-registration ran and its freshly persisted session satisfies the refresh.
        assertThat(result.getOrNull()).isEqualTo(reregistered)
        coVerify(exactly = 1) { deviceRegistrar.reregister() }
    }

    @Test
    fun `GIVEN key migration pending WHEN device not found THEN switches to the new key`() = runTest {
        // Arrange
        coEvery { store.get() } returns None
        stubAuthenticateHappyPath()
        coEvery { authApi.authenticate(any<AuthApiRequest>()) } returnsMany listOf(
            deviceNotFoundResponse(),
            ApiResponse.Success(
                data = TokenApiResponse(
                    accessToken = "migrated-access",
                    accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                    refreshToken = "migrated-rt",
                    refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                    walletIds = listOf("w1"),
                ),
            ),
        )
        coEvery { deviceKeyManager.hasPendingMigration() } returns true
        coEvery { deviceKeyManager.completeMigration() } returns Unit

        // Act
        val result = refresher.refresh()

        // Assert
        assertThat(result.getOrNull()?.accessToken).isEqualTo("migrated-access")
        coVerifyOrder {
            deviceKeyManager.completeMigration()
            authApi.authenticate(any<AuthApiRequest>())
        }
        coVerify(exactly = 2) { authApi.authenticate(any<AuthApiRequest>()) }
        coVerify(exactly = 0) { deviceRegistrar.reregister() }
    }

    @Test
    fun `GIVEN key migration pending WHEN switching to the new key fails THEN neither re-registers nor retries`() =
        runTest {
            // Arrange
            coEvery { store.get() } returns None
            stubAuthenticateHappyPath()
            coEvery { authApi.authenticate(any<AuthApiRequest>()) } returns deviceNotFoundResponse()
            coEvery { deviceKeyManager.hasPendingMigration() } returns true
            coEvery { deviceKeyManager.completeMigration() } throws IllegalStateException("Keystore offline")

            // Act
            val result = refresher.refresh()

            // Assert
            assertThat(result.leftOrNull()).isInstanceOf(SessionRefreshError.Api::class.java)
            coVerify(exactly = 1) { authApi.authenticate(any<AuthApiRequest>()) }
            coVerify(exactly = 0) { deviceRegistrar.reregister() }
        }

    @Test
    fun `authenticate 404 for a non-device reason does not re-register`() = runTest {
        coEvery { store.get() } returns None
        stubAuthenticateHappyPath()
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.authenticate(any<AuthApiRequest>()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.NOT_FOUND,
                message = "not found",
                errorBody = """{"detail":"Nonce not found","status":404,"title":"Not Found","instance":"/authenticate"}""",
            ),
        ) as ApiResponse<TokenApiResponse>

        val result = refresher.refresh()

        assertThat(result.leftOrNull()).isInstanceOf(SessionRefreshError.Api::class.java)
        coVerify(exactly = 0) { deviceRegistrar.reregister() }
    }

    @Test
    fun `ensureSession joins an in-flight refresh instead of returning the still-valid cached token`() = runTest {
        // The cached token is still locally valid, but a refresh (e.g. triggered by a server-side 401)
        // is already in flight. ensureSession must join it, not hand back the about-to-be-rejected token.
        val stored = SessionTokens(
            accessToken = "old-access",
            accessTokenExpiresAt = fixedClock.now().plus(60),
            refreshToken = "rt-1",
            refreshTokenExpiresAt = fixedClock.now().plus(3600),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(stored)

        val networkGate = CompletableDeferred<Unit>()
        coEvery { authApi.refresh(RefreshApiRequest("rt-1")) } coAnswers {
            networkGate.await()
            ApiResponse.Success(
                data = TokenApiResponse(
                    accessToken = "new-access",
                    accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                    refreshToken = "rt-2",
                    refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                    walletIds = listOf("w1"),
                ),
            )
        }

        // Owner starts the refresh and suspends on the gate; the concurrent ensureSession joins it.
        val owner = async(start = CoroutineStart.UNDISPATCHED) { refresher.refresh() }
        val ensured = async(start = CoroutineStart.UNDISPATCHED) { refresher.ensureSession() }

        networkGate.complete(Unit)

        val ownerResult = owner.await()
        val ensuredResult = ensured.await()

        assertThat(ensuredResult.getOrNull()?.accessToken).isEqualTo("new-access")
        assertThat(ensuredResult).isEqualTo(ownerResult)
        coVerify(exactly = 1) { authApi.refresh(any()) }
    }

    @Test
    fun `ensureSession returns the stored session without refreshing when one exists`() = runTest {
        val stored = SessionTokens(
            accessToken = "stored-access",
            accessTokenExpiresAt = fixedClock.now().plus(60),
            refreshToken = "stored-rt",
            refreshTokenExpiresAt = fixedClock.now().plus(3600),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(stored)

        val result = refresher.ensureSession()

        assertThat(result.getOrNull()).isEqualTo(stored)
        coVerify(exactly = 0) { authApi.refresh(any()) }
        coVerify(exactly = 0) { authApi.authenticate(any<AuthApiRequest>()) }
    }

    @Test
    fun `ensureSession authenticates when no session is stored`() = runTest {
        coEvery { store.get() } returns None
        stubAuthenticateHappyPath()

        val result = refresher.ensureSession()

        assertThat(result.getOrNull()?.accessToken).isEqualTo("post-auth-access")
        coVerify(exactly = 1) { authApi.authenticate(any<AuthApiRequest>()) }
    }

    @Test
    fun `ensureSession refreshes when the stored access token has expired`() = runTest {
        val expired = SessionTokens(
            accessToken = "old-access",
            accessTokenExpiresAt = Instant.fromEpochSeconds(1_699_999_000), // before fixedClock.now()
            refreshToken = "rt-1",
            refreshTokenExpiresAt = fixedClock.now().plus(3600),
            walletIds = listOf("w1"),
        )
        coEvery { store.get() } returns Some(expired)
        coEvery { authApi.refresh(RefreshApiRequest("rt-1")) } returns ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "new-access",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "rt-2",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = listOf("w1"),
            ),
        )

        val result = refresher.ensureSession()

        // Stale access token must not be returned as-is — refresh rotates it via the refresh token.
        assertThat(result.getOrNull()?.accessToken).isEqualTo("new-access")
        coVerify(exactly = 1) { authApi.refresh(any()) }
    }

    private fun stubAuthenticateHappyPath() {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        coEvery { authApi.requestAuthNonce(any()) } returns ApiResponse.Success(
            data = NonceApiResponse(cipheredNonce = "abc", expiresAt = "2024-01-01T00:00:00Z"),
        )
        coEvery { nonceDecryptor.decryptNonce("abc") } returns "nonce-decrypted"
        coEvery { deviceKeyManager.signDer(any()) } returns ByteArray(64)
        coEvery { authApi.authenticate(any<AuthApiRequest>()) } returns ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "post-auth-access",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "post-auth-rt",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = listOf("w1"),
            ),
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun deviceNotFoundResponse(): ApiResponse<TokenApiResponse> = ApiResponse.Error(
        cause = ApiResponseError.HttpException(
            code = ApiResponseError.HttpException.Code.NOT_FOUND,
            message = "not found",
            errorBody = """{"detail":"Device not found","status":404,"title":"Not Found","instance":"/authenticate"}""",
        ),
    ) as ApiResponse<TokenApiResponse>

    private fun Instant.plus(seconds: Long): Instant = Instant.fromEpochSeconds(epochSeconds + seconds)
    private fun Instant.minus(seconds: Long): Instant = Instant.fromEpochSeconds(epochSeconds - seconds)
}