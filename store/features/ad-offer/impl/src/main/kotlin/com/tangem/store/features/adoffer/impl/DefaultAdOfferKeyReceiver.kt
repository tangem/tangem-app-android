package com.tangem.store.features.adoffer.impl

import android.net.Uri
import com.tangem.core.analytics.api.AppsFlyerDeepLinkValueHandler
import com.tangem.store.features.adoffer.api.AdOfferFeatureToggles
import com.tangem.store.features.adoffer.api.AdOfferKeyReceiver
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class DefaultAdOfferKeyReceiver @Inject constructor(
    private val featureToggles: AdOfferFeatureToggles,
    private val keyStore: AdOfferKeyStore,
    private val appCoroutineScope: AppCoroutineScope,
) : AdOfferKeyReceiver, AppsFlyerDeepLinkValueHandler {

    override fun handle(deepLinkValue: String): Boolean {
        if (!featureToggles.isAdLinkOfferEnabled) return false
        val key = AdOfferKey.from(deepLinkValue) ?: return false

        appCoroutineScope.launch {
            keyStore.save(key)
            TangemLogger.i("Ad offer key stored: ${key.value}")
        }
        return true
    }

    override fun receiveMarketingLink(link: Uri) {
        if (link.scheme != MARKETING_LINK_SCHEME || link.host != MARKETING_LINK_HOST) return

        val deepLinkValue = link.getQueryParameter(DEEP_LINK_VALUE_PARAM) ?: return
        if (!handle(deepLinkValue)) TangemLogger.i("Ignoring marketing link value: $deepLinkValue")
    }

    private companion object {
        const val MARKETING_LINK_SCHEME = "tangem"
        const val MARKETING_LINK_HOST = "marketing"
        const val DEEP_LINK_VALUE_PARAM = "deep_link_value"
    }
}