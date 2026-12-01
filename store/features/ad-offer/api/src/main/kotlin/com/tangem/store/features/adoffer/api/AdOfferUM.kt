package com.tangem.store.features.adoffer.api

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable

@Immutable
data class AdOfferUM(
    val key: String,
    val title: String,
    val subtitle: String,
    val disclaimer: String?,
    val image: Bitmap,
)

/** [isFirstShow] is true only for the start screen that showed the offer first in this process. */
data class StartScreenAdOffer(
    val offer: AdOfferUM,
    val isFirstShow: Boolean,
)