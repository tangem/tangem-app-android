package com.tangem.store.features.shop.impl

import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.domain.wallets.models.ShopExtraPromoCodes
import com.tangem.domain.wallets.repository.ShopPromoCodesRepository
import com.tangem.store.features.shop.api.ShopPromoCodesFeatureToggles
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.utils.annotations.RemoveWithToggle
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ShopPromoCodesLinkParamsHandlerTest {

    private val shopPromoCodesRepository: ShopPromoCodesRepository = mockk(relaxUnitFun = true)
    private val shopPromoCodesFeatureToggles: ShopPromoCodesFeatureToggles = mockk()

    private val handler = ShopPromoCodesLinkParamsHandler(
        shopPromoCodesRepository = shopPromoCodesRepository,
        shopPromoCodesFeatureToggles = shopPromoCodesFeatureToggles,
        appCoroutineScope = TestAppCoroutineScope(),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(shopPromoCodesRepository, shopPromoCodesFeatureToggles)
        every { shopPromoCodesFeatureToggles.isShopExtraPromoCodesEnabled } returns true
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN sub4 and sub5 values WHEN handle THEN only present codes stored trimmed`(model: HandleModel) = runTest {
        // Act
        handler.handle(deepLink = createDeepLink(extra = model.extra, delivery = model.delivery))

        // Assert
        if (model.expected == null) {
            coVerify(exactly = 0) { shopPromoCodesRepository.saveExtraPromoCodes(any()) }
        } else {
            coVerify(exactly = 1) { shopPromoCodesRepository.saveExtraPromoCodes(model.expected) }
        }
    }

    private fun provideTestModels() = listOf(
        HandleModel(
            extra = "SEEDLESS",
            delivery = "FREESHIP",
            expected = ShopExtraPromoCodes(extra = "SEEDLESS", delivery = "FREESHIP"),
        ),
        HandleModel(extra = " EXTRA5 ", delivery = null, expected = ShopExtraPromoCodes(extra = "EXTRA5")),
        HandleModel(extra = "NULL", delivery = "FREESHIP", expected = ShopExtraPromoCodes(delivery = "FREESHIP")),
        HandleModel(extra = "null", delivery = " ", expected = null),
        HandleModel(extra = "", delivery = null, expected = null),
        HandleModel(extra = null, delivery = null, expected = null),
    )

    @RemoveWithToggle("TWI_1940_SHOP_EXTRA_PROMO_CODES_ENABLED")
    @Test
    fun `GIVEN toggle off WHEN a link carries codes THEN nothing stored`() = runTest {
        // Arrange
        every { shopPromoCodesFeatureToggles.isShopExtraPromoCodesEnabled } returns false

        // Act
        handler.handle(deepLink = createDeepLink(extra = "SEEDLESS", delivery = "FREESHIP"))

        // Assert
        coVerify(exactly = 0) { shopPromoCodesRepository.saveExtraPromoCodes(any()) }
    }

    data class HandleModel(val extra: String?, val delivery: String?, val expected: ShopExtraPromoCodes?)

    private fun createDeepLink(extra: String?, delivery: String?) = AppsFlyerDeepLink(
        deepLinkValue = "referral",
        afDp = null,
        deepLinkSub1 = "GG10",
        deepLinkSub2 = null,
        deepLinkSub3 = null,
        deepLinkSub4 = extra,
        deepLinkSub5 = delivery,
        isDeferred = false,
    )
}