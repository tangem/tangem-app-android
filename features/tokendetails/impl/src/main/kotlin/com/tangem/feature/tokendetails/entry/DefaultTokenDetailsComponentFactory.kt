package com.tangem.feature.tokendetails.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.tokendetails.TokenDetailsComponent
import com.tangem.features.tokendetails.TokenDetailsEntry
import javax.inject.Inject

internal class DefaultTokenDetailsComponentFactory @Inject constructor(
    private val tokenDetailsComponentFactory: TokenDetailsComponent.Factory,
) : FeatureComponentFactory<TokenDetailsEntry> {

    override fun create(context: AppComponentContext, entry: TokenDetailsEntry): ComposableContentComponent {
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