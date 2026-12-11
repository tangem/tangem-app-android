package com.tangem.features.onboarding.v2.addresssync

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.value.Value
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.biometry.AskBiometryComponent
import com.tangem.features.onboarding.v2.addresssync.model.AddressSyncIntent
import com.tangem.features.onboarding.v2.addresssync.model.AddressSyncModel
import com.tangem.features.onboarding.v2.addresssync.model.AddressSyncState
import com.tangem.features.onboarding.v2.addresssync.navigation.AddressSyncStep
import com.tangem.features.onboarding.v2.addresssync.ui.AddressSyncButtonScreen
import com.tangem.features.onboarding.v2.addresssync.ui.AddressSyncContent
import com.tangem.features.onboarding.v2.addresssync.ui.AddressSyncSuccessScreen
import com.tangem.features.onboarding.v2.addresssync.ui.loading.AddressSyncLoading
import com.tangem.features.onboarding.v2.design.OnboardingDesign
import com.tangem.features.onboarding.v2.design.OnboardingStep
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.stepper.api.OnboardingStepperContributor
import com.tangem.features.pushnotifications.api.PushNotificationsFeatureEntry
import com.tangem.features.pushnotifications.api.PushNotificationsModelCallbacks
import com.tangem.features.wallet.WalletFeatureEntry

@Suppress("LongParameterList")
internal class DefaultAddressSyncComponent(
    appComponentContext: AppComponentContext,
    params: MultiWalletChildParams,
    private val onBack: () -> Unit,
    private val addressSyncParams: AddressSyncComponent.Params,
    private val onboardingDesign: OnboardingDesign,
) : AppComponentContext by appComponentContext, AddressSyncComponent, OnboardingStepperContributor {

    private val model: AddressSyncModel = getOrCreateModel(params)

    private val childStack: Value<ChildStack<AddressSyncStep, ComposableContentComponent>> =
        childStack(
            key = "innerStack",
            source = model.stackNavigation,
            serializer = null,
            initialConfiguration = AddressSyncStep.LOADING,
            handleBackButton = true,
            childFactory = { configuration, factoryContext ->
                createChild(
                    step = configuration,
                    childContext = childByContext(factoryContext),
                )
            },
        )

    init {
        model.initConfiguration()
    }

    @Composable
    override fun stepperEndButton(): TopAppBarButtonUM? {
        val stackState by childStack.subscribeAsState()
        return (stackState.active.instance as? OnboardingStepperContributor)?.stepperEndButton()
    }

    @Composable
    override fun Content(modifier: Modifier) {
        BackHandler {
            if (childStack.value.active.configuration == AddressSyncStep.SUCCESS) {
                model.onIntent(AddressSyncIntent.ExitFromDone)
                handleExit()
            } else {
                onBack()
            }
        }

        AddressSyncContent(
            modifier = modifier,
            childContent = {
                Children(
                    stack = childStack,
                    modifier = Modifier.background(
                        color = TangemTheme.colors3.bg.primary,
                    ),
                ) { child ->
                    child.instance.Content(Modifier)
                }
            },
        )
    }

    private fun handleExit() {
        if (addressSyncParams.isWalletStarted) {
            router.popTo(WalletFeatureEntry)
        } else {
            router.replaceAll(WalletFeatureEntry)
        }
    }

    private fun createChild(step: AddressSyncStep, childContext: AppComponentContext): ComposableContentComponent {
        return when (step) {
            AddressSyncStep.LOADING -> ComposableContentComponent { AddressSyncLoading() }
            AddressSyncStep.ASK_BIOMETRY -> createAskBiometryComponent(childContext)
            AddressSyncStep.ASK_NOTIFICATIONS -> createPushNotificationComponent(childContext)
            AddressSyncStep.ADDRESS_SYNC -> ComposableContentComponent {
                val state by model.state.collectAsStateWithLifecycle()
                when (state) {
                    AddressSyncState.Loading -> AddressSyncLoading()
                    is AddressSyncState.Ready -> AddressSyncButtonScreen(
                        state = state as AddressSyncState.Ready,
                        onSyncClick = {
                            model.onIntent(AddressSyncIntent.Sync)
                        },
                    )
                }
            }
            AddressSyncStep.SUCCESS -> ComposableContentComponent {
                AddressSyncSuccessScreen(
                    onFinishClick = {
                        model.onIntent(AddressSyncIntent.Finish)
                        handleExit()
                    },
                )
            }
        }
    }

    private fun createAskBiometryComponent(childContext: AppComponentContext): OnboardingStep {
        return onboardingDesign.createAskBiometry(
            context = childContext,
            modelCallbacks = object : AskBiometryComponent.ModelCallbacks {
                override fun onAllowed() = model.onIntent(AddressSyncIntent.BiometryAnswered(isAllowed = true))

                override fun onDenied() = model.onIntent(AddressSyncIntent.BiometryAnswered(isAllowed = false))
            },
        )
    }

    private fun createPushNotificationComponent(childContext: AppComponentContext): OnboardingStep {
        return onboardingDesign.createPushNotifications(
            context = childContext,
            source = PushNotificationsFeatureEntry.Source.Onboarding,
            modelCallbacks = object : PushNotificationsModelCallbacks {
                override fun onAllowSystemPermission() = goTo(AddressSyncStep.ADDRESS_SYNC)

                override fun onDenySystemPermission() = goTo(AddressSyncStep.ADDRESS_SYNC)

                override fun onDismiss() = goTo(AddressSyncStep.ADDRESS_SYNC)
            },
        )
    }

    private fun goTo(step: AddressSyncStep) {
        model.onIntent(AddressSyncIntent.Next(step = step))
    }
}