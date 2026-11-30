package com.tangem.core.decompose.context

import androidx.appcompat.app.AppCompatActivity
import com.arkivanov.decompose.ComponentContext
import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.decompose.utils.ComponentCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.CoroutineScope

class DefaultAppComponentContext(
    componentContext: ComponentContext,
    override val dispatchers: CoroutineDispatcherProvider,
    override val hiltComponentBuilder: ModelComponent.Builder,
    override val messageSender: UiMessageSender,
    override val activity: AppCompatActivity,
    override val router: Router,
) : AppComponentContext, ComponentContext by componentContext {

    override val tags: HashMap<String, Any> = HashMap()

    override val componentScope: CoroutineScope = ComponentCoroutineScope(lifecycle, dispatchers)
}