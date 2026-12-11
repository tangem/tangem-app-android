package com.tangem.store.features.adoffer.impl

import android.graphics.Bitmap
import com.tangem.store.features.adoffer.api.AdOfferUM

internal data class AdOffer(
    val key: AdOfferKey,
    val title: String,
    val subtitle: String,
    val disclaimer: String?,
    val image: Bitmap,
)

internal fun AdOffer.toUM(): AdOfferUM = AdOfferUM(
    key = key.value,
    title = title,
    subtitle = subtitle,
    disclaimer = disclaimer,
    image = image,
)