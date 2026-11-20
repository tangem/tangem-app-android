package com.tangem.features.commonfeatures.impl.portfolioselector.global

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.domain.models.account.AccountId
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.features.commonfeatures.api.portfolioselector.GlobalPortfolioSelectorComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorRequester
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext

/** Serves [PortfolioSelectorRequester] calls for its whole lifetime, so the root only creates and draws it. */
internal class DefaultGlobalPortfolioSelectorComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: Unit,
    private val requesterProxy: PortfolioSelectorRequesterProxy,
    private val controller: PortfolioSelectorController,
    private val portfolioFetcherFactory: PortfolioFetcher.Factory,
    private val portfolioSelectorComponentFactory: PortfolioSelectorComponent.Factory,
) : AppComponentContext by appComponentContext, GlobalPortfolioSelectorComponent, PortfolioSelectorRequester {

    private val navigation = SlotNavigation<Unit>()

    private val sheetSlot = childSlot(
        source = navigation,
        serializer = null,
        handleBackButton = false,
    ) { _, componentContext -> selectorChild(componentContext) }

    private var pendingPick: CompletableDeferred<Set<AccountId>>? = null

    /** The request the sheet is built for; replaced before every [navigation] activation. */
    private var activeRequest = PortfolioSelectorRequester.Request()

    init {
        requesterProxy.componentRequester.value = this
        controller.selectedAccounts
            .filter { accountIds -> accountIds.isNotEmpty() }
            .onEach { accountIds -> finish(picked = accountIds) }
            .launchIn(componentScope)
        lifecycle.doOnDestroy {
            requesterProxy.componentRequester.compareAndSet(expect = this, update = null)
            finish(picked = emptySet())
        }
    }

    override suspend fun select(request: PortfolioSelectorRequester.Request): Set<AccountId> {
        return withContext(dispatchers.mainImmediate) {
            // a newer request takes the sheet over from one nobody has answered yet
            finish(picked = emptySet())

            val pick = CompletableDeferred<Set<AccountId>>().also { pendingPick = it }
            activeRequest = request
            controller.isEnabled.value = request.isEnabled
            controller.walletBadge.value = request.walletBadge
            controller.selectAccount(accountId = null)
            navigation.activate(Unit)

            try {
                pick.await()
            } finally {
                if (pendingPick === pick) finish(picked = emptySet())
            }
        }
    }

    private fun finish(picked: Set<AccountId>) {
        val pick = pendingPick ?: return
        pendingPick = null
        navigation.dismiss()
        pick.complete(picked)
    }

    private fun selectorChild(componentContext: ComponentContext): ComposableBottomSheetComponent {
        val childContext = childByContext(componentContext)
        val request = activeRequest

        return portfolioSelectorComponentFactory.create(
            context = childContext,
            params = PortfolioSelectorComponent.Params(
                portfolioFetcher = portfolioFetcherFactory.create(
                    mode = request.fetcherMode,
                    scope = childContext.componentScope,
                ),
                controller = controller,
                bsCallback = object : PortfolioSelectorComponent.BottomSheetCallback {
                    override val onDismiss: () -> Unit = { finish(picked = emptySet()) }
                    override val onBack: () -> Unit = { finish(picked = emptySet()) }
                },
                settings = request.settings,
            ),
        )
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val sheet by sheetSlot.subscribeAsState()

        sheet.child?.instance?.BottomSheet()
    }

    @AssistedFactory
    interface Factory : GlobalPortfolioSelectorComponent.Factory {
        override fun create(context: AppComponentContext, params: Unit): DefaultGlobalPortfolioSelectorComponent
    }
}