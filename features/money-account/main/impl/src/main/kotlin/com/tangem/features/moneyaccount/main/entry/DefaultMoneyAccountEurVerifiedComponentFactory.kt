package com.tangem.features.moneyaccount.main.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.moneyaccount.main.component.DefaultMoneyAccountEurVerifiedComponent
import com.tangem.features.moneyaccount.main.component.MoneyAccountEurVerifiedFeatureEntry
import javax.inject.Inject

internal class DefaultMoneyAccountEurVerifiedComponentFactory @Inject constructor(
    private val componentFactory: DefaultMoneyAccountEurVerifiedComponent.Factory,
) : FeatureComponentFactory<MoneyAccountEurVerifiedFeatureEntry> {

    override fun create(
        context: AppComponentContext,
        entry: MoneyAccountEurVerifiedFeatureEntry,
    ): ComposableContentComponent {
        return componentFactory.create(context = context, entry = entry)
    }
}