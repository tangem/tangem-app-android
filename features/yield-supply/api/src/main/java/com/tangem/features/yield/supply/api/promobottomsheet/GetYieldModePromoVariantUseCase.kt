package com.tangem.features.yield.supply.api.promobottomsheet

import com.tangem.domain.models.wallet.UserWalletId

/**
 * Reading an assigned variant tracks its exposure, so this is the last check before the promo is shown.
 * Null, without waiting, until the variants are fetched for [userWalletId] in this launch.
 * A wallet without an assignment gets [YieldModePromoVariant.CONTROL] without an exposure.
 */
interface GetYieldModePromoVariantUseCase {

    suspend operator fun invoke(userWalletId: UserWalletId): YieldModePromoVariant?
}

enum class YieldModePromoVariant {

    /** The holdout, an unknown value or no assignment at all: no promo. */
    CONTROL,

    /** The promo with the best APY among the wallet's tokens. */
    USER_MAX_APY,

    /** The promo with the best APY among all Yield Mode offers. */
    GLOBAL_MAX_APY,
}