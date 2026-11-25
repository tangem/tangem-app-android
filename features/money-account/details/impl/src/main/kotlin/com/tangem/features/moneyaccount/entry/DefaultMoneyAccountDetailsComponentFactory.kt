package com.tangem.features.moneyaccount.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsComponent
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsEntry
import javax.inject.Inject

internal class DefaultMoneyAccountDetailsComponentFactory @Inject constructor(
    private val moneyAccountDetailsComponentFactory: MoneyAccountDetailsComponent.Factory,
) : FeatureComponentFactory<MoneyAccountDetailsEntry> {

    override fun create(context: AppComponentContext, entry: MoneyAccountDetailsEntry): ComposableContentComponent {
        return moneyAccountDetailsComponentFactory.create(
            context = context,
            params = MoneyAccountDetailsComponent.Params(
                userWalletId = entry.userWalletId,
                isOpenedFromKycPush = entry.isOpenedFromKycPush,
            ),
        )
    }
}