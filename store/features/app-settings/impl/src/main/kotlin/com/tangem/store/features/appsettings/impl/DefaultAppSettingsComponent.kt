package com.tangem.store.features.appsettings.impl

import android.os.Build
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.ExperimentalDecomposeApi
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.androidPredictiveBackAnimatableV2
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.navigation.inner.InnerRouter
import com.tangem.core.decompose.ui.stack.ChildStack
import com.tangem.core.decompose.ui.stack.animation.PredictiveBackParams
import com.tangem.core.decompose.ui.stack.animation.slideAndFade
import com.tangem.core.decompose.ui.stack.animation.stackAnimation
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.store.features.appsettings.api.AppSettingsComponent
import com.tangem.store.features.appsettings.impl.currencyselector.api.AppCurrencySelectorComponent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultAppSettingsComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Suppress("UnusedPrivateMember") @Assisted params: Unit,
    private val mainComponentFactory: AppSettingsMainComponent.Factory,
    private val currencySelectorComponentFactory: AppCurrencySelectorComponent.Factory,
) : AppSettingsComponent, AppComponentContext by appComponentContext {

    private val stackNavigation = StackNavigation<AppSettingsRoute>()

    private val innerRouter = InnerRouter<AppSettingsRoute>(
        stackNavigation = stackNavigation,
        popCallback = { onComplete -> onChildBack(onComplete) },
    )

    private val stack = childStack(
        key = "appSettingsStack",
        source = stackNavigation,
        serializer = AppSettingsRoute.serializer(),
        initialConfiguration = AppSettingsRoute.Main,
        handleBackButton = true,
        childFactory = { route, factoryContext ->
            createChild(
                route = route,
                childContext = childByContext(componentContext = factoryContext, router = innerRouter),
            )
        },
    )

    @OptIn(ExperimentalDecomposeApi::class)
    @Composable
    override fun Content(modifier: Modifier) {
        ChildStack(
            stack = stack,
            modifier = modifier,
            animation = stackAnimation(
                animator = slideAndFade(),
                predictiveBackParams = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        PredictiveBackParams(
                            backHandler = backHandler,
                            onBack = { stackNavigation.pop() },
                            animatable = { backEvent -> androidPredictiveBackAnimatableV2(backEvent) },
                        )
                    } else {
                        null
                    }
                },
            ),
        ) { child ->
            child.instance.Content(Modifier.fillMaxSize())
        }
    }

    private fun createChild(route: AppSettingsRoute, childContext: AppComponentContext): ComposableContentComponent {
        return when (route) {
            AppSettingsRoute.Main -> mainComponentFactory.create(context = childContext)
            AppSettingsRoute.CurrencySelector -> currencySelectorComponentFactory.create(
                context = childContext,
                params = Unit,
            )
        }
    }

    private fun onChildBack(onComplete: (Boolean) -> Unit) {
        if (stack.value.backStack.isEmpty()) router.pop(onComplete) else stackNavigation.pop(onComplete)
    }

    @AssistedFactory
    interface Factory : AppSettingsComponent.Factory {
        override fun create(context: AppComponentContext, params: Unit): DefaultAppSettingsComponent
    }
}