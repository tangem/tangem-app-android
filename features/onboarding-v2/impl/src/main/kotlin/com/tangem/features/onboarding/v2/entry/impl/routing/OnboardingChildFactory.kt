package com.tangem.features.onboarding.v2.entry.impl.routing

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.features.managetokens.component.OnboardingManageTokensComponent
import com.tangem.features.onboarding.v2.design.OnboardingDesign
import com.tangem.features.onboarding.v2.done.api.OnboardingDoneComponent
import com.tangem.features.onboarding.v2.entry.impl.model.OnboardingEntryModel
import com.tangem.features.onboarding.v2.multiwallet.api.OnboardingMultiWalletComponent
import com.tangem.features.onboarding.v2.note.api.OnboardingNoteComponent
import com.tangem.features.onboarding.v2.twin.api.OnboardingTwinComponent
import com.tangem.features.pushnotifications.api.PushNotificationsFeatureEntry
import javax.inject.Inject

@Suppress("LongParameterList")
internal class OnboardingChildFactory @Inject constructor(
    private val multiWalletComponentFactory: OnboardingMultiWalletComponent.Factory,
    private val onboardingManageTokensComponentFactory: OnboardingManageTokensComponent.Factory,
    private val onboardingDoneComponentFactory: OnboardingDoneComponent.Factory,
    private val onboardingNoteComponentFactory: OnboardingNoteComponent.Factory,
    private val onboardingTwinComponentFactory: OnboardingTwinComponent.Factory,
    private val onboardingDesign: OnboardingDesign,
) {

    fun createChild(
        route: OnboardingRoute,
        childContext: AppComponentContext,
        model: OnboardingEntryModel,
        onManageTokensDone: () -> Unit,
    ): Any {
        return when (route) {
            is OnboardingRoute.MultiWallet -> multiWalletComponentFactory.create(
                context = childContext,
                params = OnboardingMultiWalletComponent.Params(
                    scanResponse = route.scanResponse,
                    isSeedPhraseFlow = route.isSeedPhraseFlow,
                    titleProvider = route.titleProvider,
                    onDone = route.onDone,
                    onForceExit = route.onForceExit,
                    mode = route.mode,
                ),
            )
            is OnboardingRoute.ManageTokens -> onboardingManageTokensComponentFactory.create(
                context = childContext,
                params = OnboardingManageTokensComponent.Params(
                    userWalletId = route.userWallet.walletId,
                ),
                onDone = onManageTokensDone,
            )
            is OnboardingRoute.Done -> onboardingDoneComponentFactory.create(
                context = childContext,
                params = OnboardingDoneComponent.Params(onDone = route.onDone),
            )
            is OnboardingRoute.Note -> onboardingNoteComponentFactory.create(
                context = childContext,
                params = OnboardingNoteComponent.Params(
                    scanResponse = route.scanResponse,
                    titleProvider = route.titleProvider,
                    onDone = route.onDone,
                ),
            )
            is OnboardingRoute.Twins -> onboardingTwinComponentFactory.create(
                context = childContext,
                params = OnboardingTwinComponent.Params(
                    scanResponse = route.scanResponse,
                    modelCallbacks = model.onboardingTwinModelCallbacks,
                    titleProvider = route.titleProvider,
                    mode = route.mode,
                ),
            )
            is OnboardingRoute.AskBiometry -> onboardingDesign.createAskBiometry(
                context = childContext,
                modelCallbacks = route.modelCallbacks,
            )
            is OnboardingRoute.PushNotifications -> onboardingDesign.createPushNotifications(
                context = childContext,
                source = PushNotificationsFeatureEntry.Source.ColdCreation,
                modelCallbacks = route.modelCallbacks,
            )
        }
    }
}