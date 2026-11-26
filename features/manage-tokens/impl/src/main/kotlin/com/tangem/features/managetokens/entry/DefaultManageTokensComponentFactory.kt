package com.tangem.features.managetokens.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.managetokens.component.ChooseManagedTokensComponent
import com.tangem.features.managetokens.component.ManageTokensComponent
import com.tangem.features.managetokens.component.ManageTokensFeatureEntry
import com.tangem.features.managetokens.component.ManageTokensMode
import com.tangem.features.managetokens.component.ManageTokensSource
import javax.inject.Inject

internal class DefaultManageTokensComponentFactory @Inject constructor(
    private val chooseManagedTokensComponentFactory: ChooseManagedTokensComponent.Factory,
    private val manageTokensComponentFactory: ManageTokensComponent.Factory,
) : FeatureComponentFactory<ManageTokensFeatureEntry> {

    override fun create(context: AppComponentContext, entry: ManageTokensFeatureEntry): ComposableContentComponent =
        when (entry) {
            is ManageTokensFeatureEntry.ManageTokens -> createManageTokens(context, entry)
            is ManageTokensFeatureEntry.ChooseManagedTokens -> chooseManagedTokensComponentFactory.create(
                context = context,
                params = ChooseManagedTokensComponent.Params(
                    userWalletId = entry.userWalletId,
                    initialCurrency = entry.initialCurrency,
                    selectedCurrency = entry.selectedCurrency,
                    source = ChooseManagedTokensComponent.Source.valueOf(entry.source.name),
                    shouldShowSendViaSwapNotification = entry.shouldShowSendViaSwapNotification,
                    analyticsCategoryName = entry.analyticsCategoryName,
                ),
            )
        }

    private fun createManageTokens(
        context: AppComponentContext,
        entry: ManageTokensFeatureEntry.ManageTokens,
    ): ComposableContentComponent {
        val source = when (entry.source) {
            ManageTokensFeatureEntry.ManageTokens.Source.SETTINGS -> ManageTokensSource.SETTINGS
            ManageTokensFeatureEntry.ManageTokens.Source.ACCOUNT -> ManageTokensSource.ACCOUNT
            ManageTokensFeatureEntry.ManageTokens.Source.WALLET -> ManageTokensSource.WALLET
        }
        val mode = entry.accountId?.let { ManageTokensMode.Account(it) } ?: ManageTokensMode.None

        return manageTokensComponentFactory.create(
            context = context,
            params = ManageTokensComponent.Params(mode, source),
        )
    }
}