package com.tangem.features.account.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.account.AccountCreateEditComponent
import javax.inject.Inject

// TODO: Remove once account hosts its inner screens in its own childStack instead of the root stack
internal class AccountInnerComponentFactory @Inject constructor(
    private val accountCreateEditComponentFactory: AccountCreateEditComponent.Factory,
) : FeatureComponentFactory<AccountInnerRoute> {

    override fun create(context: AppComponentContext, entry: AccountInnerRoute): ComposableContentComponent =
        when (entry) {
            is AccountInnerRoute.EditAccount -> accountCreateEditComponentFactory.create(
                context = context,
                params = AccountCreateEditComponent.Params.Edit(
                    account = entry.account,
                ),
            )
        }
}