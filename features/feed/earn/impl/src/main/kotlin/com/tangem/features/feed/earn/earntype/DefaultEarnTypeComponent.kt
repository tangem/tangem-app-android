package com.tangem.features.feed.earn.earntype

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.stack.animation.fade
import com.arkivanov.decompose.extensions.compose.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.replaceAll
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.feed.earn.EarnTypeComponent
import com.tangem.features.feed.earn.earntype.intro.EarnTypeIntroComponent
import com.tangem.features.feed.earn.earntype.list.EarnTypeListComponent
import com.tangem.utils.annotations.RemoveWithToggle
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.serialization.Serializable

/** The intro gives its place to the list, so closing or going back from the list lands where Earn was opened from. */
internal class DefaultEarnTypeComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted private val params: EarnTypeComponent.Params,
    @RemoveWithToggle(
        toggleName = "TWI_2020_ALL_SERVICES_PHASE_TWO_ENABLED",
        description = "Keep the component and its binding; Content draws EarnTypeIntroComponent alone",
    )
    private val listComponentFactory: EarnTypeListComponent.Factory,
) : EarnTypeComponent, AppComponentContext by context {

    private val navigation = StackNavigation<Step>()

    private val stack = childStack(
        source = navigation,
        serializer = Step.serializer(),
        initialConfiguration = Step.Intro,
        handleBackButton = false,
        childFactory = ::createChild,
    )

    @Composable
    override fun Content(modifier: Modifier) {
        val childStack by stack.subscribeAsState()

        Children(stack = childStack, modifier = modifier, animation = stackAnimation(fade())) { child ->
            child.instance.Content(modifier = Modifier)
        }
    }

    private fun createChild(step: Step, componentContext: ComponentContext): ComposableContentComponent = when (step) {
        Step.Intro -> EarnTypeIntroComponent(
            context = childByContext(componentContext),
            params = params,
            onContinue = { navigation.replaceAll(Step.List) },
            onClose = router::pop,
        )
        Step.List -> listComponentFactory.create(context = childByContext(componentContext), params = params)
    }

    @RemoveWithToggle(
        toggleName = "TWI_2020_ALL_SERVICES_PHASE_TWO_ENABLED",
        description = "Drop the stack with its steps; keep the component, which then hosts only the intro",
    )
    @Serializable
    private sealed interface Step {
        @Serializable
        data object Intro : Step

        @Serializable
        data object List : Step
    }

    @AssistedFactory
    interface Factory : EarnTypeComponent.Factory {
        override fun create(context: AppComponentContext, params: EarnTypeComponent.Params): DefaultEarnTypeComponent
    }
}