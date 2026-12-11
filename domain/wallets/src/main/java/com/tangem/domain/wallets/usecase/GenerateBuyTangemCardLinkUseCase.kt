package com.tangem.domain.wallets.usecase

import com.tangem.common.TangemSiteUrlBuilder
import com.tangem.domain.wallets.models.ShopExtraPromoCodes
import com.tangem.domain.wallets.repository.WalletsPromoRepository
import com.tangem.utils.SupportedLanguages

class GenerateBuyTangemCardLinkUseCase(
    private val walletsPromoRepository: WalletsPromoRepository,
    private val tangemSiteUrlBuilder: TangemSiteUrlBuilder,
) {

    suspend operator fun invoke(source: TangemShopOpener.Source, extraPromoCodes: ShopExtraPromoCodes): String {
        val promoCodes = listOfNotNull(walletsPromoRepository.getReferralCodeIfExists()) + extraPromoCodes.toList()
        val promoCodesTag = tangemSiteUrlBuilder.getPromoCodesTag(promoCodes)
        val langCode = SupportedLanguages.getCurrentSupportedLanguageCode()
        val utmTags = tangemSiteUrlBuilder.getUtmTags(source.utmCampaign)
        return "https://buy.tangem.com/$langCode?$utmTags&$promoCodesTag"
    }
}