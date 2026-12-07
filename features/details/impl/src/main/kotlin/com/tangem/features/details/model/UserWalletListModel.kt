package com.tangem.features.details.model

import com.tangem.common.ui.userwallet.state.UserWalletItemUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.analytics.WalletSettingsAnalyticEvents
import com.tangem.domain.wallets.usecase.ApplyUserWalletListSortingUseCase
import com.tangem.domain.wallets.usecase.UnlockWalletUseCase
import com.tangem.feature.walletsettings.component.WalletSettingsFeatureEntry
import com.tangem.features.details.entity.UserWalletListUM
import com.tangem.features.details.entity.WalletReorderUM
import com.tangem.features.details.impl.R
import com.tangem.features.details.utils.UserWalletSaver
import com.tangem.features.introduction.AddWalletComponent
import com.tangem.features.wallet.utils.UserWalletsFetcher
import com.tangem.features.welcome.analytics.ExternalSignInAnalyticsEvents
import com.tangem.features.welcome.unlock.UnlockWalletErrorHandler
import com.tangem.features.welcome.unlock.handle
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class UserWalletListModel @Inject constructor(
    userWalletsFetcherFactory: UserWalletsFetcher.Factory,
    private val router: Router,
    private val messageSender: UiMessageSender,
    override val dispatchers: CoroutineDispatcherProvider,
    private val userWalletSaver: UserWalletSaver,
    private val unlockWalletUseCase: UnlockWalletUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val signInAnalyticsEvents: ExternalSignInAnalyticsEvents,
    private val unlockWalletErrorHandler: UnlockWalletErrorHandler,
    private val applyUserWalletListSortingUseCase: ApplyUserWalletListSortingUseCase,
) : Model() {

    private val isWalletSavingInProgress: MutableStateFlow<Boolean> = MutableStateFlow(value = false)
    private val unlockWalletJobHolder = JobHolder()
    private val userWalletsFetcher = userWalletsFetcherFactory.create(
        messageSender = messageSender,
        onlyMultiCurrency = false,
        isAuthMode = false,
        isClickableIfLocked = true,
        onWalletClick = ::onWalletClicked,
    )

    val addWalletSheetRequests: SharedFlow<Unit>
        field = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val addWalletModelCallbacks = AddWalletModelCallbacks()

    val state: MutableStateFlow<UserWalletListUM> = MutableStateFlow(
        value = UserWalletListUM(
            userWallets = persistentListOf(),
            isWalletSavingInProgress = false,
            addNewWalletText = TextReference.EMPTY,
            onAddNewWalletClick = ::onAddNewWalletClick,
            walletReorderUM = WalletReorderUM(
                isDragEnabled = false,
                onMove = ::onWalletReorder,
                onDragStopped = ::onWalletDragStopped,
            ),
        ),
    )

    init {
        modelScope.launch {
            val userWalletsFlow = userWalletsFetcher.userWallets.stateIn(this)
            state.update { value -> value.copy(userWallets = userWalletsFlow.value) }

            combine(
                flow = userWalletsFlow,
                flow2 = isWalletSavingInProgress,
            ) { userWallets, isWalletSavingInProgress ->
                updateState(userWallets, isWalletSavingInProgress)
            }.collect()
        }
    }

    private fun updateState(userWallets: ImmutableList<UserWalletItemUM>, isWalletSavingInProgress: Boolean) =
        state.update { value ->
            value.copy(
                userWallets = userWallets,
                isWalletSavingInProgress = isWalletSavingInProgress,
                addNewWalletText = resourceReference(R.string.user_wallet_list_add_button),
                walletReorderUM = WalletReorderUM(
                    isDragEnabled = userWallets.size > 1,
                    onMove = ::onWalletReorder,
                    onDragStopped = ::onWalletDragStopped,
                ),
            )
        }

    private fun onAddNewWalletClick() {
        analyticsEventHandler.send(signInAnalyticsEvents.buttonAddWallet(AnalyticsParam.ScreensSources.Settings))
        addWalletSheetRequests.tryEmit(Unit)
    }

    private fun scanAndSaveUserWallet() {
        withProgress(isWalletSavingInProgress) {
            userWalletSaver.scanAndSaveUserWallet(modelScope)
        }
    }

    private fun onWalletClicked(userWalletId: UserWalletId) {
        // A second tap while the card scan is still running would open one more NFC session
        if (unlockWalletJobHolder.isActive) return

        modelScope.launch {
            unlockWalletUseCase(userWalletId, AnalyticsParam.ScreensSources.Settings)
                .onRight { router.push(WalletSettingsFeatureEntry(userWalletId)) }
                .onLeft { error ->
                    TangemLogger.e("Failed to unlock wallet $userWalletId: $error")
                    unlockWalletErrorHandler.handle(
                        error = error,
                        isFromUnlockAll = false,
                        onAlreadyUnlocked = { router.push(WalletSettingsFeatureEntry(userWalletId)) },
                        showMessage = messageSender::send,
                    )
                }
        }.saveIn(unlockWalletJobHolder)
    }

    inner class AddWalletModelCallbacks : AddWalletComponent.ModelCallbacks {

        override fun onAddCardClick() = scanAndSaveUserWallet()
    }

    private fun onWalletReorder(fromIndex: Int, toIndex: Int) {
        state.update { prevState ->
            val wallets = prevState.userWallets.toMutableList()
            wallets.add(toIndex, wallets.removeAt(fromIndex))
            prevState.copy(userWallets = wallets.toPersistentList())
        }
    }

    private fun onWalletDragStopped() {
        val userWalletIds = state.value.userWallets.map { UserWalletId(it.id) }

        modelScope.launch {
            applyUserWalletListSortingUseCase(userWalletIds).onRight {
                analyticsEventHandler.send(WalletSettingsAnalyticEvents.WalletsReorder())
            }.onLeft { error ->
                TangemLogger.e("Failed to apply wallet list sorting: $error")
            }
        }
    }
}