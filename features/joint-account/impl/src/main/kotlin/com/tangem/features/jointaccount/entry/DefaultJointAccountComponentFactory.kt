package com.tangem.features.jointaccount.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import com.tangem.features.jointaccount.creation.JointAccountCreationComponent
import com.tangem.features.jointaccount.main.JointAccountMembersComponent
import javax.inject.Inject

internal class DefaultJointAccountComponentFactory @Inject constructor(
    private val jointAccountCreationComponentFactory: JointAccountCreationComponent.Factory,
    private val jointAccountMembersComponentFactory: JointAccountMembersComponent.Factory,
) : FeatureComponentFactory<JointAccountFeatureEntry> {

    override fun create(context: AppComponentContext, entry: JointAccountFeatureEntry): ComposableContentComponent =
        when (entry) {
            is JointAccountFeatureEntry.JointAccountCreation -> jointAccountCreationComponentFactory.create(
                context = context,
                params = JointAccountCreationComponent.Params(
                    userWalletId = entry.userWalletId,
                    source = entry.source,
                    isShortFlow = entry.isShortFlow,
                ),
            )
            is JointAccountFeatureEntry.JointAccountMembers -> jointAccountMembersComponentFactory.create(
                context = context,
                params = JointAccountMembersComponent.Params(
                    userWalletId = entry.userWalletId,
                    cryptoAccountId = entry.cryptoAccountId,
                ),
            )
        }
}