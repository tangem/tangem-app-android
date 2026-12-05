package com.tangem.features.moneyaccount.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsComponent
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsFeatureEntry
import javax.inject.Inject

internal class DefaultMoneyAccountDetailsComponentFactory @Inject constructor(
    private val moneyAccountDetailsComponentFactory: MoneyAccountDetailsComponent.Factory,
) : FeatureComponentFactory<MoneyAccountDetailsFeatureEntry> {

    override fun create(
        context: AppComponentContext,
        entry: MoneyAccountDetailsFeatureEntry,
    ): ComposableContentComponent {
        return moneyAccountDetailsComponentFactory.create(
            context = context,
            params = MoneyAccountDetailsComponent.Params(
                userWalletId = entry.userWalletId,
                isOpenedFromKycPush = entry.isOpenedFromKycPush,
                currency = entry.currency,
            ),
        )
    }
}