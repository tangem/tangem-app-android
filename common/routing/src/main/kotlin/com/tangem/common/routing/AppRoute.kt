package com.tangem.common.routing

import android.annotation.SuppressLint
import com.tangem.core.navigation.FeatureEntry
import kotlinx.serialization.Serializable

@SuppressLint("UnsafeOptInUsageError")
@Serializable
sealed class AppRoute : FeatureEntry {

    @Serializable
    data object Initial : AppRoute()
}