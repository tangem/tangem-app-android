package com.tangem.domain.wallets.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.common.TangemSiteUrlBuilder
import com.tangem.domain.wallets.models.ShopExtraPromoCodes
import com.tangem.domain.wallets.repository.WalletsPromoRepository
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.SupportedLanguages
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GenerateBuyTangemCardLinkUseCaseTest {

    private val walletsPromoRepository: WalletsPromoRepository = mockk()
    private val tangemSiteUrlBuilder = spyk(TangemSiteUrlBuilder(appInstanceIdProvider = mockk()))

    private val useCase = GenerateBuyTangemCardLinkUseCase(walletsPromoRepository, tangemSiteUrlBuilder)

    @BeforeEach
    fun setUp() {
        clearMocks(walletsPromoRepository, tangemSiteUrlBuilder)
        coEvery { tangemSiteUrlBuilder.getUtmTags(campaign = "prospect") } returns UTM_TAGS
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN referral and extra promo codes WHEN invoke THEN they go in one promocode param in order`(
        model: LinkModel,
    ) = runTest {
        // Arrange
        coEvery { walletsPromoRepository.getReferralCodeIfExists() } returns model.referralCode
        val langCode = SupportedLanguages.getCurrentSupportedLanguageCode()

        // Act
        val actual = useCase(
            source = TangemShopOpener.Source.Creation,
            extraPromoCodes = model.extraPromoCodes,
        )

        // Assert
        assertThat(actual).isEqualTo("https://buy.tangem.com/$langCode?$UTM_TAGS&${model.expectedPromoCodesTag}")
    }

    data class LinkModel(
        val referralCode: String?,
        val extraPromoCodes: ShopExtraPromoCodes,
        val expectedPromoCodesTag: String,
    )

    private fun provideTestModels() = listOf(
        LinkModel(referralCode = null, extraPromoCodes = ShopExtraPromoCodes(), expectedPromoCodesTag = ""),
        LinkModel(
            referralCode = "GG10",
            extraPromoCodes = ShopExtraPromoCodes(),
            expectedPromoCodesTag = "promocode=GG10",
        ),
        LinkModel(
            referralCode = "GG10",
            extraPromoCodes = ShopExtraPromoCodes(extra = "SEEDLESS", delivery = "FREESHIP"),
            expectedPromoCodesTag = "promocode=GG10,SEEDLESS,FREESHIP",
        ),
        LinkModel(
            referralCode = null,
            extraPromoCodes = ShopExtraPromoCodes(extra = "SEEDLESS"),
            expectedPromoCodesTag = "promocode=SEEDLESS",
        ),
        LinkModel(
            referralCode = "GG10",
            extraPromoCodes = ShopExtraPromoCodes(delivery = "FREESHIP"),
            expectedPromoCodesTag = "promocode=GG10,FREESHIP",
        ),
    )

    private companion object {
        const val UTM_TAGS = "utm_source=tangem-app&utm_medium=app&utm_campaign=prospect-en"
    }
}