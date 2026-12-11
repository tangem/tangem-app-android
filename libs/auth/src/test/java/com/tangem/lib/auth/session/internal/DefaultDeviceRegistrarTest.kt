package com.tangem.lib.auth.session.internal

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import arrow.core.None
import arrow.core.Some
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.lib.auth.api.models.request.NonceApiRequest
import com.tangem.test.core.ProvideTestModels
import io.mockk.coVerifyOrder
import org.junit.jupiter.api.Nested
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import com.tangem.lib.auth.api.AuthApi
import com.tangem.lib.auth.api.models.request.RegisterApiRequest
import com.tangem.lib.auth.api.models.response.NonceApiResponse
import com.tangem.lib.auth.api.models.response.TokenApiResponse
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.lib.auth.session.AuthError
import com.tangem.lib.auth.session.AuthPreferenceKeys
import com.tangem.lib.auth.attestation.AttestationProvider
import com.tangem.lib.auth.devicekey.DeviceKeyManager
import com.tangem.lib.auth.nonce.AuthNonceDecryptor
import com.tangem.lib.auth.session.DeviceRegistrationError
import com.tangem.lib.auth.session.SessionTokenRefresher
import com.tangem.lib.auth.session.SessionTokens
import com.tangem.lib.auth.session.SessionTokensStore
import com.tangem.lib.auth.session.WalletRegistrar
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import com.tangem.utils.info.AppInfoProvider
import dagger.Lazy
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DefaultDeviceRegistrarTest {

    private val authApi: AuthApi = mockk()
    private val store: SessionTokensStore = mockk(relaxUnitFun = true)
    private val deviceKeyManager: DeviceKeyManager = mockk()
    private val nonceDecryptor: AuthNonceDecryptor = mockk()
    private val appInfoProvider: AppInfoProvider = mockk(relaxed = true)
    private val signedRequestPayload = SignedRequestPayload(appInfoProvider)
    private val attestationProvider: AttestationProvider = mockk()
    private val sessionTokenRefresher: SessionTokenRefresher = mockk()
    private val walletRegistrar: WalletRegistrar = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val errorConverter = AuthErrorConverter()
    private val dispatchers = TestingCoroutineDispatcherProvider()

    private val preferencesDataStore = InMemoryPreferencesDataStore()
    private val appPreferencesStore = createAppPreferencesStore(
        moshi = Moshi.Builder().build(),
        dispatchers = dispatchers,
        preferencesDataStore = preferencesDataStore,
    )

    private lateinit var registrar: DefaultDeviceRegistrar

    @BeforeEach
    fun setup() {
        clearMocks(
            authApi, store, deviceKeyManager, nonceDecryptor, attestationProvider, sessionTokenRefresher,
            walletRegistrar, analyticsEventHandler, appInfoProvider,
        )
        // the store answers with the set that ends up in effect
        coEvery { store.save(any()) } answers { firstArg() }
        preferencesDataStore.reset()
        mockkStatic(android.util.Base64::class)
        every { android.util.Base64.encodeToString(any(), any()) } answers {
            java.util.Base64.getEncoder().encodeToString(firstArg())
        }
        coEvery { attestationProvider.getAttestationToken(any()) } returns null
        // register() ensures a session on every successful outcome; the no-op-when-present logic lives
        // in the refresher and is covered by DefaultSessionTokenRefresherTest.
        coEvery { sessionTokenRefresher.ensureSession() } returns sessionTokens().right()
        registrar = DefaultDeviceRegistrar(
            authApi = authApi,
            store = store,
            deviceKeyManager = deviceKeyManager,
            nonceDecryptor = nonceDecryptor,
            signedRequestPayload = signedRequestPayload,
            attestationProvider = attestationProvider,
            errorConverter = errorConverter,
            appPreferencesStore = appPreferencesStore,
            nonceRequestTracker = { _, request -> request() },
            sessionTokenRefresher = Lazy { sessionTokenRefresher },
            walletRegistrar = walletRegistrar,
            analyticsEventHandler = analyticsEventHandler,
            dispatchers = dispatchers,
        )
    }

    private fun sessionTokens() = SessionTokens(
        accessToken = "access",
        accessTokenExpiresAt = Instant.DISTANT_FUTURE,
        refreshToken = "refresh",
        refreshTokenExpiresAt = Instant.DISTANT_FUTURE,
        walletIds = emptyList(),
    )

    @AfterEach
    fun teardown() = unmockkAll()

    @Test
    fun `register posts nonce + register and persists tokens and flag on success`() = runTest {
        stubHappyPath()

        val result = registrar.register()

        assertThat(result.isRight()).isTrue()
        coVerify { authApi.requestDeviceNonce(any()) }
        coVerify { authApi.registerDevice(any<RegisterApiRequest>()) }
        coVerify { store.save(any()) }
        coVerify { sessionTokenRefresher.ensureSession() }
        assertThat(preferencesDataStore.current()[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY]).isTrue()
    }

    @Test
    fun `register short-circuits the register call when the flag is set but still ensures a session`() = runTest {
        preferencesDataStore.edit { it[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY] = true }

        val result = registrar.register()

        // No /register (flag short-circuits), but a session is ensured unconditionally — this recovers
        // a device left registered-but-sessionless by a prior 409.
        assertThat(result.isRight()).isTrue()
        coVerify(exactly = 0) { authApi.requestDeviceNonce(any()) }
        coVerify(exactly = 0) { authApi.registerDevice(any<RegisterApiRequest>()) }
        coVerify(exactly = 0) { store.save(any()) }
        coVerify(exactly = 1) { sessionTokenRefresher.ensureSession() }
    }

    @Test
    fun `register ensures a session after a 409 that issues no tokens`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        coEvery { authApi.requestDeviceNonce(any()) } returns ApiResponse.Success(
            data = NonceApiResponse(cipheredNonce = "abc", expiresAt = "2024-01-01T00:00:00Z"),
        )
        coEvery { nonceDecryptor.decryptNonce("abc") } returns "decrypted"
        coEvery { deviceKeyManager.signDer(any()) } returns ByteArray(64)
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.registerDevice(any<RegisterApiRequest>()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.CONFLICT,
                message = "device already registered",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>

        val result = registrar.register()

        // 409 marks the device registered, then a session is ensured (no tokens came back in the 409).
        assertThat(result.isRight()).isTrue()
        assertThat(preferencesDataStore.current()[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY]).isTrue()
        coVerify(exactly = 1) { sessionTokenRefresher.ensureSession() }
    }

    @Test
    fun `register does not ensure a session when registration fails`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns None

        val result = registrar.register()

        assertThat(result.leftOrNull()).isEqualTo(DeviceRegistrationError.DeviceKeyUnavailable)
        coVerify(exactly = 0) { sessionTokenRefresher.ensureSession() }
    }

    @Test
    fun `register returns DeviceKeyUnavailable when keystore has no key`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns None

        val result = registrar.register()

        assertThat(result.leftOrNull()).isEqualTo(DeviceRegistrationError.DeviceKeyUnavailable)
        coVerify(exactly = 0) { authApi.requestDeviceNonce(any()) }
        coVerify(exactly = 0) { authApi.registerDevice(any<RegisterApiRequest>()) }
        assertThat(preferencesDataStore.current()[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY]).isNull()
    }

    @Test
    fun `register surfaces nonce-endpoint API error`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.requestDeviceNonce(any()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.TOO_MANY_REQUESTS,
                message = "rate-limited",
                errorBody = null,
            ),
        ) as ApiResponse<NonceApiResponse>

        val result = registrar.register()

        assertThat(result.leftOrNull()).isInstanceOf(DeviceRegistrationError.Api::class.java)
        coVerify(exactly = 0) { authApi.registerDevice(any<RegisterApiRequest>()) }
        assertThat(preferencesDataStore.current()[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY]).isNull()
    }

    @Test
    fun `register returns NonceDecryptionFailed when decryptor throws`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        coEvery { authApi.requestDeviceNonce(any()) } returns ApiResponse.Success(
            data = NonceApiResponse(cipheredNonce = "abc", expiresAt = "2024-01-01T00:00:00Z"),
        )
        coEvery { nonceDecryptor.decryptNonce("abc") } throws IllegalStateException("OAEP failed")

        val result = registrar.register()

        assertThat(result.leftOrNull()).isInstanceOf(DeviceRegistrationError.NonceDecryptionFailed::class.java)
        coVerify(exactly = 0) { authApi.registerDevice(any<RegisterApiRequest>()) }
    }

    @Test
    fun `register returns SigningFailed when signing throws`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        coEvery { authApi.requestDeviceNonce(any()) } returns ApiResponse.Success(
            data = NonceApiResponse(cipheredNonce = "abc", expiresAt = "2024-01-01T00:00:00Z"),
        )
        coEvery { nonceDecryptor.decryptNonce("abc") } returns "decrypted"
        coEvery { deviceKeyManager.signDer(any()) } throws IllegalStateException("Keystore offline")

        val result = registrar.register()

        assertThat(result.leftOrNull()).isInstanceOf(DeviceRegistrationError.SigningFailed::class.java)
        coVerify(exactly = 0) { authApi.registerDevice(any<RegisterApiRequest>()) }
    }

    @Test
    fun `register surfaces register-endpoint API error and does not touch tokens or flag`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        coEvery { authApi.requestDeviceNonce(any()) } returns ApiResponse.Success(
            data = NonceApiResponse(cipheredNonce = "abc", expiresAt = "2024-01-01T00:00:00Z"),
        )
        coEvery { nonceDecryptor.decryptNonce("abc") } returns "decrypted"
        coEvery { deviceKeyManager.signDer(any()) } returns ByteArray(64)
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.registerDevice(any<RegisterApiRequest>()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.FORBIDDEN,
                message = "already registered",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>

        val result = registrar.register()

        assertThat(result.leftOrNull()).isInstanceOf(DeviceRegistrationError.Api::class.java)
        coVerify(exactly = 0) { store.save(any()) }
        assertThat(preferencesDataStore.current()[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY]).isNull()
    }

    @Test
    fun `register treats 409 Conflict as success, sets flag without persisting tokens`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        coEvery { authApi.requestDeviceNonce(any()) } returns ApiResponse.Success(
            data = NonceApiResponse(cipheredNonce = "abc", expiresAt = "2024-01-01T00:00:00Z"),
        )
        coEvery { nonceDecryptor.decryptNonce("abc") } returns "decrypted"
        coEvery { deviceKeyManager.signDer(any()) } returns ByteArray(64)
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.registerDevice(any<RegisterApiRequest>()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.CONFLICT,
                message = "device already registered",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>

        val result = registrar.register()

        // Device is already registered server-side — no error, flag set, but no tokens minted here.
        assertThat(result.isRight()).isTrue()
        assertThat(preferencesDataStore.current()[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY]).isTrue()
        coVerify(exactly = 0) { store.save(any()) }
    }

    @Test
    fun `register returns PersistenceFailed when SessionTokensStore_save throws`() = runTest {
        stubHappyPath()
        coEvery { store.save(any()) } throws IllegalStateException("DataStore I/O")

        val result = registrar.register()

        assertThat(result.leftOrNull()).isInstanceOf(DeviceRegistrationError.PersistenceFailed::class.java)
        // Flag must stay unset so the next launch retries cleanly.
        assertThat(preferencesDataStore.current()[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY]).isNull()
    }

    @Test
    fun `register attaches attestation token from provider to the signed payload`() = runTest {
        stubHappyPath()
        coEvery { attestationProvider.getAttestationToken("decrypted") } returns "attest-token"
        val slot = slot<RegisterApiRequest>()
        coEvery { authApi.registerDevice(capture(slot)) } returns ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "fresh-access",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "fresh-rt",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = listOf("w1"),
            ),
        )

        val result = registrar.register()

        assertThat(result.isRight()).isTrue()
        assertThat(slot.captured.payload.attestationToken).isEqualTo("attest-token")
        coVerify { attestationProvider.getAttestationToken("decrypted") }
    }

    @Test
    fun `register proceeds with null token when attestation provider throws`() = runTest {
        stubHappyPath()
        coEvery { attestationProvider.getAttestationToken(any()) } throws IllegalStateException("Play Integrity down")
        val slot = slot<RegisterApiRequest>()
        coEvery { authApi.registerDevice(capture(slot)) } returns ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "fresh-access",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "fresh-rt",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = listOf("w1"),
            ),
        )

        val result = registrar.register()

        assertThat(result.isRight()).isTrue()
        assertThat(slot.captured.payload.attestationToken).isNull()
    }

    @Test
    fun `reregister ignores the stale flag and re-runs registration`() = runTest {
        // Arrange — the local flag says "registered", but the backend lost the record.
        preferencesDataStore.edit { it[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY] = true }
        stubHappyPath()

        // Act
        val result = registrar.reregister()

        // Assert — it did NOT short-circuit on the flag; it hit the network and re-persisted.
        assertThat(result.isRight()).isTrue()
        coVerify { authApi.registerDevice(any<RegisterApiRequest>()) }
        coVerify { store.save(any()) }
        assertThat(preferencesDataStore.current()[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY]).isTrue()
    }

    @Test
    fun `reregister clears local wallet registrations so previously bound wallets re-register`() = runTest {
        // Arrange — the backend lost the device record, so its wallet bindings are gone too.
        preferencesDataStore.edit { it[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY] = true }
        stubHappyPath()

        // Act
        val result = registrar.reregister()

        // Assert
        assertThat(result.isRight()).isTrue()
        coVerify(exactly = 1) { walletRegistrar.clearRegistrations() }
    }

    @Test
    fun `reregister fails without touching the device flag when clearing wallet registrations fails`() = runTest {
        // Arrange
        preferencesDataStore.edit { it[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY] = true }
        coEvery { walletRegistrar.clearRegistrations() } throws IllegalStateException("DataStore I/O")

        // Act
        val result = registrar.reregister()

        // Assert — bail before resetting the flag / re-registering, so recovery is retried.
        assertThat(result.leftOrNull()).isInstanceOf(DeviceRegistrationError.PersistenceFailed::class.java)
        assertThat(preferencesDataStore.current()[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY]).isTrue()
        coVerify(exactly = 0) { authApi.registerDevice(any<RegisterApiRequest>()) }
    }

    @Test
    fun `reregister leaves the flag unset when re-registration fails so the next launch retries`() = runTest {
        preferencesDataStore.edit { it[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY] = true }
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.requestDeviceNonce(any()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.TOO_MANY_REQUESTS,
                message = "rate-limited",
                errorBody = null,
            ),
        ) as ApiResponse<NonceApiResponse>

        val result = registrar.reregister()

        assertThat(result.leftOrNull()).isInstanceOf(DeviceRegistrationError.Api::class.java)
        assertThat(preferencesDataStore.current()[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY]).isEqualTo(false)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MigrateDeviceKey {

        @BeforeEach
        fun setup() {
            preferencesDataStore.edit { it[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY] = true }
            every { appInfoProvider.device } returns DEVICE_MODEL
            coEvery { deviceKeyManager.isMigrationRequired() } returns true
            coEvery { deviceKeyManager.getMigrationPublicKeyEncoded() } returns Some(MIGRATION_KEY)
            coEvery { authApi.requestDeviceNonce(any()) } returns ApiResponse.Success(
                data = NonceApiResponse(cipheredNonce = "abc", expiresAt = "2024-01-01T00:00:00Z"),
            )
            coEvery { nonceDecryptor.decryptNonce("abc") } returns "decrypted"
            coEvery { deviceKeyManager.signDerWithMigrationKey(any()) } returns ByteArray(64) { 7 }
            coEvery { deviceKeyManager.completeMigration() } returns Unit
        }

        @Test
        fun `GIVEN key in StrongBox WHEN migrateDeviceKey THEN moves the device to the new key`() = runTest {
            // Arrange
            val request = slot<RegisterApiRequest>()
            coEvery { authApi.migrateDevice(capture(request)) } returns migratedResponse()
            val events = captureSentEvents()

            // Act
            val result = registrar.migrateDeviceKey()

            // Assert
            assertThat(result).isEqualTo(Unit.right())
            assertThat(request.captured.payload.devicePublicKey).isEqualTo(MIGRATION_KEY.toBase64())
            assertThat(request.captured.signature).isEqualTo(ByteArray(64) { 7 }.toBase64())
            coVerify(exactly = 1) { authApi.requestDeviceNonce(NonceApiRequest(MIGRATION_KEY.toBase64())) }
            coVerify(exactly = 0) { deviceKeyManager.signDer(any()) }
            coVerifyOrder {
                store.save(match { it.accessToken == "migrated-access" })
                deviceKeyManager.completeMigration()
            }
            assertThat(events.map { it.id to it.params }).containsExactly(startedEvent(), succeededEvent()).inOrder()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no migration to run WHEN migrateDeviceKey THEN does nothing`(model: NothingToMigrateModel) =
            runTest {
                // Arrange
                preferencesDataStore.edit { it[AuthPreferenceKeys.IS_DEVICE_REGISTERED_KEY] = model.isRegistered }
                coEvery { deviceKeyManager.isMigrationRequired() } returns model.isMigrationRequired

                // Act
                val result = registrar.migrateDeviceKey()

                // Assert
                assertThat(result).isEqualTo(Unit.right())
                coVerify(exactly = 0) { authApi.migrateDevice(any()) }
                coVerify(exactly = 0) { analyticsEventHandler.send(any()) }
            }

        @Test
        fun `GIVEN tokens not saved WHEN migrateDeviceKey THEN keeps the old key in use`() = runTest {
            // Arrange
            coEvery { authApi.migrateDevice(any()) } returns migratedResponse()
            coEvery { store.save(any()) } throws IllegalStateException("DataStore I/O")
            val events = captureSentEvents()

            // Act
            val result = registrar.migrateDeviceKey()

            // Assert
            assertThat(result.leftOrNull()).isInstanceOf(DeviceRegistrationError.PersistenceFailed::class.java)
            coVerify(exactly = 0) { deviceKeyManager.completeMigration() }
            assertThat(events.map { it.id to it.params })
                .containsExactly(startedEvent(), failedEvent(errorCode = "Persistence Failed"))
                .inOrder()
        }

        @ParameterizedTest
        @MethodSource("provideRefusalModels")
        fun `GIVEN migration refused WHEN migrateDeviceKey THEN keeps the old key in use`(model: RefusalModel) =
            runTest {
                // Arrange
                coEvery { authApi.migrateDevice(any()) } returns errorResponse(model.code, model.errorBody)
                val events = captureSentEvents()

                // Act
                val result = registrar.migrateDeviceKey()

                // Assert
                val error = result.leftOrNull() as? DeviceRegistrationError.Api
                assertThat(error?.cause).isInstanceOf(model.expectedCause)
                coVerify(exactly = 0) { store.save(any()) }
                coVerify(exactly = 0) { deviceKeyManager.completeMigration() }
                coVerify(exactly = 0) { sessionTokenRefresher.refresh() }
                assertThat(events.map { it.id to it.params })
                    .containsExactly(startedEvent(), failedEvent(errorCode = model.expectedErrorCode))
                    .inOrder()
            }

        @ParameterizedTest
        @MethodSource("provideLostResponseModels")
        fun `GIVEN earlier migration went through WHEN migrateDeviceKey THEN refreshes the session`(
            model: LostResponseModel,
        ) = runTest {
            // Arrange
            coEvery { authApi.migrateDevice(any()) } returns errorResponse(model.code, model.errorBody)
            coEvery { sessionTokenRefresher.refresh() } returns sessionTokens().right()
            coEvery { deviceKeyManager.hasPendingMigration() } returns model.isPendingAfterRefresh

            // Act
            val result = registrar.migrateDeviceKey()

            // Assert
            assertThat(result.isRight()).isEqualTo(!model.isPendingAfterRefresh)
            coVerify(exactly = 1) { sessionTokenRefresher.refresh() }
            coVerify(exactly = 0) { store.save(any()) }
            coVerify(exactly = 0) { deviceKeyManager.completeMigration() }
        }

        private fun provideTestModels() = listOf(
            NothingToMigrateModel(name = "device not registered", isRegistered = false, isMigrationRequired = true),
            NothingToMigrateModel(name = "key outside StrongBox", isRegistered = true, isMigrationRequired = false),
        )

        private fun provideRefusalModels() = listOf(
            RefusalModel(
                name = "device blocked",
                code = ApiResponseError.HttpException.Code.FORBIDDEN,
                errorBody = """{"detail":"Device is blocked","status":403,"title":"Forbidden"}""",
                expectedCause = AuthError.Forbidden::class.java,
                expectedErrorCode = "403",
            ),
            RefusalModel(
                name = "nonce not found",
                code = ApiResponseError.HttpException.Code.NOT_FOUND,
                errorBody = """{"detail":"Nonce not found","status":404,"title":"Not Found"}""",
                expectedCause = AuthError.NotFound::class.java,
                expectedErrorCode = "404",
            ),
            RefusalModel(
                name = "rate limited",
                code = ApiResponseError.HttpException.Code.TOO_MANY_REQUESTS,
                errorBody = null,
                expectedCause = AuthError.RateLimited::class.java,
                expectedErrorCode = "429",
            ),
        )

        private fun provideLostResponseModels() = listOf(
            LostResponseModel(
                name = "old device gone, switched on refresh",
                code = ApiResponseError.HttpException.Code.NOT_FOUND,
                errorBody = """{"detail":"Device not found","status":404,"title":"Not Found"}""",
                isPendingAfterRefresh = false,
            ),
            LostResponseModel(
                name = "new key taken, switched on refresh",
                code = ApiResponseError.HttpException.Code.CONFLICT,
                errorBody = """{"detail":"Device already registered","status":409,"title":"Conflict"}""",
                isPendingAfterRefresh = false,
            ),
            LostResponseModel(
                name = "new key taken, old device still in use",
                code = ApiResponseError.HttpException.Code.CONFLICT,
                errorBody = """{"detail":"Device already registered","status":409,"title":"Conflict"}""",
                isPendingAfterRefresh = true,
            ),
        )

        private fun captureSentEvents(): List<AnalyticsEvent> {
            val events = mutableListOf<AnalyticsEvent>()
            every { analyticsEventHandler.send(capture(events)) } just Runs
            return events
        }

        private fun startedEvent() =
            "[Backend Auth] Device Key Migration Started" to mapOf("Device Model" to DEVICE_MODEL)

        private fun succeededEvent() =
            "[Backend Auth] Device Key Migration Succeeded" to mapOf("Device Model" to DEVICE_MODEL)

        private fun failedEvent(errorCode: String) = "[Backend Auth] Device Key Migration Failed" to mapOf(
            "Device Model" to DEVICE_MODEL,
            "Error Code" to errorCode,
        )

        private fun migratedResponse(): ApiResponse<TokenApiResponse> = ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "migrated-access",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "migrated-rt",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = listOf("w1"),
            ),
        )

        @Suppress("UNCHECKED_CAST")
        private fun errorResponse(
            code: ApiResponseError.HttpException.Code,
            errorBody: String?,
        ): ApiResponse<TokenApiResponse> = ApiResponse.Error(
            cause = ApiResponseError.HttpException(code = code, message = "error", errorBody = errorBody),
        ) as ApiResponse<TokenApiResponse>

        private fun ByteArray.toBase64(): String = java.util.Base64.getEncoder().encodeToString(this)
    }

    data class NothingToMigrateModel(val name: String, val isRegistered: Boolean, val isMigrationRequired: Boolean) {
        override fun toString(): String = name
    }

    data class RefusalModel(
        val name: String,
        val code: ApiResponseError.HttpException.Code,
        val errorBody: String?,
        val expectedCause: Class<out AuthError>,
        val expectedErrorCode: String,
    ) {
        override fun toString(): String = name
    }

    data class LostResponseModel(
        val name: String,
        val code: ApiResponseError.HttpException.Code,
        val errorBody: String?,
        val isPendingAfterRefresh: Boolean,
    ) {
        override fun toString(): String = name
    }

    private fun stubHappyPath() {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        coEvery { authApi.requestDeviceNonce(any()) } returns ApiResponse.Success(
            data = NonceApiResponse(cipheredNonce = "abc", expiresAt = "2024-01-01T00:00:00Z"),
        )
        coEvery { nonceDecryptor.decryptNonce("abc") } returns "decrypted"
        coEvery { deviceKeyManager.signDer(any()) } returns ByteArray(64)
        coEvery { authApi.registerDevice(any<RegisterApiRequest>()) } returns ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "fresh-access",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "fresh-rt",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = listOf("w1"),
            ),
        )
    }

    private companion object {
        val MIGRATION_KEY = ByteArray(91) { 3 }
        const val DEVICE_MODEL = "Pixel 8"
    }

    /** Minimal in-memory [DataStore] implementation — only the surface area used by tests. */
    private class InMemoryPreferencesDataStore : DataStore<Preferences> {

        private var preferences: MutablePreferences = mutablePreferencesOf()

        override val data get() = flowOf(preferences)

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            preferences = transform(preferences).toMutablePreferences()
            return preferences
        }

        fun edit(block: (MutablePreferences) -> Unit) {
            preferences = preferences.toMutablePreferences().also(block)
        }

        fun current(): Preferences = preferences

        fun reset() {
            preferences = mutablePreferencesOf()
        }
    }
}