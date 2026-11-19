package com.tangem.features.commonfeatures.api.portfolioselector

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId

/** Sheet that picks one wallet, shown over any screen. Created once by the root component. */
interface WalletPickerComponent : ComposableContentComponent {

    interface Factory : ComponentFactory<Unit, WalletPickerComponent>
}

/** Asks the user to pick a wallet in the sheet of [WalletPickerComponent], for callers that have no screen to host one. */
interface WalletPickerRequester {

    /** Only [enabledWalletIds] can be picked, the other wallets are shown disabled. `null` when dismissed. */
    suspend fun pickWallet(enabledWalletIds: Set<UserWalletId>): UserWalletId?
}