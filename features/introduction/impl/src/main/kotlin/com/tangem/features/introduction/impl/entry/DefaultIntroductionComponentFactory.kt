package com.tangem.features.introduction.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.introduction.IntroductionComponent
import com.tangem.features.introduction.IntroductionFeatureEntry
import javax.inject.Inject

internal class DefaultIntroductionComponentFactory @Inject constructor(
    private val introductionComponentFactory: IntroductionComponent.Factory,
) : FeatureComponentFactory<IntroductionFeatureEntry> {

    override fun create(context: AppComponentContext, entry: IntroductionFeatureEntry): ComposableContentComponent {
        return introductionComponentFactory.create(
            context = context,
            params = IntroductionComponent.Params(
                launchMode = entry.launchMode,
                entryReason = entry.entryReason,
            ),
        )
    }
}