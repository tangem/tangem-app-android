package com.tangem.features.pushnotifications.api

import com.tangem.core.navigation.FeatureEntry

data class PushNotificationsFeatureEntry(
    val source: Source,
    val nextRoute: FeatureEntry? = null,
) : FeatureEntry {
    enum class Source {
        /** Launch-time ask after accepting the ToS on the Disclaimer screen, before any wallet exists. */
        Stories,

        /** Bottom sheet on the wallet screen. */
        Main,

        /** Address-sync wizard step, which serves both a first sign-in and adding a wallet later. */
        Onboarding,

        /** Card activation wizard, after the wallet is registered. */
        ColdCreation,

        /** Mobile wallet activation and backup. */
        HotCreation,

        /** Card scan and mobile import: a wallet that is new to this install. */
        FirstSignIn,
    }
}