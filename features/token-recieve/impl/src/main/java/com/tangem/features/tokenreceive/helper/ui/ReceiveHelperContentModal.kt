package com.tangem.features.tokenreceive.helper.ui

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.stack.animation.fade
import com.arkivanov.decompose.extensions.compose.stack.animation.stackAnimation
import com.arkivanov.decompose.router.stack.ChildStack
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.tokenreceive.helper.route.ReceiveHelperRoute
import com.tangem.features.tokenreceive.impl.R
import com.tangem.features.tokenreceive.ui.IntrinsicFreeBox

@Composable
internal fun ReceiveHelperContentModal(
    contentStack: ChildStack<ReceiveHelperRoute, ComposableContentComponent>,
    onCloseClick: () -> Unit,
    onBackClick: () -> Unit,
) {
    val isInsideDialogWindow = LocalView.current.parent is DialogWindowProvider
    TangemModal<TangemBottomSheetConfigContent.Empty>(
        config = TangemBottomSheetConfig(
            isShown = true,
            onDismissRequest = onCloseClick,
            content = TangemBottomSheetConfigContent.Empty,
        ),
        onBack = onBackClick,
        presentation = if (isInsideDialogWindow) TangemModal.Presentation.Dialog else TangemModal.Presentation.Auto,
        scrollableContent = false,
        title = {
            TangemTopNavigation(
                title = contentStack.active.configuration.title(),
                contentAlign = TangemTopNavigation.ContentAlign.Center,
                windowInsets = WindowInsets(0),
                fadeEnabled = false,
                onClose = onCloseClick,
            )
        },
        content = {
            IntrinsicFreeBox(isFullHeight = true) {
                Children(
                    stack = contentStack,
                    animation = stackAnimation(fade(animationSpec = tween(durationMillis = 100))),
                    modifier = Modifier.fillMaxSize(),
                ) { child ->
                    child.instance.Content(Modifier.fillMaxSize())
                }
            }
        },
    )
}

private fun ReceiveHelperRoute.title(): TextReference = when (this) {
    ReceiveHelperRoute.ChooseExchange -> resourceReference(R.string.receive_helper_choose_exchange_title)
}