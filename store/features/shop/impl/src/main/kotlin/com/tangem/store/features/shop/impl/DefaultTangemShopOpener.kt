package com.tangem.store.features.shop.impl

import com.tangem.core.navigation.url.TrackedUrlOpener
import com.tangem.core.navigation.url.TrackedUrlOpener.PageLoadResult
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.wallets.models.ShopExtraPromoCodes
import com.tangem.domain.wallets.repository.ShopPromoCodesRepository
import com.tangem.domain.wallets.usecase.GenerateBuyTangemCardLinkUseCase
import com.tangem.domain.wallets.usecase.TangemShopOpener
import com.tangem.store.features.shop.api.ShopFeatureToggles
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Extra promo codes are dropped only after the shop page has loaded: the shop moves them into its cookies while
 * loading, so a page that never loaded leaves them for the next opening. A page whose load can't be tracked drops
 * them right after opening, or they would be sent with every later opening.
 */
@Singleton
internal class DefaultTangemShopOpener @Inject constructor(
    private val generateBuyTangemCardLinkUseCase: GenerateBuyTangemCardLinkUseCase,
    private val shopPromoCodesRepository: ShopPromoCodesRepository,
    private val urlOpener: UrlOpener,
    private val trackedUrlOpener: TrackedUrlOpener,
    private val shopFeatureToggles: ShopFeatureToggles,
    private val appCoroutineScope: AppCoroutineScope,
) : TangemShopOpener {

    private val openingMutex = Mutex()

    override suspend fun open(source: TangemShopOpener.Source): Boolean {
        if (!openingMutex.tryLock()) {
            TangemLogger.i("The shop is already being opened")
            return true
        }

        return try {
            openExclusively(source)
        } finally {
            openingMutex.unlock()
        }
    }

    private suspend fun openExclusively(source: TangemShopOpener.Source): Boolean {
        return runSuspendCatching {
            val extraPromoCodes = if (shopFeatureToggles.isExtraPromoCodesEnabled) {
                shopPromoCodesRepository.getExtraPromoCodes()
            } else {
                ShopExtraPromoCodes()
            }
            val url = generateBuyTangemCardLinkUseCase(source = source, extraPromoCodes = extraPromoCodes)

            if (extraPromoCodes.isEmpty) {
                urlOpener.openUrl(url)
            } else {
                openTracked(url = url, extraPromoCodes = extraPromoCodes)
            }
        }.onFailure { error ->
            TangemLogger.e("Failed to open the shop", error)
        }.isSuccess
    }

    private suspend fun openTracked(url: String, extraPromoCodes: ShopExtraPromoCodes) {
        TangemLogger.i("Opening the shop with $extraPromoCodes", shouldSanitize = false)

        // Offline, Chrome may show the page from its HTTP cache and report it loaded, though the shop script that
        // moves the codes into cookies never ran. A unique URL misses the cache, so the load fails instead.
        val uncachedUrl = "$url&$CACHE_BUSTER_PARAM=${UUID.randomUUID()}"
        val isTracked = trackedUrlOpener.open(uncachedUrl) { result -> onPageLoadResult(result, extraPromoCodes) }
        if (!isTracked) {
            TangemLogger.i("The shop page load can't be tracked, removing the codes after opening")
            urlOpener.openUrl(url)
            shopPromoCodesRepository.removeExtraPromoCodes(extraPromoCodes)
        }
    }

    private fun onPageLoadResult(result: PageLoadResult, sentPromoCodes: ShopExtraPromoCodes) {
        when (result) {
            PageLoadResult.Loaded -> {
                TangemLogger.i("The shop page loaded, removing the sent codes")
                appCoroutineScope.launch { shopPromoCodesRepository.removeExtraPromoCodes(sentPromoCodes) }
            }
            PageLoadResult.LeftBeforeLoad -> {
                TangemLogger.i("The shop is left before loading, keeping the codes")
            }
        }
    }

    private companion object {
        const val CACHE_BUSTER_PARAM = "nocache"
    }
}