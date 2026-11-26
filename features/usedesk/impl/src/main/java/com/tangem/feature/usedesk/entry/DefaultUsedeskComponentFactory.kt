package com.tangem.feature.usedesk.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.usedesk.api.UsedeskComponent
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import javax.inject.Inject

internal class DefaultUsedeskComponentFactory @Inject constructor(
    private val usedeskComponentFactory: UsedeskComponent.Factory,
) : FeatureComponentFactory<UsedeskFeatureEntry> {

    override fun create(context: AppComponentContext, entry: UsedeskFeatureEntry): ComposableContentComponent {
        return usedeskComponentFactory.create(
            context = context,
            params = UsedeskComponent.Params(
                walletMetaInfo = entry.walletMetaInfo,
                source = entry.source,
                prefilledMessage = entry.prefilledMessage,
                clientEmail = entry.clientEmail,
                subject = entry.subject,
                swap = entry.swap,
            ),
        )
    }
}