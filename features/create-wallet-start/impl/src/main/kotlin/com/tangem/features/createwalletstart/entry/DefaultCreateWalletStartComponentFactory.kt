package com.tangem.features.createwalletstart.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.createwalletstart.CreateWalletStartComponent
import com.tangem.features.createwalletstart.CreateWalletStartEntry
import javax.inject.Inject

internal class DefaultCreateWalletStartComponentFactory @Inject constructor(
    private val createWalletStartComponentFactory: CreateWalletStartComponent.Factory,
) : FeatureComponentFactory<CreateWalletStartEntry> {

    override fun create(context: AppComponentContext, entry: CreateWalletStartEntry): ComposableContentComponent {
        return createWalletStartComponentFactory.create(
            context = context,
            params = Unit,
        )
    }
}