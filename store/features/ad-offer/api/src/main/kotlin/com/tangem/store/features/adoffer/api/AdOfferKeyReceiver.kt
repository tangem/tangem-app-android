package com.tangem.store.features.adoffer.api

import android.net.Uri

interface AdOfferKeyReceiver {

    /** Returns true when [deepLinkValue] is an ad offer key the feature takes, so the caller stops matching it. */
    fun receive(deepLinkValue: String): Boolean

    fun receiveMarketingLink(link: Uri)
}