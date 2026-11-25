package com.tangem.feature.qrscanning

import com.tangem.common.routing.AppRoute
import com.tangem.core.navigation.FeatureEntry

data class QrScanningEntry(val source: Source) : FeatureEntry {
    sealed class Source {
        data class AppRoute.Send(val networkName: String) : Source()

        data object WalletConnect : Source()

        data object MainScreen : Source()

        data object AddressBook : Source()
    }
}