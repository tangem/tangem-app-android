package com.tangem.features.commonfeatures.impl.portfolioselector.walletpicker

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
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.features.commonfeatures.api.portfolioselector.WalletPickerComponent
import com.tangem.features.commonfeatures.api.portfolioselector.WalletPickerRequester
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext

/** Serves [WalletPickerRequester] calls for its whole lifetime, so the root only creates and draws it. */
internal class DefaultWalletPickerComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: Unit,
    private val requesterProxy: WalletPickerRequesterProxy,
    private val controller: PortfolioSelectorController,
    private val portfolioFetcherFactory: PortfolioFetcher.Factory,
    private val portfolioSelectorComponentFactory: PortfolioSelectorComponent.Factory,
) : AppComponentContext by appComponentContext, WalletPickerComponent, WalletPickerRequester {

    private val navigation = SlotNavigation<Unit>()

    private val sheetSlot = childSlot(
        source = navigation,
        serializer = null,
        handleBackButton = false,
    ) { _, componentContext -> selectorChild(componentContext) }

    private var pendingPick: CompletableDeferred<UserWalletId?>? = null

    init {
        requesterProxy.componentRequester.value = this
        controller.selectedAccount
            .filterNotNull()
            .onEach { accountId -> finish(pickedWalletId = accountId.userWalletId) }
            .launchIn(componentScope)
        lifecycle.doOnDestroy {
            requesterProxy.componentRequester.compareAndSet(expect = this, update = null)
            finish(pickedWalletId = null)
        }
    }

    override suspend fun pickWallet(enabledWalletIds: Set<UserWalletId>): UserWalletId? {
        return withContext(dispatchers.mainImmediate) {
            // a newer request takes the sheet over from one nobody has answered yet
            finish(pickedWalletId = null)

            val pick = CompletableDeferred<UserWalletId?>().also { pendingPick = it }
            controller.isEnabled.value = { wallet, _ -> wallet.walletId in enabledWalletIds }
            controller.selectAccount(accountId = null)
            navigation.activate(Unit)

            try {
                pick.await()
            } finally {
                if (pendingPick === pick) finish(pickedWalletId = null)
            }
        }
    }

    private fun finish(pickedWalletId: UserWalletId?) {
        val pick = pendingPick ?: return
        pendingPick = null
        navigation.dismiss()
        pick.complete(pickedWalletId)
    }

    private fun selectorChild(componentContext: ComponentContext): ComposableBottomSheetComponent {
        val childContext = childByContext(componentContext)

        return portfolioSelectorComponentFactory.create(
            context = childContext,
            params = PortfolioSelectorComponent.Params(
                portfolioFetcher = portfolioFetcherFactory.create(
                    mode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = false),
                    scope = childContext.componentScope,
                ),
                controller = controller,
                bsCallback = object : PortfolioSelectorComponent.BottomSheetCallback {
                    override val onDismiss: () -> Unit = { finish(pickedWalletId = null) }
                    override val onBack: () -> Unit = { finish(pickedWalletId = null) }
                },
                settings = PortfolioSelectorComponent.Settings(isWalletSelectionOnly = true, isDs3Modal = true),
            ),
        )
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val sheet by sheetSlot.subscribeAsState()

        sheet.child?.instance?.BottomSheet()
    }

    @AssistedFactory
    interface Factory : WalletPickerComponent.Factory {
        override fun create(context: AppComponentContext, params: Unit): DefaultWalletPickerComponent
    }
}