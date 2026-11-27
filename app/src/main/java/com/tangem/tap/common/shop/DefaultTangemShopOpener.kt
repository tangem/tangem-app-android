package com.tangem.tap.common.shop

import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.wallets.usecase.GenerateBuyTangemCardLinkUseCase
import com.tangem.domain.wallets.usecase.TangemShopOpener
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DefaultTangemShopOpener @Inject constructor(
    private val generateBuyTangemCardLinkUseCase: GenerateBuyTangemCardLinkUseCase,
    private val urlOpener: UrlOpener,
) : TangemShopOpener {

    override suspend fun open(source: GenerateBuyTangemCardLinkUseCase.Source): Boolean {
        return runSuspendCatching {
            urlOpener.openUrl(generateBuyTangemCardLinkUseCase(source = source))
        }.onFailure { error ->
            TangemLogger.e("Failed to open the shop", error)
        }.isSuccess
    }
}