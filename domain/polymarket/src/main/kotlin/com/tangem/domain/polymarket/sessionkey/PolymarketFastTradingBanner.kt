package com.tangem.domain.polymarket.sessionkey

import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest

sealed interface PolymarketFastTradingBanner {

    val dismissibleKind: PolymarketFastTradingBannerKind?

    data object UnknownSigners : PolymarketFastTradingBanner {
        override val dismissibleKind: PolymarketFastTradingBannerKind? = null
    }

    data object Activate : PolymarketFastTradingBanner {
        override val dismissibleKind = PolymarketFastTradingBannerKind.ACTIVATE
    }

    data class Reactivate(val request: PolymarketSessionKeyOperationRequest) : PolymarketFastTradingBanner {
        override val dismissibleKind = PolymarketFastTradingBannerKind.REACTIVATE
    }

    data class Extend(val daysLeft: Int) : PolymarketFastTradingBanner {
        override val dismissibleKind = PolymarketFastTradingBannerKind.EXTEND
    }
}