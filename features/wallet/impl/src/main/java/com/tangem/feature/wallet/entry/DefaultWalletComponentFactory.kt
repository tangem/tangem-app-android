package com.tangem.feature.wallet.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.features.wallet.WalletEntryComponent
import javax.inject.Inject

internal class DefaultWalletComponentFactory @Inject constructor(
    private val walletComponentFactory: WalletEntryComponent.Factory,
) : FeatureComponentFactory<WalletFeatureEntry> {

    override fun create(context: AppComponentContext, entry: WalletFeatureEntry): ComposableContentComponent {
        return walletComponentFactory.create(
            context = context,
            params = Unit,
        )
    }
}