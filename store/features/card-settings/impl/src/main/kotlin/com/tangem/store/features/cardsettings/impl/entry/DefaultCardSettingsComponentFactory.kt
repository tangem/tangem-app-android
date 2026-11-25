package com.tangem.store.features.cardsettings.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.store.features.cardsettings.api.CardSettingsComponent
import com.tangem.store.features.cardsettings.api.CardSettingsEntry
import javax.inject.Inject

internal class DefaultCardSettingsComponentFactory @Inject constructor(
    private val cardSettingsComponentFactory: CardSettingsComponent.Factory,
) : FeatureComponentFactory<CardSettingsEntry> {

    override fun create(context: AppComponentContext, entry: CardSettingsEntry): ComposableContentComponent {
        return cardSettingsComponentFactory.create(
            context = context,
            params = CardSettingsComponent.Params(userWalletId = entry.userWalletId),
        )
    }
}