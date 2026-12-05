package com.tangem.features.onramp.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.onramp.component.OnrampSuccessComponent
import javax.inject.Inject

// TODO: Remove once onramp hosts its inner screens in its own childStack instead of the root stack
internal class OnrampInnerComponentFactory @Inject constructor(
    private val onrampSuccessComponentFactory: OnrampSuccessComponent.Factory,
) : FeatureComponentFactory<OnrampInnerRoute> {

    override fun create(context: AppComponentContext, entry: OnrampInnerRoute): ComposableContentComponent =
        when (entry) {
            is OnrampInnerRoute.Success -> onrampSuccessComponentFactory.create(
                context = context,
                params = OnrampSuccessComponent.Params(txId = entry.txId),
            )
        }
}