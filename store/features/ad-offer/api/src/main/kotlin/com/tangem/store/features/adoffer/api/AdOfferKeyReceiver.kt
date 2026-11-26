package com.tangem.store.features.adoffer.api

import android.net.Uri

interface AdOfferKeyReceiver {

    fun receiveMarketingLink(link: Uri)
}