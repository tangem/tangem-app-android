package com.tangem.features.polymarket.impl.deeplink

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.navigation.Route
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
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
    private val featureToggles: PolymarketFeatureToggles = mockk()

    private var stack: List<Route> = emptyList()

    private val handler = PredictionsDeepLinkHandler(
        predictionsAvailability = predictionsAvailability,
        getPolymarketEligibleWallets = getEligibleWallets,
        polymarketFeatureToggles = featureToggles,
    )

    @BeforeEach
    fun setUp() {
        stack = listOf(WalletFeatureEntry)
        every { router.navigate(any(), any()) } answers {
            stack = firstArg<(List<Route>) -> List<Route>>().invoke(stack)
        }
        coEvery { predictionsAvailability.isAvailable() } returns true
        coEvery { getEligibleWallets() } returns listOf(mockk<UserWallet>())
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
    fun `GIVEN available and one eligible wallet WHEN handle THEN appends Polymarket route`() = runTest {
        // Act
        handle()

        // Assert
        assertThat(stack).containsExactly(WalletFeatureEntry, PolymarketFeatureEntry()).inOrder()
    }

    @Test
    fun `GIVEN available and several eligible wallets WHEN handle THEN appends Polymarket route`() = runTest {
        // Arrange
        coEvery { getEligibleWallets() } returns List(3) { mockk<UserWallet>() }

        // Act
        handle()

        // Assert
        assertThat(stack).containsExactly(WalletFeatureEntry, PolymarketFeatureEntry()).inOrder()
    }

    @Test
    fun `GIVEN no eligible wallets WHEN handle THEN does not navigate`() = runTest {
        // Arrange
        coEvery { getEligibleWallets() } returns emptyList()

        // Act
        handle()

        // Assert
        verify(exactly = 0) { router.navigate(any(), any()) }
    }

    @Test
    fun `GIVEN not available WHEN handle THEN does not navigate or query wallets`() = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returns false

        // Act
        handle()

        // Assert
        verify(exactly = 0) { router.navigate(any(), any()) }
        coVerify(exactly = 0) { getEligibleWallets() }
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
    fun `GIVEN root route above Polymarket WHEN handle THEN pops back to Polymarket`() = runTest {
        // Arrange
        stack = listOf(
            WalletFeatureEntry,
            PolymarketFeatureEntry(),
            OtherScreen,
        )

        // Act
        handle()

        // Assert
        assertThat(stack).containsExactly(WalletFeatureEntry, PolymarketFeatureEntry()).inOrder()
    }

    @Test
    fun `GIVEN wallet Polymarket below another route WHEN handle THEN pops back to that Polymarket`() = runTest {
        // Arrange
        val polymarket = PolymarketFeatureEntry(userWalletId = UserWalletId("0102"))
        stack = listOf(WalletFeatureEntry, polymarket, OtherScreen)

        // Act
        handle()

        // Assert
        assertThat(stack).containsExactly(WalletFeatureEntry, polymarket).inOrder()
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