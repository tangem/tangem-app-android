package com.tangem.lib.auth.session.internal

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import arrow.core.None
import arrow.core.Option
import arrow.core.Some
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.lib.auth.api.AuthApi
import com.tangem.lib.auth.api.models.request.WalletRegistrationRequest
import com.tangem.lib.auth.api.models.request.WalletUnregisterRequest
import com.tangem.lib.auth.api.models.response.NonceApiResponse
import com.tangem.lib.auth.api.models.response.TokenApiResponse
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.lib.auth.session.AuthPreferenceKeys
import com.tangem.lib.auth.attestation.AttestationProvider
import com.tangem.lib.auth.devicekey.DeviceKeyManager
import com.tangem.lib.auth.nonce.AuthNonceDecryptor
import com.tangem.lib.auth.performance.NonceRequestType
import com.tangem.lib.auth.session.WalletNonce
import com.tangem.lib.auth.session.AuthError
import com.tangem.lib.auth.session.WalletRegistrationError
import com.tangem.lib.auth.session.WalletRegistrationResult
import com.tangem.lib.auth.session.WalletSignatureBundle
import com.tangem.lib.auth.session.WalletSigner
import com.tangem.lib.auth.session.SessionTokens
import com.tangem.lib.auth.session.SessionTokensStore
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import com.tangem.utils.info.AppInfoProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import app.cash.turbine.test
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.IOException

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DefaultWalletRegistrarTest {

    private val authApi: AuthApi = mockk()
    private val store: SessionTokensStore = mockk(relaxUnitFun = true)
    private val deviceKeyManager: DeviceKeyManager = mockk()
    private val nonceDecryptor: AuthNonceDecryptor = mockk()
    private val appInfoProvider: AppInfoProvider = mockk(relaxed = true)
    private val signedRequestPayload = SignedRequestPayload(appInfoProvider)
    private val attestationProvider: AttestationProvider = mockk()
    private val errorConverter = AuthErrorConverter()
    private val dispatchers = TestingCoroutineDispatcherProvider()

    private val preferencesDataStore = InMemoryPreferencesDataStore()
    private val appPreferencesStore = createAppPreferencesStore(
        moshi = Moshi.Builder().build(),
        dispatchers = dispatchers,
        preferencesDataStore = preferencesDataStore,
    )

    private val trackedNonceRequestTypes = mutableListOf<NonceRequestType>()

    private lateinit var locks: WalletRegistrationLocks
    private lateinit var registrar: DefaultWalletRegistrar

    private val mobileSigner = WalletSigner {
        WalletSignatureBundle(
            walletSignature = ByteArray(65) { 1 },
            walletSignatureSalt = ByteArray(16) { 2 },
            cardSignature = null,
            cardSignatureSalt = null,
            walletStatusByte = null,
        )
    }

    private val coldSigner = WalletSigner {
        WalletSignatureBundle(
            walletSignature = ByteArray(65) { 1 },
            walletSignatureSalt = ByteArray(16) { 2 },
            cardSignature = ByteArray(65) { 3 },
            cardSignatureSalt = ByteArray(16) { 4 },
            walletStatusByte = 0x82.toByte(),
        )
    }

    @BeforeEach
    fun setup() {
        clearMocks(authApi, store, deviceKeyManager, nonceDecryptor, attestationProvider)
        // the store answers with the set that ends up in effect
        coEvery { store.save(any()) } answers { firstArg() }
        preferencesDataStore.reset()
        trackedNonceRequestTypes.clear()
        mockkStatic(android.util.Base64::class)
        every { android.util.Base64.encodeToString(any(), any()) } answers {
            java.util.Base64.getEncoder().encodeToString(firstArg())
        }
        // The registrar base64url-decodes the nonce before handing it to the signer; the signer
        // fakes ignore the bytes, so any fixed value works here.
        every { android.util.Base64.decode(any<String>(), any()) } returns ByteArray(size = 16) { 7 }
        coEvery { attestationProvider.getAttestationToken(any()) } returns null
        // Default to an active session so the happy-path tests reach the nonce/register flow;
        // the no-session tests override this with None.
        coEvery { store.get() } returns Some(sessionTokens())
        locks = WalletRegistrationLocks()
        registrar = DefaultWalletRegistrar(
            authApi = authApi,
            store = store,
            deviceKeyManager = deviceKeyManager,
            nonceDecryptor = nonceDecryptor,
            signedRequestPayload = signedRequestPayload,
            attestationProvider = attestationProvider,
            errorConverter = errorConverter,
            appPreferencesStore = appPreferencesStore,
            nonceRequestTracker = { type, request ->
                trackedNonceRequestTypes += type
                request()
            },
            locks = locks,
            dispatchers = dispatchers,
        )
    }

    @AfterEach
    fun teardown() = unmockkAll()

    @Test
    fun `register MOBILE posts wallet and persists tokens and marker with null card fields`() = runTest {
        stubHappyPath()
        val slot = slot<WalletRegistrationRequest>()
        coEvery { authApi.registerWallet(capture(slot)) } returns tokenSuccess()

        val result = registrar.register(WALLET_ID, mobileSigner)

        assertThat(result.getOrNull()).isEqualTo(WalletRegistrationResult.Registered)
        coVerify { authApi.requestWalletNonce(any()) }
        coVerify { store.save(any()) }
        assertThat(registeredIds()).contains(WALLET_ID)
        val request = slot.captured
        assertThat(request.walletId).isEqualTo(WALLET_ID)
        assertThat(request.walletSignature).isEqualTo(base64(ByteArray(65) { 1 }))
        assertThat(request.walletSignatureSalt).isEqualTo(base64(ByteArray(16) { 2 }))
        assertThat(request.cardSignature).isNull()
        assertThat(request.cardSignatureSalt).isNull()
        assertThat(request.walletStatus).isNull()
        assertThat(request.attestationToken).isNull()
    }

    @Test
    fun `register holds off posting while another call is rotating the session tokens`() = runTest {
        stubHappyPath()
        coEvery { authApi.registerWallet(any()) } returns tokenSuccess()
        // stands for a social binding (or another wallet's registration) already reissuing the session
        locks.sessionRotation.lock()

        val registration = launch { registrar.register(WALLET_ID, mobileSigner) }
        runCurrent()

        // the nonce is fetched meanwhile — only the token-rotating POST waits
        coVerify { authApi.requestWalletNonce(any()) }
        coVerify(exactly = 0) { authApi.registerWallet(any()) }

        locks.sessionRotation.unlock()
        registration.join()
        coVerify(exactly = 1) { authApi.registerWallet(any()) }
        coVerify(exactly = 1) { store.save(any()) }
    }

    @Test
    fun `register attaches attestation token from provider to the wallet request`() = runTest {
        stubHappyPath() // decryptNonce("abc") returns "decrypted"
        coEvery { attestationProvider.getAttestationToken("decrypted") } returns "attest-token"
        val slot = slot<WalletRegistrationRequest>()
        coEvery { authApi.registerWallet(capture(slot)) } returns tokenSuccess()

        val result = registrar.register(WALLET_ID, mobileSigner)

        assertThat(result.isRight()).isTrue()
        assertThat(slot.captured.attestationToken).isEqualTo("attest-token")
        coVerify { attestationProvider.getAttestationToken("decrypted") }
    }

    @Test
    fun `register COLD posts wallet with card fields and single-byte walletStatus`() = runTest {
        stubHappyPath()
        val slot = slot<WalletRegistrationRequest>()
        coEvery { authApi.registerWallet(capture(slot)) } returns tokenSuccess()

        val result = registrar.register(WALLET_ID, coldSigner)

        assertThat(result.isRight()).isTrue()
        val request = slot.captured
        assertThat(request.cardSignature).isEqualTo(base64(ByteArray(65) { 3 }))
        assertThat(request.cardSignatureSalt).isEqualTo(base64(ByteArray(16) { 4 }))
        // walletStatus must be exactly one Base64-encoded byte (0x82).
        assertThat(request.walletStatus).isEqualTo(base64(byteArrayOf(0x82.toByte())))
    }

    @Test
    fun `registering two different wallets accumulates both ids in the marker set`() = runTest {
        stubHappyPath()
        coEvery { authApi.registerWallet(any()) } returns tokenSuccess()

        assertThat(registrar.register(WALLET_ID, mobileSigner).isRight()).isTrue()
        assertThat(registrar.register(OTHER_WALLET_ID, mobileSigner).isRight()).isTrue()

        // markRegistered must read-modify-write atomically, not overwrite the existing set.
        assertThat(registeredIds()).containsExactly(WALLET_ID, OTHER_WALLET_ID)
    }

    @Test
    fun `register short-circuits without network when walletId already registered`() = runTest {
        preferencesDataStore.edit { it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(WALLET_ID) }

        val result = registrar.register(WALLET_ID, mobileSigner)

        assertThat(result.getOrNull()).isEqualTo(WalletRegistrationResult.AlreadyRegistered)
        coVerify(exactly = 0) { authApi.requestWalletNonce(any()) }
        coVerify(exactly = 0) { authApi.registerWallet(any()) }
        coVerify(exactly = 0) { store.save(any()) }
    }

    @Test
    fun `register returns DeviceKeyUnavailable when keystore has no key`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns None

        val result = registrar.register(WALLET_ID, mobileSigner)

        assertThat(result.leftOrNull()).isEqualTo(WalletRegistrationError.DeviceKeyUnavailable)
        coVerify(exactly = 0) { authApi.requestWalletNonce(any()) }
        assertThat(registeredIds()).doesNotContain(WALLET_ID)
    }

    @Test
    fun `register surfaces nonce-endpoint API error`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.requestWalletNonce(any()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.TOO_MANY_REQUESTS,
                message = "rate-limited",
                errorBody = null,
            ),
        ) as ApiResponse<NonceApiResponse>

        val result = registrar.register(WALLET_ID, mobileSigner)

        assertThat(result.leftOrNull()).isInstanceOf(WalletRegistrationError.Api::class.java)
        coVerify(exactly = 0) { authApi.registerWallet(any()) }
        assertThat(registeredIds()).doesNotContain(WALLET_ID)
    }

    @Test
    fun `register returns NonceDecryptionFailed when decryptor throws`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        coEvery { authApi.requestWalletNonce(any()) } returns nonceSuccess()
        coEvery { nonceDecryptor.decryptNonce("abc") } throws IllegalStateException("OAEP failed")

        val result = registrar.register(WALLET_ID, mobileSigner)

        assertThat(result.leftOrNull()).isInstanceOf(WalletRegistrationError.NonceDecryptionFailed::class.java)
        coVerify(exactly = 0) { authApi.registerWallet(any()) }
    }

    @Test
    fun `register returns SigningFailed when signer throws (e g cancelled NFC or biometric)`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        coEvery { authApi.requestWalletNonce(any()) } returns nonceSuccess()
        coEvery { nonceDecryptor.decryptNonce("abc") } returns "decrypted"
        val failingSigner = WalletSigner { throw IllegalStateException("user cancelled") }

        val result = registrar.register(WALLET_ID, failingSigner)

        assertThat(result.leftOrNull()).isInstanceOf(WalletRegistrationError.SigningFailed::class.java)
        coVerify(exactly = 0) { authApi.registerWallet(any()) }
    }

    @Test
    fun `register surfaces wallet-endpoint API error and does not touch tokens or marker`() = runTest {
        stubHappyPath()
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.registerWallet(any()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.FORBIDDEN,
                message = "max wallets",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>

        val result = registrar.register(WALLET_ID, mobileSigner)

        assertThat(result.leftOrNull()).isInstanceOf(WalletRegistrationError.Api::class.java)
        coVerify(exactly = 0) { store.save(any()) }
        assertThat(registeredIds()).doesNotContain(WALLET_ID)
    }

    @Test
    fun `register treats 409 Conflict as success, marks registered without persisting tokens`() = runTest {
        stubHappyPath()
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.registerWallet(any()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.CONFLICT,
                message = "wallet already registered",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>

        val result = registrar.register(WALLET_ID, mobileSigner)

        assertThat(result.getOrNull()).isEqualTo(WalletRegistrationResult.AlreadyRegistered)
        assertThat(registeredIds()).contains(WALLET_ID)
        coVerify(exactly = 0) { store.save(any()) }
    }

    @Test
    fun `register returns PersistenceFailed when SessionTokensStore_save throws`() = runTest {
        stubHappyPath()
        coEvery { authApi.registerWallet(any()) } returns tokenSuccess()
        coEvery { store.save(any()) } throws IllegalStateException("DataStore I/O")

        val result = registrar.register(WALLET_ID, mobileSigner)

        assertThat(result.leftOrNull()).isInstanceOf(WalletRegistrationError.PersistenceFailed::class.java)
        // Marker must stay unset so the next attempt retries cleanly.
        assertThat(registeredIds()).doesNotContain(WALLET_ID)
    }

    @Test
    fun `GIVEN stored session tokens WHEN hasActiveSession THEN true`() = runTest {
        assertThat(registrar.hasActiveSession()).isTrue()
    }

    @Test
    fun `GIVEN no session tokens WHEN hasActiveSession THEN false`() = runTest {
        // Arrange
        coEvery { store.get() } returns None

        // Act
        val hasSession = registrar.hasActiveSession()

        // Assert
        assertThat(hasSession).isFalse()
    }

    @Test
    fun `GIVEN unreadable token store WHEN hasActiveSession THEN false`() = runTest {
        // Arrange
        coEvery { store.get() } throws IllegalStateException("corrupted")

        // Act
        val hasSession = registrar.hasActiveSession()

        // Assert
        assertThat(hasSession).isFalse()
    }

    @Test
    fun `prepare returns null when walletId already registered`() = runTest {
        preferencesDataStore.edit { it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(WALLET_ID) }

        val result = registrar.prepare(WALLET_ID, walletNonce(), mobileSigner)

        assertThat(result.isRight()).isTrue()
        assertThat(result.getOrNull()).isNull()
    }

    @Test
    fun `GIVEN walletId already registered WHEN prepare forced THEN builds the request`() = runTest {
        // Arrange
        stubHappyPath()
        preferencesDataStore.edit { it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(WALLET_ID) }
        val nonce = registrar.requestNonce().getOrNull()!!

        // Act
        val result = registrar.prepare(WALLET_ID, nonce, mobileSigner, shouldForce = true)

        // Assert
        assertThat(result.getOrNull()?.walletId).isEqualTo(WALLET_ID)
    }

    @Test
    fun `GIVEN two registered wallets WHEN forgetRegistration THEN drops only that marker`() = runTest {
        // Arrange
        preferencesDataStore.edit {
            it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(WALLET_ID, OTHER_WALLET_ID)
        }

        // Act
        val result = registrar.forgetRegistration(WALLET_ID)

        // Assert
        assertThat(result.isRight()).isTrue()
        assertThat(registeredIds()).containsExactly(OTHER_WALLET_ID)
        coVerify(exactly = 0) { authApi.unregisterWallet(any()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN refused wallet WHEN forgetRefusedRegistration THEN drops the marker unless the session carries it`(
        model: RefusedRegistrationModel,
    ) = runTest {
        // Arrange
        preferencesDataStore.edit {
            it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(WALLET_ID, OTHER_WALLET_ID)
        }
        coEvery { store.get() } returns model.storedTokens

        // Act
        val result = registrar.forgetRefusedRegistration(WALLET_ID)

        // Assert
        assertThat(result.isRight()).isTrue()
        assertThat(registeredIds()).containsExactlyElementsIn(model.expectedRegisteredIds)
    }

    private fun provideTestModels() = listOf(
        RefusedRegistrationModel(
            name = "session without the wallet",
            storedTokens = Some(sessionTokens().copy(walletIds = listOf(OTHER_WALLET_ID))),
            expectedRegisteredIds = setOf(OTHER_WALLET_ID),
        ),
        RefusedRegistrationModel(
            name = "no session",
            storedTokens = None,
            expectedRegisteredIds = setOf(OTHER_WALLET_ID),
        ),
        RefusedRegistrationModel(
            name = "session linked after the refused request",
            storedTokens = Some(sessionTokens().copy(walletIds = listOf(WALLET_ID, OTHER_WALLET_ID))),
            expectedRegisteredIds = setOf(WALLET_ID, OTHER_WALLET_ID),
        ),
    )

    data class RefusedRegistrationModel(
        val name: String,
        val storedTokens: Option<SessionTokens>,
        val expectedRegisteredIds: Set<String>,
    ) {
        override fun toString(): String = name
    }

    @Test
    fun `GIVEN no registered wallets WHEN registeredWalletIds collected THEN emits empty set`() = runTest {
        // Act
        val actual = registrar.registeredWalletIds().first()

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN registeredWalletIds collected WHEN markers change THEN re-emits every change`() = runTest {
        // Arrange
        preferencesDataStore.edit { it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(OTHER_WALLET_ID) }

        registrar.registeredWalletIds().test {
            assertThat(awaitItem()).containsExactly(OTHER_WALLET_ID)

            // Act
            registrar.markRegistered(WALLET_ID)
            registrar.forgetRegistration(OTHER_WALLET_ID)

            // Assert
            assertThat(awaitItem()).containsExactly(WALLET_ID, OTHER_WALLET_ID)
            assertThat(awaitItem()).containsExactly(WALLET_ID)
            expectNoEvents()
        }
    }

    @Test
    fun `GIVEN registeredWalletIds collected WHEN unrelated preference changes THEN does not re-emit`() = runTest {
        registrar.registeredWalletIds().test {
            assertThat(awaitItem()).isEmpty()

            // Act
            preferencesDataStore.edit { it[stringPreferencesKey("unrelated")] = "value" }

            // Assert
            expectNoEvents()
        }
    }

    @Test
    fun `GIVEN marker store fails WHEN registeredWalletIds collected THEN completes without emitting`() = runTest {
        // Arrange
        preferencesDataStore.failReads(IOException("disk"))

        registrar.registeredWalletIds().test {
            // Assert
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN a wallet registered elsewhere WHEN markRegistered THEN the next register is skipped`() = runTest {
        // Arrange
        preferencesDataStore.edit {
            it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(OTHER_WALLET_ID)
        }

        // Act
        val result = registrar.markRegistered(WALLET_ID)
        registrar.register(WALLET_ID, mobileSigner)

        // Assert
        assertThat(result.isRight()).isTrue()
        assertThat(registeredIds()).containsExactly(WALLET_ID, OTHER_WALLET_ID)
        coVerify(exactly = 0) { authApi.registerWallet(any()) }
    }

    @Test
    fun `prepare builds the request without posting or persisting anything`() = runTest {
        stubHappyPath()
        val nonce = registrar.requestNonce().getOrNull()!!

        val result = registrar.prepare(WALLET_ID, nonce, mobileSigner)

        assertThat(result.isRight()).isTrue()
        assertThat(result.getOrNull()).isNotNull()
        coVerify(exactly = 0) { authApi.registerWallet(any()) }
        coVerify(exactly = 0) { store.save(any()) }
        assertThat(registeredIds()).doesNotContain(WALLET_ID)
    }

    @Test
    fun `submit posts the prepared request, persists tokens and marks registered`() = runTest {
        stubHappyPath()
        coEvery { authApi.registerWallet(any()) } returns tokenSuccess()
        val nonce = registrar.requestNonce().getOrNull()!!
        val prepared = registrar.prepare(WALLET_ID, nonce, mobileSigner).getOrNull()!!

        val result = registrar.submit(prepared)

        assertThat(result.getOrNull()).isEqualTo(WalletRegistrationResult.Registered)
        coVerify { store.save(any()) }
        assertThat(registeredIds()).contains(WALLET_ID)
    }

    @Test
    fun `submit treats 409 Conflict as success and marks registered without persisting tokens`() = runTest {
        stubHappyPath()
        val nonce = registrar.requestNonce().getOrNull()!!
        val prepared = registrar.prepare(WALLET_ID, nonce, mobileSigner).getOrNull()!!
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.registerWallet(any()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.CONFLICT,
                message = "wallet already registered",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>

        val result = registrar.submit(prepared)

        assertThat(result.getOrNull()).isEqualTo(WalletRegistrationResult.AlreadyRegistered)
        assertThat(registeredIds()).contains(WALLET_ID)
        coVerify(exactly = 0) { store.save(any()) }
    }

    @Test
    fun `GIVEN mobile wallet WHEN register THEN nonce request tracked as mobile wallet`() = runTest {
        // Arrange
        stubHappyPath()
        coEvery { authApi.registerWallet(any()) } returns tokenSuccess()

        // Act
        registrar.register(WALLET_ID, mobileSigner)

        // Assert
        assertThat(trackedNonceRequestTypes).containsExactly(NonceRequestType.MOBILE_WALLET)
    }

    @Test
    fun `GIVEN cold wallet prefetch WHEN requestNonce THEN nonce request tracked as cold wallet`() = runTest {
        // Arrange
        stubHappyPath()

        // Act
        registrar.requestNonce()

        // Assert
        assertThat(trackedNonceRequestTypes).containsExactly(NonceRequestType.COLD_WALLET)
    }

    @Test
    fun `register base64url-decodes the nonce and signs over the decoded bytes`() = runTest {
        stubHappyPath() // decryptNonce("abc") returns "decrypted"
        coEvery { authApi.registerWallet(any()) } returns tokenSuccess()
        val decodedNonce = ByteArray(size = 16) { 42 }
        every {
            android.util.Base64.decode("decrypted", android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)
        } returns decodedNonce
        val capturedNonceBytes = slot<ByteArray>()
        val capturingSigner = WalletSigner { nonceBytes ->
            capturedNonceBytes.captured = nonceBytes
            WalletSignatureBundle(
                walletSignature = ByteArray(size = 65) { 1 },
                walletSignatureSalt = ByteArray(size = 16) { 2 },
                cardSignature = null,
                cardSignatureSalt = null,
                walletStatusByte = null,
            )
        }

        val result = registrar.register(WALLET_ID, capturingSigner)

        // The signer must receive the DECODED nonce bytes, not the raw UTF-8 string bytes — this is
        // the whole point of [REDACTED_TASK_KEY] (regression guard against reverting to nonce.toByteArray()).
        assertThat(result.isRight()).isTrue()
        assertThat(capturedNonceBytes.captured).isEqualTo(decodedNonce)
        verify { android.util.Base64.decode("decrypted", android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP) }
    }

    @Test
    fun `unregister posts, persists rotated tokens and removes only that id from the marker`() = runTest {
        preferencesDataStore.edit {
            it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(WALLET_ID, OTHER_WALLET_ID)
        }
        val request = slot<WalletUnregisterRequest>()
        // Server rotates the session tokens to the wallets that remain bound (WALLET_ID removed).
        coEvery { authApi.unregisterWallet(capture(request)) } returns ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "rotated-access",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "rotated-rt",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = listOf(OTHER_WALLET_ID),
            ),
        )
        val saved = slot<SessionTokens>()

        val result = registrar.unregister(WALLET_ID)

        assertThat(result.isRight()).isTrue()
        assertThat(request.captured).isEqualTo(WalletUnregisterRequest(walletId = WALLET_ID))
        // The rotated tokens actually persisted reflect the updated bound-wallet set.
        coVerify { store.save(capture(saved)) }
        assertThat(saved.captured.accessToken).isEqualTo("rotated-access")
        assertThat(saved.captured.walletIds).containsExactly(OTHER_WALLET_ID)
        assertThat(registeredIds()).containsExactly(OTHER_WALLET_ID)
    }

    @Test
    fun `unregister asked to drop the social recovery sends the flag with the wallet id`() = runTest {
        val request = slot<WalletUnregisterRequest>()
        coEvery { authApi.unregisterWallet(capture(request)) } returns ApiResponse.Success(
            data = TokenApiResponse(
                accessToken = "rotated-access",
                accessTokenExpiresAt = "2024-01-01T00:00:00Z",
                refreshToken = "rotated-rt",
                refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
                walletIds = emptyList(),
            ),
        )

        val result = registrar.unregister(walletId = WALLET_ID, shouldDeleteSocialRecovery = true)

        assertThat(result.isRight()).isTrue()
        assertThat(request.captured)
            .isEqualTo(WalletUnregisterRequest(walletId = WALLET_ID, shouldDeleteSocialRecovery = true))
    }

    @Test
    fun `unregister treats 404 NotFound as success and clears the marker without persisting tokens`() = runTest {
        preferencesDataStore.edit {
            it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(WALLET_ID, OTHER_WALLET_ID)
        }
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.unregisterWallet(any()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.NOT_FOUND,
                message = "wallet not registered for this device",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>

        val result = registrar.unregister(WALLET_ID)

        // Already not registered server-side — desired end state reached, marker cleared, no tokens.
        assertThat(result.isRight()).isTrue()
        assertThat(registeredIds()).containsExactly(OTHER_WALLET_ID)
        coVerify(exactly = 0) { store.save(any()) }
    }

    @Test
    fun `GIVEN social recovery erased WHEN unregister gets 404 THEN it fails and clears the marker`() = runTest {
        // Arrange — the backend leaves the binding of a wallet not registered on this device untouched
        preferencesDataStore.edit {
            it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(WALLET_ID, OTHER_WALLET_ID)
        }
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.unregisterWallet(any()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.NOT_FOUND,
                message = "Wallet is not registered for this device",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>

        // Act
        val result = registrar.unregister(walletId = WALLET_ID, shouldDeleteSocialRecovery = true)

        // Assert
        assertThat((result.leftOrNull() as? WalletRegistrationError.Api)?.cause)
            .isInstanceOf(AuthError.NotFound::class.java)
        assertThat(registeredIds()).containsExactly(OTHER_WALLET_ID)
        coVerify(exactly = 0) { store.save(any()) }
    }

    @Test
    fun `GIVEN social recovery erased AND marker not cleared WHEN unregister gets 404 THEN the API error is kept`() =
        runTest {
            // Arrange — PersistenceFailed would read as "erased on the server" to the social recovery client
            val failingPreferences = object : DataStore<Preferences> {
                override val data: Flow<Preferences> = preferencesDataStore.data
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                    throw IOException("disk full")
            }
            val failingRegistrar = DefaultWalletRegistrar(
                authApi = authApi,
                store = store,
                deviceKeyManager = deviceKeyManager,
                nonceDecryptor = nonceDecryptor,
                signedRequestPayload = signedRequestPayload,
                attestationProvider = attestationProvider,
                errorConverter = errorConverter,
                appPreferencesStore = createAppPreferencesStore(
                    moshi = Moshi.Builder().build(),
                    dispatchers = dispatchers,
                    preferencesDataStore = failingPreferences,
                ),
                nonceRequestTracker = { _, request -> request() },
                locks = locks,
                dispatchers = dispatchers,
            )
            @Suppress("UNCHECKED_CAST")
            coEvery { authApi.unregisterWallet(any()) } returns ApiResponse.Error(
                cause = ApiResponseError.HttpException(
                    code = ApiResponseError.HttpException.Code.NOT_FOUND,
                    message = "Wallet is not registered for this device",
                    errorBody = null,
                ),
            ) as ApiResponse<TokenApiResponse>

            // Act
            val result = failingRegistrar.unregister(walletId = WALLET_ID, shouldDeleteSocialRecovery = true)

            // Assert
            assertThat((result.leftOrNull() as? WalletRegistrationError.Api)?.cause)
                .isInstanceOf(AuthError.NotFound::class.java)
        }

    @Test
    fun `unregister surfaces API error and keeps the marker`() = runTest {
        preferencesDataStore.edit { it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(WALLET_ID) }
        @Suppress("UNCHECKED_CAST")
        coEvery { authApi.unregisterWallet(any()) } returns ApiResponse.Error(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.FORBIDDEN,
                message = "forbidden",
                errorBody = null,
            ),
        ) as ApiResponse<TokenApiResponse>

        val result = registrar.unregister(WALLET_ID)

        assertThat(result.leftOrNull()).isInstanceOf(WalletRegistrationError.Api::class.java)
        coVerify(exactly = 0) { store.save(any()) }
        assertThat(registeredIds()).contains(WALLET_ID)
    }

    @Test
    fun `register returns NoActiveSession and consumes no nonce when the store has no session`() = runTest {
        // Arrange — device not authenticated yet; registerWallet is @RequiresSessionAuth.
        stubHappyPath()
        coEvery { store.get() } returns None

        // Act
        val result = registrar.register(WALLET_ID, mobileSigner)

        // Assert — bail before the one-time wallet nonce is fetched, nothing persisted.
        assertThat(result.leftOrNull()).isEqualTo(WalletRegistrationError.NoActiveSession)
        coVerify(exactly = 0) { authApi.requestWalletNonce(any()) }
        coVerify(exactly = 0) { authApi.registerWallet(any()) }
        coVerify(exactly = 0) { store.save(any()) }
        assertThat(registeredIds()).doesNotContain(WALLET_ID)
    }

    @Test
    fun `isRegistered is true only for a stored wallet id`() = runTest {
        preferencesDataStore.edit { it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(WALLET_ID) }

        assertThat(registrar.isRegistered(WALLET_ID)).isTrue()
        assertThat(registrar.isRegistered(OTHER_WALLET_ID)).isFalse()
    }

    @Test
    fun `clearRegistrations drops every registration marker`() = runTest {
        // Arrange
        preferencesDataStore.edit {
            it[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY] = setOf(WALLET_ID, OTHER_WALLET_ID)
        }

        // Act
        registrar.clearRegistrations()

        // Assert
        assertThat(registeredIds()).isEmpty()
    }

    @Test
    fun `requestNonce returns NoActiveSession and consumes no nonce when the store has no session`() = runTest {
        stubHappyPath()
        coEvery { store.get() } returns None

        val result = registrar.requestNonce()

        assertThat(result.leftOrNull()).isEqualTo(WalletRegistrationError.NoActiveSession)
        coVerify(exactly = 0) { authApi.requestWalletNonce(any()) }
    }

    @Test
    fun `requestNonce returns DeviceKeyUnavailable when keystore has no key`() = runTest {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns None

        val result = registrar.requestNonce()

        assertThat(result.leftOrNull()).isEqualTo(WalletRegistrationError.DeviceKeyUnavailable)
        coVerify(exactly = 0) { authApi.requestWalletNonce(any()) }
    }

    @Test
    fun `requestNonce fetches, decrypts and decodes the wallet nonce`() = runTest {
        stubHappyPath() // decryptNonce("abc") returns "decrypted"
        val decoded = ByteArray(size = 16) { 42 }
        every {
            android.util.Base64.decode("decrypted", android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)
        } returns decoded

        val result = registrar.requestNonce()

        assertThat(result.isRight()).isTrue()
        val nonce = result.getOrNull()!!
        assertThat(nonce.nonce).isEqualTo("decrypted")
        assertThat(nonce.nonceBytes).isEqualTo(decoded)
        coVerify { nonceDecryptor.decryptNonce("abc") }
    }

    private fun sessionTokens() = SessionTokens(
        accessToken = "access",
        accessTokenExpiresAt = Instant.DISTANT_FUTURE,
        refreshToken = "refresh",
        refreshTokenExpiresAt = Instant.DISTANT_FUTURE,
        walletIds = emptyList(),
    )

    private fun stubHappyPath() {
        coEvery { deviceKeyManager.getPublicKeyEncoded() } returns Some(ByteArray(65))
        coEvery { authApi.requestWalletNonce(any()) } returns nonceSuccess()
        coEvery { nonceDecryptor.decryptNonce("abc") } returns "decrypted"
    }

    private fun nonceSuccess() = ApiResponse.Success(
        data = NonceApiResponse(cipheredNonce = "abc", expiresAt = "2024-01-01T00:00:00Z"),
    )

    private fun tokenSuccess() = ApiResponse.Success(
        data = TokenApiResponse(
            accessToken = "fresh-access",
            accessTokenExpiresAt = "2024-01-01T00:00:00Z",
            refreshToken = "fresh-rt",
            refreshTokenExpiresAt = "2024-02-01T00:00:00Z",
            walletIds = listOf(WALLET_ID),
        ),
    )

    private fun registeredIds(): Set<String> =
        preferencesDataStore.current()[AuthPreferenceKeys.REGISTERED_WALLET_IDS_KEY].orEmpty()

    private fun base64(bytes: ByteArray): String = java.util.Base64.getEncoder().encodeToString(bytes)

    // A prefetched nonce to hand to prepare() in tests that short-circuit before signing.
    private fun walletNonce() = WalletNonce(nonce = "decrypted", nonceBytes = ByteArray(size = 16) { 7 })

    private companion object {
        const val WALLET_ID = "wallet-1"
        const val OTHER_WALLET_ID = "wallet-2"
    }

    /** Minimal in-memory [DataStore] implementation — only the surface area used by tests. */
    private class InMemoryPreferencesDataStore : DataStore<Preferences> {

        private val preferences = MutableStateFlow<Preferences>(mutablePreferencesOf())
        private var readFailure: Throwable? = null

        override val data: Flow<Preferences>
            get() = readFailure?.let { failure -> flow { throw failure } } ?: preferences

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            preferences.value = transform(preferences.value).toMutablePreferences()
            return preferences.value
        }

        fun edit(block: (MutablePreferences) -> Unit) {
            preferences.value = preferences.value.toMutablePreferences().also(block)
        }

        fun current(): Preferences = preferences.value

        fun failReads(failure: Throwable) {
            readFailure = failure
        }

        fun reset() {
            preferences.value = mutablePreferencesOf()
            readFailure = null
        }
    }
}