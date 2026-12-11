package com.tangem.features.polymarket.impl.deeplink

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import com.tangem.features.polymarket.api.PolymarketEntrySource
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.features.wallet.WalletFeatureEntry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class PredictionsDeepLinkHandlerTest {

    private val router: Router = mockk(relaxed = true)
    private val predictionsAvailability: PredictionsAvailability = mockk()
    private val getEligibleWallets: GetPolymarketEligibleWalletsUseCase = mockk()
    private val onboardedStore: PolymarketOnboardedStore = mockk()
    private val featureToggles: PolymarketFeatureToggles = mockk()

    private val walletId = UserWalletId("0A0B")
    private val wallet: UserWallet = mockk { every { walletId } returns this@PredictionsDeepLinkHandlerTest.walletId }

    private var stack: List<Route> = emptyList()

    private val handler = PredictionsDeepLinkHandler(
        predictionsAvailability = predictionsAvailability,
        getPolymarketEligibleWallets = getEligibleWallets,
        polymarketOnboardedStore = onboardedStore,
        polymarketFeatureToggles = featureToggles,
    )

    @BeforeEach
    fun setUp() {
        stack = listOf(WalletFeatureEntry)
        every { router.navigate(any(), any()) } answers {
            stack = firstArg<(List<Route>) -> List<Route>>().invoke(stack)
        }
        coEvery { predictionsAvailability.isAvailableForSelectedWallet() } returns true
        coEvery { getEligibleWallets() } returns listOf(wallet)
        coEvery { onboardedStore.isOnboardedSync(any()) } returns false
    }

    @Test
    fun `GIVEN phase two enabled WHEN isEnabled THEN true`() {
        // Arrange
        every { featureToggles.isPolymarketPhaseTwoEnabled } returns true

        // Act
        val actual = handler.isEnabled

        // Assert
        assertThat(actual).isTrue()
    }

    @Test
    fun `GIVEN phase two disabled WHEN isEnabled THEN false`() {
        // Arrange
        every { featureToggles.isPolymarketPhaseTwoEnabled } returns false

        // Act
        val actual = handler.isEnabled

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN no eligible wallets WHEN handle THEN does not navigate or read availability`() = runTest {
        // Arrange
        coEvery { getEligibleWallets() } returns emptyList()

        // Act
        handle()

        // Assert
        verify(exactly = 0) { router.navigate(any(), any()) }
        coVerify(exactly = 0) { predictionsAvailability.isAvailableForSelectedWallet() }
    }

    @Test
    fun `GIVEN onboarded wallet and experiment off WHEN handle THEN appends Polymarket without reading experiment`() =
        runTest {
            // Arrange
            coEvery { onboardedStore.isOnboardedSync(walletId) } returns true
            coEvery { predictionsAvailability.isAvailableForSelectedWallet() } returns false

            // Act
            handle()

            // Assert
            assertThat(stack)
                .containsExactly(WalletFeatureEntry, PolymarketFeatureEntry(entrySource = PolymarketEntrySource.DEEPLINK))
                .inOrder()
            coVerify(exactly = 0) { predictionsAvailability.isAvailableForSelectedWallet() }
        }

    @Test
    fun `GIVEN not onboarded and experiment on WHEN handle THEN appends Polymarket`() = runTest {
        // Arrange
        coEvery { onboardedStore.isOnboardedSync(walletId) } returns false
        coEvery { predictionsAvailability.isAvailableForSelectedWallet() } returns true

        // Act
        handle()

        // Assert
        assertThat(stack)
            .containsExactly(WalletFeatureEntry, PolymarketFeatureEntry(entrySource = PolymarketEntrySource.DEEPLINK))
            .inOrder()
    }

    @Test
    fun `GIVEN not onboarded and experiment off WHEN handle THEN does not navigate`() = runTest {
        // Arrange
        coEvery { onboardedStore.isOnboardedSync(walletId) } returns false
        coEvery { predictionsAvailability.isAvailableForSelectedWallet() } returns false

        // Act
        handle()

        // Assert
        verify(exactly = 0) { router.navigate(any(), any()) }
    }

    @Test
    fun `GIVEN no Polymarket in stack WHEN handle THEN appends Polymarket`() = runTest {
        // Arrange
        stack = listOf(WalletFeatureEntry, OtherScreen)

        // Act
        handle()

        // Assert
        assertThat(stack)
            .containsExactly(WalletFeatureEntry, OtherScreen, PolymarketFeatureEntry(entrySource = PolymarketEntrySource.DEEPLINK))
            .inOrder()
    }

    @Test
    fun `GIVEN Polymarket on top WHEN handle THEN stack is unchanged`() = runTest {
        // Arrange
        val top = PolymarketFeatureEntry(userWalletId = UserWalletId("0102"))
        stack = listOf(WalletFeatureEntry, top)

        // Act
        handle()

        // Assert
        assertThat(stack).containsExactly(WalletFeatureEntry, top).inOrder()
    }

    @Test
    fun `GIVEN Polymarket below another route WHEN handle THEN stack is unchanged`() = runTest {
        // Arrange
        val polymarket = PolymarketFeatureEntry(userWalletId = UserWalletId("0102"))
        stack = listOf(WalletFeatureEntry, polymarket, OtherScreen)

        // Act
        handle()

        // Assert
        assertThat(stack).containsExactly(WalletFeatureEntry, polymarket, OtherScreen).inOrder()
    }

    private fun TestScope.handle() {
        handler.handle(
            DeepLinkRequest(
                uri = mockk<Uri>(),
                queryParams = emptyMap(),
                scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
                isFromOnNewIntent = false,
                router = router,
            ),
        )
    }

    private data object OtherScreen : FeatureEntry
}