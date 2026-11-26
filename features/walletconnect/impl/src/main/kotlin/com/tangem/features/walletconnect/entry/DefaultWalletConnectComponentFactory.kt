package com.tangem.features.walletconnect.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.walletconnect.components.WalletConnectFeatureEntry
import com.tangem.features.walletconnect.components.WalletConnectEntryComponent
import com.tangem.features.walletconnect.components.WalletConnectEntryComponent as RedesignedWalletConnectComponent
import javax.inject.Inject

internal class DefaultWalletConnectComponentFactory @Inject constructor(
    private val redesignedWalletConnectComponentFactory: WalletConnectEntryComponent.Factory,
) : FeatureComponentFactory<WalletConnectFeatureEntry> {

    override fun create(context: AppComponentContext, entry: WalletConnectFeatureEntry): ComposableContentComponent {
        return redesignedWalletConnectComponentFactory.create(
            context = context,
            params = RedesignedWalletConnectComponent.Params(entry.userWalletId),
        )
    }
}