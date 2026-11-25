package com.tangem.features.nft.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.nft.component.NFTComponent
import com.tangem.features.nft.component.NFTEntry
import javax.inject.Inject

internal class DefaultNFTComponentFactory @Inject constructor(
    private val nftComponentFactory: NFTComponent.Factory,
) : FeatureComponentFactory<NFTEntry> {

    override fun create(context: AppComponentContext, entry: NFTEntry): ComposableContentComponent {
        return nftComponentFactory.create(
            context = context,
            params = NFTComponent.Params(
                userWalletId = entry.userWalletId,
                walletName = entry.walletName,
            ),
        )
    }
}