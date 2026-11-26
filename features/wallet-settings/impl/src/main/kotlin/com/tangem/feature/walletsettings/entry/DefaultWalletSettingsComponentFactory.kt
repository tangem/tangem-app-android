package com.tangem.feature.walletsettings.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.walletsettings.component.WalletSettingsComponent
import com.tangem.feature.walletsettings.component.WalletSettingsFeatureEntry
import javax.inject.Inject

internal class DefaultWalletSettingsComponentFactory @Inject constructor(
    private val walletSettingsComponentFactory: WalletSettingsComponent.Factory,
) : FeatureComponentFactory<WalletSettingsFeatureEntry> {

    override fun create(context: AppComponentContext, entry: WalletSettingsFeatureEntry): ComposableContentComponent {
        return walletSettingsComponentFactory.create(
            context = context,
            params = WalletSettingsComponent.Params(entry.userWalletId),
        )
    }
}