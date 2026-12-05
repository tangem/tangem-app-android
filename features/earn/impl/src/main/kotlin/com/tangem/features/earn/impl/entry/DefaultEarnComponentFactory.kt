package com.tangem.features.earn.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.earn.api.EarnFeatureEntry
import com.tangem.features.earn.api.EarnEntryComponent
import javax.inject.Inject

internal class DefaultEarnComponentFactory @Inject constructor(
    private val earnEntryComponentFactory: EarnEntryComponent.Factory,
) : FeatureComponentFactory<EarnFeatureEntry> {

    override fun create(context: AppComponentContext, entry: EarnFeatureEntry): ComposableContentComponent {
        return earnEntryComponentFactory.create(
            context = context,
            params = EarnEntryComponent.Params(
                userWalletId = entry.userWalletId,
                cryptoCurrency = entry.cryptoCurrency,
                source = entry.source.toEarnEntrySource(),
                start = entry.start.toEarnEntryStart(),
            ),
        )
    }
}