package com.tangem.features.onboarding.v2.entry.impl

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.value.ObserveLifecycleMode
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.subscribe
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.onboarding.v2.common.navigation.InnerNavigationHolder
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.onboarding.v2.entry.OnboardingEntryComponent
import com.tangem.features.onboarding.v2.entry.impl.model.OnboardingEntryModel
import com.tangem.features.onboarding.v2.entry.impl.routing.OnboardingChildFactory
import com.tangem.features.onboarding.v2.entry.impl.routing.OnboardingRoute
import com.tangem.features.onboarding.v2.entry.impl.ui.OnboardingEntry
import com.tangem.features.onboarding.v2.impl.R
import com.tangem.features.onboarding.v2.stepper.api.OnboardingStepperComponent
import com.tangem.features.onboarding.v2.stepper.api.OnboardingStepperContributor
import com.tangem.features.onboarding.v2.title.OnboardingTitle
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class DefaultOnboardingEntryComponent @AssistedInject constructor(
    @Assisted val context: AppComponentContext,
    @Assisted val params: OnboardingEntryComponent.Params,
    stepperFactory: OnboardingStepperComponent.Factory,
    onboardingChildFactory: OnboardingChildFactory,
) : OnboardingEntryComponent, AppComponentContext by context {

    private val innerNavigationLinkJobHolder = JobHolder()
    private val model: OnboardingEntryModel = getOrCreateModel(params)

    private val stepperComponent = stepperFactory.create(
        context = child("stepper"),
        params = OnboardingStepperComponent.Params(
            scanResponse = params.scanResponse,
            initState = OnboardingStepperComponent.StepperState(
                currentStep = 0,
                steps = 0,
                title = model.titleProvider.currentTitle.value,
                shouldShowProgress = false,
            ),
            popBack = {
                popInternal { success ->
                    if (success.not()) {
                        model.onBack()
                    }
                }
            },
        ),
    )

    private val innerStack: Value<ChildStack<OnboardingRoute, Any>> = childStack(
        key = "innerStack",
        source = model.stackNavigation,
        serializer = null,
        initialConfiguration = model.startRoute,
        handleBackButton = true,
        childFactory = { configuration, factoryContext ->
            onboardingChildFactory.createChild(
                route = configuration,
                childContext = childByContext(factoryContext),
                onManageTokensDone = model::onManageTokensDone,
                model = model,
            )
        },
    )

    init {
        linkToInnerNavigation()
    }

    private fun popInternal(onComplete: (Boolean) -> Unit) {
        val activeChild = innerStack.value.active.instance
        if (activeChild is InnerNavigationHolder) {
            activeChild.innerNavigation.pop(onComplete)
        } else {
            onComplete(false)
        }
    }

    @Suppress("MagicNumber")
    private fun linkToInnerNavigation() {
        // stepper linking
        innerStack.subscribe(
            lifecycle = lifecycle,
            mode = ObserveLifecycleMode.CREATE_DESTROY,
        ) { stack ->
            val activeChild = stack.active.instance
            if (activeChild is InnerNavigationHolder) {
                componentScope.launch {
                    activeChild.innerNavigation.state.collect { state ->
                        stepperComponent.state.update { currentState ->
                            currentState.copy(
                                currentStep = state.stackSize,
                                steps = state.stackMaxSize ?: 0,
                                title = model.titleProvider.currentTitle.value,
                                shouldShowProgress = state.stackMaxSize != null,
                            )
                        }
                    }
                }.saveIn(innerNavigationLinkJobHolder)
            } else {
                val titleText = when (stack.active.configuration) {
                    is OnboardingRoute.ManageTokens -> resourceReference(R.string.main_manage_tokens)
                    is OnboardingRoute.AskBiometry -> resourceReference(R.string.onboarding_navbar_save_wallet)
                    is OnboardingRoute.PushNotifications ->
                        resourceReference(R.string.onboarding_title_notifications)
                    is OnboardingRoute.Done -> resourceReference(R.string.onboarding_done_header)
                    else -> error("Unsupported route")
                }
                stepperComponent.state.update { stepperState ->
                    stepperState.copy(
                        currentStep = when (stack.active.configuration) {
                            is OnboardingRoute.ManageTokens -> 7
                            is OnboardingRoute.AskBiometry -> 8
                            is OnboardingRoute.PushNotifications -> 9
                            is OnboardingRoute.Done -> 10
                            else -> error("Unsupported route")
                        },
                        steps = 10,
                        title = OnboardingTitle(titleText),
                        shouldShowProgress = true,
                    )
                }
            }
        }

        componentScope.launch {
            model.titleProvider.currentTitle.collect { title ->
                stepperComponent.state.update {
                    it.copy(title = title)
                }
            }
        }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val innerStackState by innerStack.subscribeAsState()

        BackHandler { model.onBack() }

        OnboardingEntry(
            modifier = modifier,
            stepperContent = { modifierParam ->
                val endButton = (innerStackState.active.instance as? OnboardingStepperContributor)?.stepperEndButton()
                stepperComponent.Content(endButton = endButton, modifier = modifierParam)
            },
            childStack = innerStackState,
        )
    }

    @AssistedFactory
    interface Factory : OnboardingEntryComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: OnboardingEntryComponent.Params,
        ): DefaultOnboardingEntryComponent
    }
}