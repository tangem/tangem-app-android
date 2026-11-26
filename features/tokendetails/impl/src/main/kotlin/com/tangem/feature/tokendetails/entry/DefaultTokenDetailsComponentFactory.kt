package com.tangem.feature.tokendetails.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.tokendetails.TokenDetailsComponent
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import javax.inject.Inject

internal class DefaultTokenDetailsComponentFactory @Inject constructor(
    private val tokenDetailsComponentFactory: TokenDetailsComponent.Factory,
) : FeatureComponentFactory<TokenDetailsFeatureEntry> {

    override fun create(context: AppComponentContext, entry: TokenDetailsFeatureEntry): ComposableContentComponent {
        return tokenDetailsComponentFactory.create(
            context = context,
            params = TokenDetailsComponent.Params(
                userWalletId = entry.userWalletId,
                currency = entry.currency,
                navigationAction = entry.navigationAction,
                shouldShowMarketBlock = entry.shouldShowMarketBlock,
            ),
        )
    }
}