package com.tangem.feature.wallet.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.wallet.WalletEntry
import com.tangem.features.wallet.WalletEntryComponent
import javax.inject.Inject

internal class DefaultWalletComponentFactory @Inject constructor(
    private val walletComponentFactory: WalletEntryComponent.Factory,
) : FeatureComponentFactory<WalletEntry> {

    override fun create(context: AppComponentContext, entry: WalletEntry): ComposableContentComponent {
        return walletComponentFactory.create(
            context = context,
            params = Unit,
        )
    }
}