package com.tangem.store.features.adoffer.impl

import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.core.analytics.api.AppsFlyerDeepLinkHandler
import com.tangem.store.features.adoffer.api.AdOfferTesterTools
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

internal class DefaultAdOfferTesterTools @Inject constructor(
    private val keyStore: AdOfferKeyStore,
    private val appsFlyerDeepLinkHandler: AppsFlyerDeepLinkHandler,
) : AdOfferTesterTools {

    override val storedKey: Flow<String?> = keyStore.observe()

    override fun sendAppsFlyerDeepLink(deepLinkValue: String?, deepLinkSub1: String?, deepLinkSub2: String?) {
        appsFlyerDeepLinkHandler.handle(
            AppsFlyerDeepLink(
                deepLinkValue = deepLinkValue,
                afDp = null,
                deepLinkSub1 = deepLinkSub1,
                deepLinkSub2 = deepLinkSub2,
                deepLinkSub3 = null,
                deepLinkSub4 = null,
                deepLinkSub5 = null,
                isDeferred = true,
            ),
        )
    }

    override suspend fun clearStoredKey() {
        keyStore.clear()
    }
}