package com.tangem.store.features.adoffer.impl

import android.graphics.Bitmap

internal data class AdOffer(
    val key: AdOfferKey,
    val title: String,
    val subtitle: String,
    val disclaimer: String?,
    val image: Bitmap,
)