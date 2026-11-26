package com.tangem.features.account.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.account.AccountCreateEditComponent
import com.tangem.features.account.AccountDetailsComponent
import com.tangem.features.account.AccountFeatureEntry
import com.tangem.features.account.ArchivedAccountListComponent
import com.tangem.features.account.CryptoAccountIntroComponent
import javax.inject.Inject

internal class DefaultAccountComponentFactory @Inject constructor(
    private val accountCreateEditComponentFactory: AccountCreateEditComponent.Factory,
    private val accountDetailsComponentFactory: AccountDetailsComponent.Factory,
    private val archivedAccountListComponentFactory: ArchivedAccountListComponent.Factory,
    private val cryptoAccountIntroComponentFactory: CryptoAccountIntroComponent.Factory,
) : FeatureComponentFactory<AccountFeatureEntry> {

    override fun create(context: AppComponentContext, entry: AccountFeatureEntry): ComposableContentComponent =
        when (entry) {
            is AccountFeatureEntry.CreateAccount -> accountCreateEditComponentFactory.create(
                context = context,
                params = AccountCreateEditComponent.Params.Create(
                    userWalletId = entry.userWalletId,
                ),
            )
            is AccountFeatureEntry.CryptoAccountIntro -> cryptoAccountIntroComponentFactory.create(
                context = context,
                params = CryptoAccountIntroComponent.Params(source = entry.source),
            )
            is AccountFeatureEntry.AccountDetails -> accountDetailsComponentFactory.create(
                context = context,
                params = AccountDetailsComponent.Params(
                    account = entry.account,
                ),
            )
            is AccountFeatureEntry.ArchivedAccountList -> archivedAccountListComponentFactory.create(
                context = context,
                params = ArchivedAccountListComponent.Params(
                    userWalletId = entry.userWalletId,
                ),
            )
        }
}