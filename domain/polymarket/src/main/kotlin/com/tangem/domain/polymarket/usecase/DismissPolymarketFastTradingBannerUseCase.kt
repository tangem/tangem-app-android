package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBanner
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBannerStore
import java.time.Clock

class DismissPolymarketFastTradingBannerUseCase(
    private val bannerStore: PolymarketFastTradingBannerStore,
    private val clock: Clock,
) {

    suspend operator fun invoke(userWalletId: UserWalletId, banner: PolymarketFastTradingBanner) {
        val kind = banner.dismissibleKind ?: return
        bannerStore.dismiss(userWalletId = userWalletId, kind = kind, at = clock.instant())
    }
}