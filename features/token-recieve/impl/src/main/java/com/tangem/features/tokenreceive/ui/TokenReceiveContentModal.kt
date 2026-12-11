package com.tangem.features.tokenreceive.ui

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.stack.animation.fade
import com.arkivanov.decompose.extensions.compose.stack.animation.stackAnimation
import com.arkivanov.decompose.router.stack.ChildStack
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.ds2.button.Back
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.modalHeightFromMeasure
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_share_android_20
import com.tangem.features.tokenreceive.route.TokenReceiveRoutes

private const val STEP_FADE_MILLIS = 100

@Composable
internal fun TokenReceiveContentModal(
    contentStack: ChildStack<TokenReceiveRoutes, ComposableContentComponent>,
    onShareClick: () -> Unit,
    onCloseClick: () -> Unit,
    onBackClick: () -> Unit,
) {
    val isInsideDialogWindow = LocalView.current.parent is DialogWindowProvider
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusManager.clearFocus()
        keyboardController?.hide()
    }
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
            ModalTopNavigation(
                route = contentStack.active.configuration,
                onShareClick = onShareClick,
                onBackClick = onBackClick,
                onCloseClick = onCloseClick,
            )
        },
        content = {
            val isFullHeight = contentStack.active.configuration == TokenReceiveRoutes.ReceiveAssets
            Children(
                stack = contentStack,
                animation = stackAnimation(fade(animationSpec = tween(durationMillis = STEP_FADE_MILLIS))),
                modifier = Modifier
                    .modalHeightFromMeasure(isFullHeight = isFullHeight)
                    .fillMaxSize(),
            ) { child ->
                child.instance.Content(Modifier.fillMaxSize())
            }
        },
    )
}

@Composable
private fun ModalTopNavigation(
    route: TokenReceiveRoutes,
    onShareClick: () -> Unit,
    onBackClick: () -> Unit,
    onCloseClick: () -> Unit,
) {
    when (route) {
        TokenReceiveRoutes.Warning -> TangemTopNavigation(
            windowInsets = WindowInsets(0),
            fadeEnabled = false,
            endButton = { TangemButton.Close(onClick = onCloseClick) },
        )
        TokenReceiveRoutes.ReceiveAssets -> TangemTopNavigation(
            windowInsets = WindowInsets(0),
            fadeEnabled = false,
            startButton = {
                TangemButton(
                    variant = TangemButton.Variant.Material,
                    size = TangemButton.Size.X11,
                    iconStart = TangemIconUM.Icon(Icons.ic_share_android_20),
                    contentDescription = stringResourceSafe(R.string.common_share),
                    onClick = onShareClick,
                )
            },
            endButton = { TangemButton.Close(onClick = onCloseClick) },
        )
        is TokenReceiveRoutes.QrCode -> TangemTopNavigation(
            windowInsets = WindowInsets(0),
            fadeEnabled = false,
            startButton = { TangemButton.Back(onClick = onBackClick) },
            endButton = { TangemButton.Close(onClick = onCloseClick) },
        )
    }
}