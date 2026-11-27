package com.tangem.domain.wallets.usecase

/** Opens the Tangem shop with the promo codes stored on the device */
interface TangemShopOpener {

    /** @return `false` if the shop link could not be built and nothing was opened */
    suspend fun open(source: GenerateBuyTangemCardLinkUseCase.Source): Boolean
}