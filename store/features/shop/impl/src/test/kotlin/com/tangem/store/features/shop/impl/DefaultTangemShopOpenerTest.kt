package com.tangem.store.features.shop.impl

import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.url.TrackedUrlOpener
import com.tangem.core.navigation.url.TrackedUrlOpener.PageLoadResult
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.wallets.models.ShopExtraPromoCodes
import com.tangem.domain.wallets.repository.ShopPromoCodesRepository
import com.tangem.domain.wallets.usecase.GenerateBuyTangemCardLinkUseCase
import com.tangem.domain.wallets.usecase.TangemShopOpener.Source
import com.tangem.store.features.shop.api.ShopFeatureToggles
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.utils.annotations.RemoveWithToggle
import io.mockk.MockKMatcherScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultTangemShopOpenerTest {

    private val generateBuyTangemCardLinkUseCase: GenerateBuyTangemCardLinkUseCase = mockk()
    private val shopPromoCodesRepository: ShopPromoCodesRepository = mockk(relaxUnitFun = true)
    private val urlOpener: UrlOpener = mockk(relaxUnitFun = true)
    private val trackedUrlOpener: TrackedUrlOpener = mockk()
    private val shopFeatureToggles: ShopFeatureToggles = mockk()

    private val opener = DefaultTangemShopOpener(
        generateBuyTangemCardLinkUseCase = generateBuyTangemCardLinkUseCase,
        shopPromoCodesRepository = shopPromoCodesRepository,
        urlOpener = urlOpener,
        trackedUrlOpener = trackedUrlOpener,
        shopFeatureToggles = shopFeatureToggles,
        appCoroutineScope = TestAppCoroutineScope(),
    )

    private val onPageLoadResult = slot<(PageLoadResult) -> Unit>()

    @BeforeEach
    fun setUp() {
        clearMocks(
            generateBuyTangemCardLinkUseCase,
            shopPromoCodesRepository,
            urlOpener,
            trackedUrlOpener,
            shopFeatureToggles,
        )
        onPageLoadResult.clear()
        every { shopFeatureToggles.isExtraPromoCodesEnabled } returns true
        coEvery { generateBuyTangemCardLinkUseCase(Source.Settings, any()) } returns URL
    }

    @Test
    fun `GIVEN no extra codes WHEN open THEN the shop opens untracked with the link of that source`() = runTest {
        // Arrange
        coEvery { shopPromoCodesRepository.getExtraPromoCodes() } returns ShopExtraPromoCodes()
        coEvery { generateBuyTangemCardLinkUseCase(Source.Welcome, ShopExtraPromoCodes()) } returns WELCOME_URL

        // Act
        val isOpened = opener.open(Source.Welcome)

        // Assert
        assertThat(isOpened).isTrue()
        verify(exactly = 1) { urlOpener.openUrl(WELCOME_URL) }
        coVerify(exactly = 0) { trackedUrlOpener.open(any(), any()) }
    }

    @Test
    fun `GIVEN extra codes WHEN the page loads THEN the sent codes are removed`() = runTest {
        // Arrange
        coEvery { shopPromoCodesRepository.getExtraPromoCodes() } returns EXTRA_CODES
        coEvery { trackedUrlOpener.open(trackedShopUrl(), capture(onPageLoadResult)) } returns true
        opener.open(Source.Settings)

        // Act
        onPageLoadResult.captured(PageLoadResult.Loaded)

        // Assert
        coVerify(exactly = 1) { generateBuyTangemCardLinkUseCase(Source.Settings, EXTRA_CODES) }
        coVerify(exactly = 1) { shopPromoCodesRepository.removeExtraPromoCodes(EXTRA_CODES) }
        verify(exactly = 0) { urlOpener.openUrl(any()) }
    }

    @Test
    fun `GIVEN extra codes WHEN the tab is left before the load THEN the codes are kept`() = runTest {
        // Arrange
        coEvery { shopPromoCodesRepository.getExtraPromoCodes() } returns EXTRA_CODES
        coEvery { trackedUrlOpener.open(trackedShopUrl(), capture(onPageLoadResult)) } returns true
        opener.open(Source.Settings)

        // Act
        onPageLoadResult.captured(PageLoadResult.LeftBeforeLoad)

        // Assert
        coVerify(exactly = 0) { shopPromoCodesRepository.removeExtraPromoCodes(any()) }
    }

    @Test
    fun `GIVEN extra codes and no load tracking WHEN open THEN the shop opens and the codes are removed`() = runTest {
        // Arrange
        coEvery { shopPromoCodesRepository.getExtraPromoCodes() } returns EXTRA_CODES
        coEvery { trackedUrlOpener.open(trackedShopUrl(), any()) } returns false

        // Act
        val isOpened = opener.open(Source.Settings)

        // Assert
        assertThat(isOpened).isTrue()
        coVerifyOrder {
            urlOpener.openUrl(URL)
            shopPromoCodesRepository.removeExtraPromoCodes(EXTRA_CODES)
        }
    }

    @Test
    fun `GIVEN extra codes WHEN open twice THEN each tracked opening gets its own uncached link`() = runTest {
        // Arrange
        coEvery { shopPromoCodesRepository.getExtraPromoCodes() } returns EXTRA_CODES
        val openedUrls = mutableListOf<String>()
        coEvery { trackedUrlOpener.open(capture(openedUrls), any()) } returns true

        // Act
        opener.open(Source.Settings)
        opener.open(Source.Settings)

        // Assert
        assertThat(openedUrls).hasSize(2)
        assertThat(openedUrls).containsNoDuplicates()
        openedUrls.forEach { url -> assertThat(url).startsWith(TRACKED_URL_PREFIX) }
    }

    @Test
    fun `GIVEN the link fails to build WHEN open THEN nothing opens and false returned`() = runTest {
        // Arrange
        coEvery { shopPromoCodesRepository.getExtraPromoCodes() } returns ShopExtraPromoCodes()
        coEvery { generateBuyTangemCardLinkUseCase(Source.Settings, any()) } throws IllegalStateException("broken")

        // Act
        val isOpened = opener.open(Source.Settings)

        // Assert
        assertThat(isOpened).isFalse()
        verify(exactly = 0) { urlOpener.openUrl(any()) }
    }

    @RemoveWithToggle("TWI_1940_SHOP_EXTRA_PROMO_CODES_ENABLED")
    @Test
    fun `GIVEN toggle off and stored codes WHEN open THEN the shop opens untracked without them`() = runTest {
        // Arrange
        every { shopFeatureToggles.isExtraPromoCodesEnabled } returns false
        coEvery { shopPromoCodesRepository.getExtraPromoCodes() } returns EXTRA_CODES

        // Act
        val isOpened = opener.open(Source.Settings)

        // Assert
        assertThat(isOpened).isTrue()
        coVerify(exactly = 0) { shopPromoCodesRepository.getExtraPromoCodes() }
        coVerify(exactly = 1) { generateBuyTangemCardLinkUseCase(Source.Settings, ShopExtraPromoCodes()) }
        verify(exactly = 1) { urlOpener.openUrl(URL) }
        coVerify(exactly = 0) { trackedUrlOpener.open(any(), any()) }
    }

    @Test
    fun `GIVEN the stored codes fail to read WHEN open THEN nothing opens and false returned`() = runTest {
        // Arrange
        coEvery { shopPromoCodesRepository.getExtraPromoCodes() } throws IllegalStateException("corrupted")

        // Act
        val isOpened = opener.open(Source.Settings)

        // Assert
        assertThat(isOpened).isFalse()
        verify(exactly = 0) { urlOpener.openUrl(any()) }
        coVerify(exactly = 0) { trackedUrlOpener.open(any(), any()) }
    }

    @Test
    fun `GIVEN an opening waits for the browser WHEN open again THEN only one tab is launched`() = runTest {
        // Arrange
        val browserReady = CompletableDeferred<Unit>()
        coEvery { shopPromoCodesRepository.getExtraPromoCodes() } returns EXTRA_CODES
        coEvery { trackedUrlOpener.open(trackedShopUrl(), any()) } coAnswers {
            browserReady.await()
            true
        }
        val firstOpening = launch { opener.open(Source.Settings) }
        runCurrent()

        // Act
        val isOpened = opener.open(Source.Settings)
        browserReady.complete(Unit)
        firstOpening.join()

        // Assert
        assertThat(isOpened).isTrue()
        coVerify(exactly = 1) { trackedUrlOpener.open(any(), any()) }
        verify(exactly = 0) { urlOpener.openUrl(any()) }
    }

    private fun MockKMatcherScope.trackedShopUrl(): String = match { it.startsWith(TRACKED_URL_PREFIX) }

    private companion object {
        const val URL = "https://buy.tangem.com/en?utm_source=tangem-app&promocode=GG10,SEEDLESS,FREESHIP"
        const val TRACKED_URL_PREFIX = "$URL&nocache="
        const val WELCOME_URL = "https://buy.tangem.com/en?utm_source=tangem-app&utm_campaign=welcome-en&"
        val EXTRA_CODES = ShopExtraPromoCodes(extra = "SEEDLESS", delivery = "FREESHIP")
    }
}