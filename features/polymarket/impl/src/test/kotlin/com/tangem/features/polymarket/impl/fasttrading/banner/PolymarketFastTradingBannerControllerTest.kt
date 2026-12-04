package com.tangem.features.polymarket.impl.fasttrading.banner

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.Router
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBanner
import com.tangem.features.polymarket.impl.fasttrading.banner.ui.PolymarketFastTradingBannerUM
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketFastTradingBannerControllerTest {

    private val router: Router = mockk(relaxed = true)

    @Test
    fun `GIVEN fast orders off WHEN resumed THEN no banner AND fast trading is neither observed nor refreshed`() =
        runTest {
            // Arrange
            val fake = FakeFastTradingBanner(isFastOrdersEnabled = false)
            fake.banner.value = PolymarketFastTradingBanner.Activate
            val controller = createController(fake)

            // Act
            controller.resume()
            runCurrent()

            // Assert
            assertThat(controller.banner.value).isNull()
            verify(exactly = 0) { fake.observe(any(), any(), any()) }
            coVerify(exactly = 0) { fake.refresh(any()) }
        }

    @Test
    fun `GIVEN fast orders on WHEN refreshed THEN fast trading is refreshed for the wallet`() = runTest {
        // Arrange
        val fake = FakeFastTradingBanner()
        val controller = createController(fake)

        // Act
        controller.refresh()

        // Assert
        coVerify(exactly = 1) { fake.refresh(WALLET_ID) }
    }

    @Test
    fun `GIVEN no unknown signers review WHEN unknown signers banner emitted THEN no banner is shown`() = runTest {
        // Arrange
        val fake = FakeFastTradingBanner()
        val controller = createController(fake, onUnknownSignersReview = null)
        controller.subscribe()

        // Act
        fake.banner.value = PolymarketFastTradingBanner.UnknownSigners
        runCurrent()

        // Assert
        assertThat(controller.banner.value).isNull()
        verify(exactly = 1) { fake.observe(WALLET_ID, any(), includesUnknownSigners = false) }
    }

    @Test
    fun `GIVEN a hot wallet WHEN extend banner emitted THEN it carries days left and the hot wallet`() = runTest {
        // Arrange
        val fake = FakeFastTradingBanner()
        every { fake.getUserWallet(WALLET_ID) } returns mockk<UserWallet.Hot>().right()
        val controller = createController(fake)
        controller.subscribe()

        // Act
        fake.banner.value = PolymarketFastTradingBanner.Extend(daysLeft = 3)
        runCurrent()

        // Assert
        val extend = controller.banner.value as PolymarketFastTradingBannerUM.Extend
        assertThat(extend.daysLeft to extend.isHotWallet).isEqualTo(3 to true)
        verify(exactly = 1) { fake.observe(WALLET_ID, any(), includesUnknownSigners = true) }
    }

    @Test
    fun `GIVEN a cold wallet WHEN activate banner emitted THEN it carries no hot wallet`() = runTest {
        // Arrange
        val fake = FakeFastTradingBanner()
        every { fake.getUserWallet(WALLET_ID) } returns mockk<UserWallet.Cold>().right()
        val controller = createController(fake)
        controller.subscribe()

        // Act
        fake.banner.value = PolymarketFastTradingBanner.Activate
        runCurrent()

        // Assert
        val activate = controller.banner.value as PolymarketFastTradingBannerUM.Activate
        assertThat(activate.isHotWallet).isFalse()
    }

    private fun TestScope.createController(
        fake: FakeFastTradingBanner,
        onUnknownSignersReview: (() -> Unit)? = {},
    ) = fake.factory(createTestingCoroutineDispatcherProvider()).create(
        scope = backgroundScope,
        userWalletId = WALLET_ID,
        router = router,
        onUnknownSignersReview = onUnknownSignersReview,
    )

    private companion object {
        val WALLET_ID = UserWalletId("022")
    }
}