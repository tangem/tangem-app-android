package com.tangem.features.earn.api

interface EarnFeatureToggles {

    val isEarnEnabled: Boolean

    val isGauntletVaultEnabled: Boolean
}