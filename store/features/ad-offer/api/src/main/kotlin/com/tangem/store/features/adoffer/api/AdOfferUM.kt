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