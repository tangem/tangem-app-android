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
import com.tangem.features.tokenreceive.helper.route.ReceiveHelperRoute
import com.tangem.features.tokenreceive.ui.IntrinsicFreeBox

@Composable
internal fun ReceiveHelperContentModal(
    title: TextReference,
    isBackShown: Boolean,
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
                title = title,
                contentAlign = TangemTopNavigation.ContentAlign.Center,
                windowInsets = WindowInsets(0),
                fadeEnabled = false,
                onBack = onBackClick.takeIf { isBackShown },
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