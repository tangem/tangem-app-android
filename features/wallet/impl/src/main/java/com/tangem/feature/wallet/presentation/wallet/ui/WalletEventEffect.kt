package com.tangem.feature.wallet.presentation.wallet.ui

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.*
import com.tangem.core.ui.R
import com.tangem.core.ui.event.EventEffect
import com.tangem.core.ui.event.StateEvent
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.res.LocalTopSnackbarHostState
import com.tangem.core.ui.utils.requestPermission
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletEvent
import com.tangem.features.pushnotifications.api.utils.PUSH_PERMISSION
import com.tangem.core.res.R as CoreResR

@Composable
internal fun WalletEventEffect(
    walletsPagerState: PagerState,
    event: StateEvent<WalletEvent>,
    onCollapseBalance: () -> Unit,
) {
    var showPermissionRequest by remember { mutableStateOf<Pair<() -> Unit, () -> Unit>?>(null) }
    HandlePermissionRequest(
        permissionRequestParams = showPermissionRequest,
        onPermissionRequestResult = { showPermissionRequest = null },
    )

    val tangemTopSnackbarHostState = LocalTopSnackbarHostState.current

    EventEffect(
        event = event,
        onTrigger = { value ->
            when (value) {
                is WalletEvent.ChangeWallet -> {
                    walletsPagerState.animateScrollToPage(page = value.newIndex)
                }
                is WalletEvent.ChangeWalletWithoutScroll -> {
                    walletsPagerState.scrollToPage(page = value.newIndex)
                }
                is WalletEvent.ShowError -> {
                    tangemTopSnackbarHostState.showSnackbar(SnackbarMessage(message = value.text))
                }
                is WalletEvent.CopyAddress -> {
                    tangemTopSnackbarHostState.showSnackbar(
                        SnackbarMessage(
                            startIconId = R.drawable.ic_check_24,
                            message = resourceReference(CoreResR.string.wallet_notification_address_copied),
                        ),
                    )
                }
                is WalletEvent.RequestPushPermissions -> {
                    showPermissionRequest = value.onAllow to value.onDeny
                }
                is WalletEvent.CollapseBalance -> onCollapseBalance()
            }
        },
    )
}

@Composable
private fun HandlePermissionRequest(
    permissionRequestParams: Pair<() -> Unit, () -> Unit>?,
    onPermissionRequestResult: () -> Unit,
) {
    val actualPermissionLauncher = permissionRequestParams?.let { (onAllowExternal, onDenyExternal) ->
        requestPermission(
            onAllow = {
                onAllowExternal()
                onPermissionRequestResult()
            },
            onDeny = {
                onDenyExternal()
                onPermissionRequestResult()
            },
            permission = PUSH_PERMISSION,
        )
    }

    LaunchedEffect(permissionRequestParams) {
        actualPermissionLauncher?.invoke()
    }
}