package com.tangem.features.jointaccount.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.jointaccount.join.JointAccountJoinComponent
import javax.inject.Inject

// TODO: Remove once joint account hosts its inner screens in its own childStack instead of the root stack
internal class JointAccountInnerComponentFactory @Inject constructor(
    private val jointAccountJoinComponentFactory: JointAccountJoinComponent.Factory,
) : FeatureComponentFactory<JointAccountInnerRoute> {

    override fun create(context: AppComponentContext, entry: JointAccountInnerRoute): ComposableContentComponent =
        when (entry) {
            is JointAccountInnerRoute.JointAccountJoin -> jointAccountJoinComponentFactory.create(
                context = context,
                params = JointAccountJoinComponent.Params(inviteId = entry.inviteId),
            )
        }
}