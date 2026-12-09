package com.tangem.tap.domain.walletregistration

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.CompletionResult
import com.tangem.common.card.Card
import com.tangem.common.card.CardWallet
import com.tangem.common.card.EllipticCurve
import com.tangem.common.card.FirmwareVersion
import com.tangem.common.core.CardSession
import com.tangem.common.core.TangemSdkError
import com.tangem.operations.read.ReadWalletsListCommand
import com.tangem.operations.read.ReadWalletsListResponse
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ProductType
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.ColdWalletRegistrationOutcome
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.builder.UserWalletIdBuilder
import com.tangem.domain.wallets.hot.HotWalletAccessor
import com.tangem.hot.sdk.exception.RecentBiometryUnavailableException
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.lib.auth.session.AuthError
import com.tangem.lib.auth.session.PreparedWalletRegistration
import com.tangem.lib.auth.session.WalletNonce
import com.tangem.lib.auth.session.WalletRegistrar
import com.tangem.lib.auth.session.WalletRegistrationError
import com.tangem.lib.auth.session.WalletRegistrationResult
import com.tangem.lib.auth.session.WalletSigner
import com.tangem.tap.common.analytics.paramsInterceptor.CardContextInterceptor
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.CardWalletLinked
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.Source
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.WalletRegistrationFailed
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.WalletRegistrationFailed.CardWalletRegistrationFailed
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.WalletRegistrationFailed.Stage
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.WalletRegistrationFailed.WalletType
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class WalletRegistrationLauncherTest {

    private val walletRegistrar: WalletRegistrar = mockk()
    private val mobileSigner: MobileWalletRegistrationSigner = mockk()
    private val coldSigner: ColdWalletRegistrationSigner = mockk()
    private val hotWalletAccessor: HotWalletAccessor = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val cardContextInterceptorFactory: CardContextInterceptor.Factory = mockk()

    private val launcher = WalletRegistrationLauncher(
        walletRegistrar = walletRegistrar,
        mobileSigner = mobileSigner,
        coldSigner = coldSigner,
        hotWalletAccessor = hotWalletAccessor,
        appCoroutineScope = TestAppCoroutineScope(),
        analyticsEventHandler = analyticsEventHandler,
        cardContextInterceptorFactory = cardContextInterceptorFactory,
    )

    @BeforeEach
    fun setup() {
        clearMocks(walletRegistrar, mobileSigner, hotWalletAccessor, analyticsEventHandler, cardContextInterceptorFactory)
        mockkStatic(android.util.Base64::class)
        every { android.util.Base64.encodeToString(any(), any()) } answers {
            java.util.Base64.getEncoder().encodeToString(firstArg())
        }
        every { mobileSigner.signerFor(any()) } returns mockk<WalletSigner>()
        coEvery { walletRegistrar.register(any(), any()) } returns WalletRegistrationResult.Registered.right()
        coEvery { walletRegistrar.hasActiveSession() } returns true
    }

    @AfterEach
    fun teardown() = unmockkAll()

    @Test
    fun `registerMobile registers with the Base64 walletId`() = runTest {
        val walletIdBytes = ByteArray(32) { 5 }
        val slot = slot<String>()
        coEvery { walletRegistrar.register(capture(slot), any()) } returns
            WalletRegistrationResult.Registered.right()

        launcher.registerMobile(hotWallet(walletIdBytes), SOURCE)

        assertThat(slot.captured).isEqualTo(java.util.Base64.getEncoder().encodeToString(walletIdBytes))
    }

    @Test
    fun `retryMobileRegistrations registers only silently-signable hot wallets`() = runTest {
        launcher.retryMobileRegistrations(
            listOf(
                hotWallet(authType = HotWalletId.AuthType.NoPassword), // registered — signs silently
                hotWallet(authType = HotWalletId.AuthType.Password), // skipped — would prompt
                hotWallet(authType = HotWalletId.AuthType.Biometry), // skipped — would prompt
                mockk<UserWallet.Cold>(), // skipped — not a hot wallet
            ),
        )

        coVerify(exactly = 1) { walletRegistrar.register(any(), any()) }
    }

    @Test
    fun `GIVEN NoPassword wallet WHEN registerUnlockedMobileWallet THEN opens it without auth and registers`() =
        runTest {
            // Arrange
            val wallet = hotWallet(authType = HotWalletId.AuthType.NoPassword)
            val hotWalletId = wallet.hotWalletId
            coEvery { walletRegistrar.isRegistered(any()) } returns false
            every { hotWalletAccessor.getContextualUnlock(hotWalletId) } returns null
            coEvery { hotWalletAccessor.unlockContextual(hotWalletId) } returns mockk()

            // Act
            launcher.registerUnlockedMobileWallet(wallet)

            // Assert
            coVerify(exactly = 1) { hotWalletAccessor.unlockContextual(hotWalletId) }
            coVerify(exactly = 0) { hotWalletAccessor.unlockContextualWithRecentBiometry(any()) }
            coVerify(exactly = 1) { walletRegistrar.register(any(), any()) }
            verify(exactly = 1) { hotWalletAccessor.clearContextualUnlock(hotWalletId) }
        }

    @Test
    fun `GIVEN biometric unlock WHEN registerUnlockedMobileWallet THEN reuses it without a prompt and clears context`() =
        runTest {
            // Arrange
            val wallet = hotWallet(authType = HotWalletId.AuthType.Biometry)
            val hotWalletId = wallet.hotWalletId
            coEvery { walletRegistrar.isRegistered(any()) } returns false
            every { hotWalletAccessor.getContextualUnlock(hotWalletId) } returns null
            coEvery { hotWalletAccessor.unlockContextualWithRecentBiometry(hotWalletId) } returns mockk()

            // Act
            launcher.registerUnlockedMobileWallet(wallet)

            // Assert
            coVerify(exactly = 1) { hotWalletAccessor.unlockContextualWithRecentBiometry(hotWalletId) }
            coVerify(exactly = 0) { hotWalletAccessor.unlockContextual(any()) }
            coVerify(exactly = 1) { walletRegistrar.register(any(), any()) }
            verify(exactly = 1) { hotWalletAccessor.clearContextualUnlock(hotWalletId) }
        }

    @Test
    fun `GIVEN unlock auth not reusable WHEN registerUnlockedMobileWallet THEN defers without a prompt`() = runTest {
        // Arrange
        val wallet = hotWallet(authType = HotWalletId.AuthType.Password)
        val hotWalletId = wallet.hotWalletId
        coEvery { walletRegistrar.isRegistered(any()) } returns false
        every { hotWalletAccessor.getContextualUnlock(hotWalletId) } returns null
        coEvery { hotWalletAccessor.unlockContextualWithRecentBiometry(hotWalletId) } throws
            RecentBiometryUnavailableException("Wallet is not biometry-protected")

        // Act
        launcher.registerUnlockedMobileWallet(wallet)

        // Assert
        coVerify(exactly = 0) { hotWalletAccessor.unlockContextual(any()) }
        coVerify(exactly = 0) { walletRegistrar.register(any(), any()) }
        verify(exactly = 1) { hotWalletAccessor.clearContextualUnlock(hotWalletId) }
    }

    @Test
    fun `registerUnlockedMobileWallet skips an already-registered wallet without any auth`() = runTest {
        val wallet = hotWallet(authType = HotWalletId.AuthType.Biometry)
        coEvery { walletRegistrar.isRegistered(any()) } returns true

        launcher.registerUnlockedMobileWallet(wallet)

        coVerify(exactly = 0) { hotWalletAccessor.unlockContextual(any()) }
        coVerify(exactly = 0) { walletRegistrar.register(any(), any()) }
    }

    @Test
    fun `GIVEN no active session WHEN registerUnlockedMobileWallet THEN no auth is asked`() = runTest {
        // Arrange
        val wallet = hotWallet(authType = HotWalletId.AuthType.Biometry)
        coEvery { walletRegistrar.isRegistered(any()) } returns false
        coEvery { walletRegistrar.hasActiveSession() } returns false

        // Act
        launcher.registerUnlockedMobileWallet(wallet)

        // Assert
        coVerify(exactly = 0) { hotWalletAccessor.unlockContextual(any()) }
        coVerify(exactly = 0) { walletRegistrar.register(any(), any()) }
    }

    @Test
    fun `GIVEN entered access code WHEN registerUnlockedMobileWallet THEN context comes from it without a prompt`() =
        runTest {
            // Arrange
            val wallet = hotWallet(authType = HotWalletId.AuthType.Biometry)
            val hotWalletId = wallet.hotWalletId
            val accessCode = HotAuth.Password("111111".toCharArray())
            coEvery { walletRegistrar.isRegistered(any()) } returns false
            every { hotWalletAccessor.getContextualUnlock(hotWalletId) } returns null
            coEvery { hotWalletAccessor.unlockContextual(hotWalletId, accessCode) } returns mockk()

            // Act
            launcher.registerUnlockedMobileWallet(wallet, accessCode)

            // Assert
            coVerify(exactly = 1) { hotWalletAccessor.unlockContextual(hotWalletId, accessCode) }
            coVerify(exactly = 0) { hotWalletAccessor.unlockContextual(hotWalletId) }
            coVerify(exactly = 1) { walletRegistrar.register(any(), any()) }
            verify(exactly = 1) { hotWalletAccessor.clearContextualUnlock(hotWalletId) }
        }

    @Test
    fun `registerUnlockedMobileWallet reuses an existing context and leaves it untouched`() = runTest {
        val wallet = hotWallet(authType = HotWalletId.AuthType.Biometry)
        coEvery { walletRegistrar.isRegistered(any()) } returns false
        every { hotWalletAccessor.getContextualUnlock(wallet.hotWalletId) } returns mockk()

        launcher.registerUnlockedMobileWallet(wallet)

        coVerify(exactly = 1) { walletRegistrar.register(any(), any()) }
        coVerify(exactly = 0) { hotWalletAccessor.unlockContextual(any()) }
        verify(exactly = 0) { hotWalletAccessor.clearContextualUnlock(any<HotWalletId>()) }
    }

    @Test
    fun `GIVEN forced registration without nonce WHEN registerColdInSession THEN drops marker only`() = runTest {
        // Arrange
        stubColdCard()
        coEvery { walletRegistrar.forgetRegistration(any()) } returns Unit.right()

        // Act
        launcher.registerColdInSession(
            session = mockk<CardSession>(),
            card = mockk<Card>(relaxed = true),
            nonce = null,
            source = SOURCE,
            shouldForce = true,
        )

        // Assert
        coVerify(exactly = 1) { walletRegistrar.forgetRegistration(COLD_WALLET_ID_BASE64) }
        coVerify(exactly = 0) { walletRegistrar.prepare(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN forced registration with nonce WHEN registerColdInSession THEN drops marker and prepares forced`() =
        runTest {
            // Arrange
            stubColdCard()
            val nonce = mockk<WalletNonce>()
            coEvery { walletRegistrar.forgetRegistration(any()) } returns Unit.right()
            coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns null.right()

            // Act
            launcher.registerColdInSession(
                session = mockk<CardSession>(),
                card = mockk<Card>(relaxed = true),
                nonce = nonce,
                source = SOURCE,
                shouldForce = true,
            )

            // Assert
            coVerifyOrder {
                walletRegistrar.forgetRegistration(COLD_WALLET_ID_BASE64)
                walletRegistrar.prepare(COLD_WALLET_ID_BASE64, nonce, any(), true)
            }
        }

    @Test
    fun `GIVEN regular registration without nonce WHEN registerColdInSession THEN keeps marker`() = runTest {
        // Arrange
        stubColdCard()

        // Act
        launcher.registerColdInSession(mockk<CardSession>(), mockk<Card>(relaxed = true), null, SOURCE)

        // Assert
        coVerify(exactly = 0) { walletRegistrar.forgetRegistration(any()) }
        coVerify(exactly = 0) { walletRegistrar.prepare(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN twin card WHEN forced registerColdInSession THEN registration is skipped`() = runTest {
        // Arrange
        stubColdCard()
        val card = mockk<Card>(relaxed = true) { every { cardId } returns TWIN_CARD_ID }

        // Act
        launcher.registerColdInSession(mockk<CardSession>(), card, mockk<WalletNonce>(), SOURCE, shouldForce = true)

        // Assert
        coVerify(exactly = 0) { walletRegistrar.forgetRegistration(any()) }
        coVerify(exactly = 0) { walletRegistrar.prepare(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN keyless wallet WHEN registerColdInSession THEN registers the key read from the wallets list`() =
        runTest {
            // Arrange
            val nonce = mockk<WalletNonce>()
            stubWalletsListRead(CompletionResult.Success(walletsListResponse(WALLET_PUBLIC_KEY)))
            every { coldSigner.signerFor(any(), any<CardDTO>()) } returns mockk()
            coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns null.right()

            // Act
            launcher.registerColdInSession(mockk(), v8Card(walletPublicKey = null), nonce, SOURCE)

            // Assert
            val expectedWalletId = UserWalletIdBuilder.walletPublicKey(WALLET_PUBLIC_KEY).value
            val expectedWalletIdBase64 = java.util.Base64.getEncoder().encodeToString(expectedWalletId)
            coVerify(exactly = 1) { walletRegistrar.prepare(expectedWalletIdBase64, nonce, any(), false) }
        }

    @Test
    fun `GIVEN wallets list without the key WHEN registerColdInSession THEN registration is skipped`() = runTest {
        // Arrange
        stubWalletsListRead(CompletionResult.Success(walletsListResponse(walletPublicKey = null)))

        // Act
        launcher.registerColdInSession(mockk(), v8Card(walletPublicKey = null), mockk<WalletNonce>(), SOURCE)

        // Assert
        coVerify(exactly = 0) { walletRegistrar.prepare(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN wallets list read fails WHEN registerColdInSession THEN registration is skipped`() = runTest {
        // Arrange
        stubWalletsListRead(CompletionResult.Failure(TangemSdkError.TagLost()))

        // Act
        launcher.registerColdInSession(mockk(), v8Card(walletPublicKey = null), mockk<WalletNonce>(), SOURCE)

        // Assert
        coVerify(exactly = 0) { walletRegistrar.prepare(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN wallet with a key WHEN registerColdInSession THEN wallets list is not read`() = runTest {
        // Arrange
        stubWalletsListRead(CompletionResult.Success(mockk()))
        every { coldSigner.signerFor(any(), any<CardDTO>()) } returns mockk()
        coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns null.right()

        // Act
        launcher.registerColdInSession(mockk(), v8Card(WALLET_PUBLIC_KEY), mockk<WalletNonce>(), SOURCE)

        // Assert
        verify(exactly = 0) { anyConstructed<ReadWalletsListCommand>().run(any(), any()) }
        coVerify(exactly = 1) { walletRegistrar.prepare(any(), any(), any(), any()) }
    }

    @Test
    fun `prefetchColdNonce returns the registrar nonce`() = runTest {
        val expected = mockk<WalletNonce>()
        coEvery { walletRegistrar.requestNonce() } returns expected.right()

        val nonce = launcher.prefetchColdNonce(SOURCE)

        assertThat(nonce).isEqualTo(expected)
    }

    @Test
    fun `unregister calls registrar with the Base64 walletId`() = runTest {
        val walletIdBytes = ByteArray(32) { 9 }
        val slot = slot<String>()
        coEvery { walletRegistrar.unregister(capture(slot)) } returns Unit.right()

        launcher.unregister(UserWalletId(value = walletIdBytes))

        assertThat(slot.captured).isEqualTo(java.util.Base64.getEncoder().encodeToString(walletIdBytes))
    }

    @Test
    fun `GIVEN register fails WHEN registerMobile THEN failure is reported to analytics`() = runTest {
        // Arrange
        val error = WalletRegistrationError.Api(AuthError.NetworkError)
        coEvery { walletRegistrar.register(any(), any()) } returns error.left()

        // Act
        launcher.registerMobile(hotWallet(), SOURCE)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                WalletRegistrationFailed(WalletType.Mobile, Stage.Register, error.toString(), SOURCE),
            )
        }
    }

    @ParameterizedTest
    @EnumSource(WalletRegistrationResult::class)
    fun `GIVEN register succeeds WHEN registerMobile THEN only a new link is reported to analytics`(
        result: WalletRegistrationResult,
    ) = runTest {
        // Arrange
        coEvery { walletRegistrar.register(any(), any()) } returns result.right()

        // Act
        launcher.registerMobile(hotWallet(), SOURCE)

        // Assert
        val expectedCount = if (result == WalletRegistrationResult.Registered) 1 else 0
        verify(exactly = expectedCount) { analyticsEventHandler.send(BackendAuthAnalyticsEvent.WalletLinked(SOURCE)) }
    }

    @Test
    fun `GIVEN NoPassword wallet WHEN retryMobileRegistrations THEN the link is reported with App Launch`() = runTest {
        // Act
        launcher.retryMobileRegistrations(listOf(hotWallet(authType = HotWalletId.AuthType.NoPassword)))

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(BackendAuthAnalyticsEvent.WalletLinked(Source.AppLaunch))
        }
    }

    @Test
    fun `GIVEN unlocked wallet WHEN registerUnlockedMobileWallet THEN the link is reported with Unlock`() = runTest {
        // Arrange
        val wallet = hotWallet(authType = HotWalletId.AuthType.NoPassword)
        val hotWalletId = wallet.hotWalletId
        coEvery { walletRegistrar.isRegistered(any()) } returns false
        every { hotWalletAccessor.getContextualUnlock(hotWalletId) } returns null
        coEvery { hotWalletAccessor.unlockContextual(hotWalletId) } returns mockk()

        // Act
        launcher.registerUnlockedMobileWallet(wallet)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(BackendAuthAnalyticsEvent.WalletLinked(Source.Unlock))
        }
    }

    @Test
    fun `GIVEN register throws WHEN registerMobile THEN failure is reported to analytics`() = runTest {
        // Arrange
        val exception = IllegalStateException("boom")
        coEvery { walletRegistrar.register(any(), any()) } throws exception

        // Act
        launcher.registerMobile(hotWallet(), SOURCE)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                WalletRegistrationFailed(WalletType.Mobile, Stage.Register, exception.toString(), SOURCE),
            )
        }
    }

    @Test
    fun `GIVEN nonce request fails WHEN prefetchColdNonce THEN failure is reported to analytics`() = runTest {
        // Arrange
        val error = WalletRegistrationError.NoActiveSession
        coEvery { walletRegistrar.requestNonce() } returns error.left()

        // Act
        launcher.prefetchColdNonce(SOURCE)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(WalletRegistrationFailed(WalletType.Cold, Stage.Nonce, error.toString(), SOURCE))
        }
    }

    @Test
    fun `GIVEN nonce slower than the budget WHEN prefetchColdNonce THEN timeout is reported to analytics`() = runTest {
        // Arrange
        coEvery { walletRegistrar.requestNonce() } coAnswers {
            delay(timeMillis = 30_000)
            mockk<WalletNonce>().right()
        }

        // Act
        val nonce = launcher.prefetchColdNonce(SOURCE)

        // Assert
        assertThat(nonce).isNull()
        verify(exactly = 1) {
            analyticsEventHandler.send(WalletRegistrationFailed(WalletType.Cold, Stage.Nonce, "Timeout", SOURCE))
        }
    }

    @Test
    fun `GIVEN prepare fails WHEN registerColdInSession THEN failure is reported to analytics`() = runTest {
        // Arrange
        stubColdCard()
        val error = WalletRegistrationError.SigningFailed(IllegalStateException("tag lost"))
        coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns error.left()

        // Act
        launcher.registerColdInSession(mockk<CardSession>(), mockk<Card>(relaxed = true), mockk<WalletNonce>(), SOURCE)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                WalletRegistrationFailed(WalletType.Cold, Stage.Prepare, error.toString(), SOURCE),
            )
        }
    }

    @ParameterizedTest
    @MethodSource("provideOutcomeModels")
    fun `GIVEN a registration result WHEN registerColdInSession THEN the outcome reports it`(
        model: OutcomeModel,
    ) = runTest {
        // Arrange
        stubColdCard()
        val outcome = CompletableDeferred<ColdWalletRegistrationOutcome>()
        coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns model.prepare
        coEvery { walletRegistrar.submit(any()) } answers { model.submit() }

        // Act
        launcher.registerColdInSession(
            session = mockk<CardSession>(),
            card = mockk<Card>(relaxed = true),
            nonce = mockk<WalletNonce>(),
            source = SOURCE,
            outcome = outcome,
        )

        // Assert
        assertThat(outcome.await()).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN no nonce WHEN registerColdInSession THEN the outcome is Skipped`() = runTest {
        // Arrange
        stubColdCard()
        val outcome = CompletableDeferred<ColdWalletRegistrationOutcome>()

        // Act
        launcher.registerColdInSession(mockk<CardSession>(), mockk<Card>(relaxed = true), null, SOURCE, outcome = outcome)

        // Assert
        assertThat(outcome.await()).isEqualTo(ColdWalletRegistrationOutcome.Skipped)
        coVerify(exactly = 0) { walletRegistrar.prepare(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN twin card WHEN registerColdInSession THEN the outcome is Skipped`() = runTest {
        // Arrange
        stubColdCard()
        val outcome = CompletableDeferred<ColdWalletRegistrationOutcome>()
        val card = mockk<Card>(relaxed = true) { every { cardId } returns TWIN_CARD_ID }

        // Act
        launcher.registerColdInSession(mockk<CardSession>(), card, mockk<WalletNonce>(), SOURCE, outcome = outcome)

        // Assert
        assertThat(outcome.await()).isEqualTo(ColdWalletRegistrationOutcome.Skipped)
    }

    private fun provideOutcomeModels(): List<OutcomeModel> {
        val prepared = mockk<PreparedWalletRegistration>()
        val prepareError = WalletRegistrationError.SigningFailed(IllegalStateException("tag lost"))
        val submitError = WalletRegistrationError.Api(AuthError.NetworkError)
        val thrown = IllegalStateException("boom")
        return listOf(
            OutcomeModel(
                prepare = prepareError.left(),
                expected = ColdWalletRegistrationOutcome.Failed(reason = prepareError.toString()),
            ),
            OutcomeModel(prepare = null.right(), expected = ColdWalletRegistrationOutcome.Registered),
            OutcomeModel(
                prepare = prepared.right(),
                submit = { WalletRegistrationResult.Registered.right() },
                expected = ColdWalletRegistrationOutcome.Registered,
            ),
            OutcomeModel(
                prepare = prepared.right(),
                submit = { WalletRegistrationResult.AlreadyRegistered.right() },
                expected = ColdWalletRegistrationOutcome.Registered,
            ),
            OutcomeModel(
                prepare = prepared.right(),
                submit = { submitError.left() },
                expected = ColdWalletRegistrationOutcome.Failed(reason = submitError.toString()),
            ),
            OutcomeModel(
                prepare = prepared.right(),
                submit = { throw thrown },
                expected = ColdWalletRegistrationOutcome.Failed(reason = thrown.toString()),
            ),
            OutcomeModel(
                prepare = prepared.right(),
                submit = { throw CancellationException("cancelled") },
                expected = ColdWalletRegistrationOutcome.Skipped,
            ),
        )
    }

    data class OutcomeModel(
        val prepare: Either<WalletRegistrationError, PreparedWalletRegistration?>,
        val submit: () -> Either<WalletRegistrationError, WalletRegistrationResult> = { error("Not submitted") },
        val expected: ColdWalletRegistrationOutcome,
    )

    @Test
    fun `GIVEN submit fails WHEN registerColdInSession THEN failure is reported to analytics`() = runTest {
        // Arrange
        stubColdCard()
        val prepared = mockk<PreparedWalletRegistration>()
        val error = WalletRegistrationError.Api(AuthError.NetworkError)
        coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns prepared.right()
        coEvery { walletRegistrar.submit(prepared) } returns error.left()

        // Act
        launcher.registerColdInSession(mockk<CardSession>(), mockk<Card>(relaxed = true), mockk<WalletNonce>(), SOURCE)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                WalletRegistrationFailed(WalletType.Cold, Stage.Submit, error.toString(), SOURCE),
            )
        }
    }

    @Test
    fun `GIVEN submit succeeds WHEN registerColdInSession THEN the link is reported to analytics`() = runTest {
        // Arrange
        stubColdCard()
        val prepared = mockk<PreparedWalletRegistration>()
        coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns prepared.right()
        coEvery { walletRegistrar.submit(prepared) } returns WalletRegistrationResult.Registered.right()

        // Act
        launcher.registerColdInSession(mockk<CardSession>(), mockk<Card>(relaxed = true), mockk<WalletNonce>(), SOURCE)

        // Assert
        coVerify(exactly = 1) { walletRegistrar.submit(prepared) }
        verify(exactly = 1) { analyticsEventHandler.send(BackendAuthAnalyticsEvent.WalletLinked(SOURCE)) }
        verify(exactly = 0) { analyticsEventHandler.send(any<WalletRegistrationFailed>()) }
    }

    @Test
    fun `GIVEN server already knows the wallet WHEN registerColdInSession THEN nothing is reported to analytics`() =
        runTest {
            // Arrange
            stubColdCard()
            val prepared = mockk<PreparedWalletRegistration>()
            coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns prepared.right()
            coEvery { walletRegistrar.submit(prepared) } returns WalletRegistrationResult.AlreadyRegistered.right()

            // Act
            launcher.registerColdInSession(
                mockk<CardSession>(),
                mockk<Card>(relaxed = true),
                mockk<WalletNonce>(),
                SOURCE,
            )

            // Assert
            coVerify(exactly = 1) { walletRegistrar.submit(prepared) }
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

    @Test
    fun `GIVEN wallet already registered WHEN registerColdInSession THEN nothing is reported to analytics`() = runTest {
        // Arrange
        stubColdCard()
        coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns null.right()

        // Act
        launcher.registerColdInSession(mockk<CardSession>(), mockk<Card>(relaxed = true), mockk<WalletNonce>(), SOURCE)

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN known card context WHEN submit succeeds THEN the link carries the card params`() = runTest {
        // Arrange
        stubColdCard()
        val scanResponse = mockk<ScanResponse>()
        stubCardParams()
        val prepared = mockk<PreparedWalletRegistration>()
        coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns prepared.right()
        coEvery { walletRegistrar.submit(prepared) } returns WalletRegistrationResult.Registered.right()

        // Act
        launcher.registerColdInSession(
            session = mockk(),
            card = mockk(relaxed = true),
            nonce = mockk(),
            source = SOURCE,
            cardContext = ColdRegistrationCardContext.Known(scanResponse),
        )

        // Assert
        verify(exactly = 1) { cardContextInterceptorFactory.create(scanResponse) }
        verify(exactly = 1) { analyticsEventHandler.send(CardWalletLinked(SOURCE, CARD_PARAMS)) }
    }

    @Test
    fun `GIVEN known card context WHEN prepare fails THEN the failure carries the card params`() = runTest {
        // Arrange
        stubColdCard()
        stubCardParams()
        val error = WalletRegistrationError.SigningFailed(IllegalStateException("tag lost"))
        coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns error.left()

        // Act
        launcher.registerColdInSession(
            session = mockk(),
            card = mockk(relaxed = true),
            nonce = mockk(),
            source = SOURCE,
            cardContext = ColdRegistrationCardContext.Known(mockk()),
        )

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                CardWalletRegistrationFailed(Stage.Prepare, error.toString(), SOURCE, CARD_PARAMS),
            )
        }
    }

    @Test
    fun `GIVEN session card context WHEN registerColdInSession THEN the params come from the session card`() =
        runTest {
            // Arrange
            stubColdCard()
            val scanResponse = slot<ScanResponse>()
            stubCardParams(scanResponse)
            coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns null.right()
            val card = mockk<Card>(relaxed = true) { every { batchId } returns RING_BATCH_ID }

            // Act
            launcher.registerColdInSession(
                session = mockk(relaxed = true),
                card = card,
                nonce = mockk(),
                source = SOURCE,
                cardContext = ColdRegistrationCardContext.SessionCard,
            )

            // Assert
            assertThat(scanResponse.captured.card.batchId).isEqualTo(RING_BATCH_ID)
            assertThat(scanResponse.captured.productType).isEqualTo(ProductType.Ring)
        }

    @Test
    fun `GIVEN selected wallet context WHEN submit succeeds THEN the link leaves the params to the selected wallet`() =
        runTest {
            // Arrange
            stubColdCard()
            val prepared = mockk<PreparedWalletRegistration>()
            coEvery { walletRegistrar.prepare(any(), any(), any(), any()) } returns prepared.right()
            coEvery { walletRegistrar.submit(prepared) } returns WalletRegistrationResult.Registered.right()

            // Act
            launcher.registerColdInSession(mockk(), mockk(relaxed = true), mockk(), SOURCE)

            // Assert
            verify(exactly = 0) { cardContextInterceptorFactory.create(any()) }
            verify(exactly = 0) { analyticsEventHandler.send(any<CardWalletLinked>()) }
        }

    private fun stubCardParams(scanResponse: io.mockk.CapturingSlot<ScanResponse> = slot()) {
        every { cardContextInterceptorFactory.create(capture(scanResponse)) } returns mockk {
            every { intercept(any()) } answers { firstArg<MutableMap<String, String>>().putAll(CARD_PARAMS) }
        }
    }

    private fun hotWallet(
        walletIdValue: ByteArray = ByteArray(32) { 1 },
        authType: HotWalletId.AuthType = HotWalletId.AuthType.NoPassword,
    ): UserWallet.Hot {
        val hotWalletId = mockk<HotWalletId> { every { this@mockk.authType } returns authType }
        val wallet = mockk<UserWallet.Hot>()
        every { wallet.walletId } returns UserWalletId(value = walletIdValue)
        every { wallet.hotWalletId } returns hotWalletId
        return wallet
    }

    private fun stubColdCard() {
        mockkObject(UserWalletIdBuilder.Companion)
        val walletIdBuilder = mockk<UserWalletIdBuilder> {
            every { build() } returns UserWalletId(value = COLD_WALLET_ID)
        }
        every { UserWalletIdBuilder.card(any<CardDTO>()) } returns walletIdBuilder
        every { coldSigner.signerFor(any(), any<CardDTO>()) } returns mockk()
    }

    private fun v8Card(walletPublicKey: ByteArray?): Card = v8Card(listOf(cardWallet(walletPublicKey)))

    private fun v8Card(cardWallets: List<CardWallet>): Card = mockk(relaxed = true) {
        every { cardId } returns V8_CARD_ID
        every { firmwareVersion } returns FirmwareVersion.v8
        every { wallets } returns cardWallets
        every { setWallets(any()) } answers { v8Card(firstArg<List<CardWallet>>()) }
    }

    private fun cardWallet(walletPublicKey: ByteArray?): CardWallet = mockk(relaxed = true) {
        every { publicKey } returns walletPublicKey
        every { curve } returns EllipticCurve.Secp256k1
    }

    private fun walletsListResponse(walletPublicKey: ByteArray?): ReadWalletsListResponse = mockk {
        every { wallets } returns listOf(cardWallet(walletPublicKey))
    }

    private fun stubWalletsListRead(result: CompletionResult<ReadWalletsListResponse>) {
        mockkConstructor(ReadWalletsListCommand::class)
        every { anyConstructed<ReadWalletsListCommand>().run(any(), any()) } answers {
            secondArg<(CompletionResult<ReadWalletsListResponse>) -> Unit>().invoke(result)
        }
    }

    private companion object {
        val COLD_WALLET_ID = ByteArray(32) { 3 }
        val WALLET_PUBLIC_KEY = ByteArray(33) { 2 }
        const val V8_CARD_ID = "DD00000000000019"
        val COLD_WALLET_ID_BASE64: String = java.util.Base64.getEncoder().encodeToString(COLD_WALLET_ID)
        const val TWIN_CARD_ID = "CB61000000000001"
        val SOURCE = Source.Scan
        val CARD_PARAMS = mapOf("Batch" to "AC01", "Product Type" to "Wallet")
        const val RING_BATCH_ID = "BA01"
    }
}