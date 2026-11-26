package com.tangem.feature.qrscanning

import com.tangem.core.navigation.FeatureEntry

data class QrScanningFeatureEntry(val source: Source) : FeatureEntry {
    sealed class Source {
        data class Send(val networkName: String) : Source()

        data object WalletConnect : Source()

        data object MainScreen : Source()

        data object AddressBook : Source()
    }
}