package com.tangem.store.features.shop.impl

import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.domain.wallets.models.ShopExtraPromoCodes
import com.tangem.domain.wallets.repository.ShopPromoCodesRepository
import com.tangem.store.features.shop.api.ShopFeatureToggles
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
    private val shopFeatureToggles: ShopFeatureToggles = mockk()

    private val handler = ShopPromoCodesLinkParamsHandler(
        shopPromoCodesRepository = shopPromoCodesRepository,
        shopFeatureToggles = shopFeatureToggles,
        appCoroutineScope = TestAppCoroutineScope(),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(shopPromoCodesRepository, shopFeatureToggles)
        every { shopFeatureToggles.isExtraPromoCodesEnabled } returns true
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN any link with sub4 and sub5 WHEN handle THEN present codes stored trimmed`(model: HandleModel) {
        // Act
        handler.handle(
            deepLink = createDeepLink(
                deepLinkValue = model.deepLinkValue,
                refcode = model.refcode,
                extra = model.extra,
                delivery = model.delivery,
            ),
        )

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
        HandleModel(
            deepLinkValue = null,
            refcode = null,
            extra = "SEEDLESS",
            delivery = null,
            expected = ShopExtraPromoCodes(extra = "SEEDLESS"),
        ),
        HandleModel(
            deepLinkValue = "tpay_mobileonboard",
            refcode = null,
            extra = null,
            delivery = "FREESHIP",
            expected = ShopExtraPromoCodes(delivery = "FREESHIP"),
        ),
    )

    @RemoveWithToggle("TWI_1940_SHOP_EXTRA_PROMO_CODES_ENABLED")
    @Test
    fun `GIVEN toggle off WHEN a link carries codes THEN nothing stored`() = runTest {
        // Arrange
        every { shopFeatureToggles.isExtraPromoCodesEnabled } returns false

        // Act
        handler.handle(deepLink = createDeepLink(extra = "SEEDLESS", delivery = "FREESHIP"))

        // Assert
        coVerify(exactly = 0) { shopPromoCodesRepository.saveExtraPromoCodes(any()) }
    }

    data class HandleModel(
        val deepLinkValue: String? = "referral",
        val refcode: String? = "GG10",
        val extra: String?,
        val delivery: String?,
        val expected: ShopExtraPromoCodes?,
    )

    private fun createDeepLink(
        deepLinkValue: String? = "referral",
        refcode: String? = "GG10",
        extra: String?,
        delivery: String?,
    ) = AppsFlyerDeepLink(
        deepLinkValue = deepLinkValue,
        afDp = null,
        deepLinkSub1 = refcode,
        deepLinkSub2 = null,
        deepLinkSub3 = null,
        deepLinkSub4 = extra,
        deepLinkSub5 = delivery,
        isDeferred = false,
    )
}