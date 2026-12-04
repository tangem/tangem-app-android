package com.tangem.feature.wallet.link

import com.tangem.common.ui.userwallet.ext.walletInterationIcon
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.modal.MessageModalUM
import com.tangem.core.ui.message.modal.messageModalUM
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.registration.WalletLinkError
import com.tangem.domain.wallets.registration.WalletLinkRequester
import com.tangem.domain.wallets.usecase.GetWalletLinkStatusUseCase
import com.tangem.domain.wallets.usecase.LinkWalletToDeviceUseCase
import com.tangem.feature.wallet.impl.R
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

@ModelScoped
internal class WalletLinkModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val linkWalletToDeviceUseCase: LinkWalletToDeviceUseCase,
    private val getWalletLinkStatusUseCase: GetWalletLinkStatusUseCase,
    private val uiMessageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
) : Model() {

    /** `null` while the sheet is hidden */
    val uiState: StateFlow<WalletLinkUM?>
        field = MutableStateFlow(null)

    private val requestMutex = Mutex()
    private var requestId = 0L
    private var pendingResult: CompletableDeferred<WalletLinkRequester.Result>? = null
    private val linkJobHolder = JobHolder()

    /**
     * Requests are served one at a time, so each caller gets the result for its own wallet. A caller that stops
     * waiting closes its sheet and cancels the linking it started.
     */
    suspend fun request(userWallet: UserWallet): WalletLinkRequester.Result = requestMutex.withLock {
        // A request queued behind another one for the same wallet must not ask to link it again
        if (getWalletLinkStatusUseCase(userWallet).firstOrNull() == true) return WalletLinkRequester.Result.Linked

        withContext(dispatchers.mainImmediate) {
            val result = CompletableDeferred<WalletLinkRequester.Result>()
            pendingResult = result
            requestId++
            showSheet(userWallet, isLoading = false)
            analyticsEventHandler.send(WalletLinkAnalyticsEvent.SheetShown())

            try {
                result.await()
            } finally {
                if (!result.isCompleted) {
                    linkJobHolder.cancel()
                    uiState.value = null
                }
                pendingResult = null
            }
        }
    }

    fun onDismiss() {
        analyticsEventHandler.send(WalletLinkAnalyticsEvent.Canceled())
        linkJobHolder.cancel()
        close(WalletLinkRequester.Result.Dismissed)
    }

    private fun onLinkClick(userWallet: UserWallet) {
        if (linkJobHolder.isActive) return
        analyticsEventHandler.send(WalletLinkAnalyticsEvent.ButtonLinkWallet())
        showSheet(userWallet, isLoading = true)

        modelScope.launch {
            linkWalletToDeviceUseCase(userWallet).fold(
                ifLeft = { error ->
                    when (error) {
                        WalletLinkError.Cancelled -> {
                            analyticsEventHandler.send(WalletLinkAnalyticsEvent.Canceled())
                            showSheet(userWallet, isLoading = false)
                        }
                        WalletLinkError.WrongCard -> showSheet(userWallet, isLoading = false)
                        else -> {
                            if (error is WalletLinkError.Failed) {
                                analyticsEventHandler.send(
                                    WalletLinkAnalyticsEvent.WalletRegistrationFailed(
                                        userWallet = userWallet,
                                        error = error,
                                        source = WalletLinkAnalyticsEvent.Source.BottomSheet,
                                    ),
                                )
                            }
                            close(WalletLinkRequester.Result.Dismissed)
                            showErrorDialog()
                        }
                    }
                },
                ifRight = { isNewLink ->
                    if (isNewLink) {
                        analyticsEventHandler.send(
                            WalletLinkAnalyticsEvent.WalletLinked(source = WalletLinkAnalyticsEvent.Source.BottomSheet),
                        )
                    }
                    close(WalletLinkRequester.Result.Linked)
                },
            )
        }.saveIn(linkJobHolder)
    }

    private fun close(result: WalletLinkRequester.Result) {
        uiState.value = null
        pendingResult?.complete(result)
    }

    private fun showErrorDialog() {
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(R.string.common_something_went_wrong),
                message = resourceReference(R.string.common_try_again_later),
            ),
        )
    }

    private fun showSheet(userWallet: UserWallet, isLoading: Boolean) {
        uiState.value = WalletLinkUM(requestId = requestId, modal = createModal(userWallet, isLoading))
    }

    private fun createModal(userWallet: UserWallet, isLoading: Boolean): MessageModalUM {
        val isHotWallet = userWallet is UserWallet.Hot

        return messageModalUM {
            status {
                variant = TangemModalStatus.Variant.Warning
                title = resourceReference(R.string.warning_link_wallet_title)
                description = resourceReference(
                    if (isHotWallet) {
                        R.string.warning_link_wallet_hot_message
                    } else {
                        R.string.warning_link_wallet_cold_message
                    },
                )
            }
            primaryButton {
                text = resourceReference(if (isHotWallet) R.string.common_confirm else R.string.common_scan_card)
                iconEnd = walletInterationIcon(userWallet)?.let { icon -> TangemIconUM.Icon(iconRes = icon) }
                this.isLoading = isLoading
                onClick { onLinkClick(userWallet) }
            }
        }
    }
}