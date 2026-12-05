package com.tangem.features.tokenreceive.helper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.stack.animation.slide
import com.arkivanov.decompose.extensions.compose.stack.animation.stackAnimation
import com.arkivanov.decompose.router.stack.ChildStack
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.components.haze.hazeSourceTangem
import com.tangem.core.ui.ds2.animation.WithoutMaterialWhileAnimating
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.modalHeightFromMeasure
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.res.LocalHazeState
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.tokenreceive.helper.component.ReceiveHelperPage
import com.tangem.features.tokenreceive.helper.route.ReceiveHelperRoute
import dev.chrisbanes.haze.rememberHazeState

@Composable
internal fun ReceiveHelperContentModal(
    title: TextReference,
    contentStack: ChildStack<ReceiveHelperRoute, ReceiveHelperPage>,
    onCloseClick: () -> Unit,
    onBackClick: () -> Unit,
) {
    val isInsideDialogWindow = LocalView.current.parent is DialogWindowProvider
    val isBackShown = contentStack.backStack.isNotEmpty()

    TangemModal<TangemBottomSheetConfigContent.Empty>(
        config = TangemBottomSheetConfig(
            isShown = true,
            onDismissRequest = onCloseClick,
            content = TangemBottomSheetConfigContent.Empty,
        ),
        onBack = onBackClick,
        presentation = if (isInsideDialogWindow) TangemModal.Presentation.Dialog else TangemModal.Presentation.Auto,
        scrollableContent = false,
        chromePlacement = TangemModal.ChromePlacement.Overlay,
        content = {
            // A pop stays inside the sheet: taken here, the gesture doesn't run the modal's back preview,
            // which would leave the card lowered by the previewed offset.
            BackHandler(enabled = isBackShown, onBack = onBackClick)
            ReceiveHelperModalContent(
                header = HeaderTarget(
                    route = contentStack.active.configuration,
                    depth = contentStack.items.size,
                    title = title,
                    isBackShown = isBackShown,
                ),
                contentStack = contentStack,
                onCloseClick = onCloseClick,
                onBackClick = onBackClick,
            )
        },
    )
}

/**
 * As in AddToPortfolioModal: the pages scroll in a haze source drawn on an opaque fill, and the header is a
 * sibling above it. TangemModal's own content source has no fill, so a header in its title slot would blur
 * transparent pixels into a dark band.
 */
@Composable
private fun ReceiveHelperModalContent(
    header: HeaderTarget,
    contentStack: ChildStack<ReceiveHelperRoute, ReceiveHelperPage>,
    onCloseClick: () -> Unit,
    onBackClick: () -> Unit,
) {
    val headerHazeState = rememberHazeState()
    val outerHazeState = LocalHazeState.current
    SideEffect { headerHazeState.blurEnabled = outerHazeState.blurEnabled }
    val density = LocalDensity.current
    var headerHeight by remember { mutableStateOf(0.dp) }

    Box(
        modifier = Modifier
            .modalHeightFromMeasure(isFullHeight = true)
            .fillMaxSize(),
    ) {
        Children(
            stack = contentStack,
            animation = stackAnimation(slide()),
            modifier = Modifier
                .fillMaxSize()
                .hazeSourceTangem(state = headerHazeState)
                .background(TangemTheme.colors3.bg.primary),
        ) { child ->
            child.instance.Content(
                contentPadding = PaddingValues(top = headerHeight),
                modifier = Modifier.fillMaxSize(),
            )
        }

        CompositionLocalProvider(LocalHazeState provides headerHazeState) {
            Header(
                target = header,
                onCloseClick = onCloseClick,
                onBackClick = onBackClick,
                modifier = Modifier.onSizeChanged { size -> headerHeight = with(density) { size.height.toDp() } },
            )
        }
    }
}

private data class HeaderTarget(
    val route: ReceiveHelperRoute,
    val depth: Int,
    val title: TextReference,
    val isBackShown: Boolean,
)

/**
 * TangemTopNavigation's own fade, kept still under the bar while the bar itself changes with the sheet header
 * motion of TangemShtorka (feed).
 */
@Composable
private fun Header(
    target: HeaderTarget,
    onCloseClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .hazeSourceTangem(zIndex = 1f),
        ) {
            TangemFade(
                position = TangemFade.Position.Top,
                variant = TangemFade.Variant.Hard,
                blur = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
        AnimatedContent(
            targetState = target,
            transitionSpec = { sharedAxisY(forward = targetState.depth >= initialState.depth) },
            label = "receiveHelperHeader",
        ) { header ->
            WithoutMaterialWhileAnimating {
                TangemTopNavigation(
                    title = header.title,
                    contentAlign = TangemTopNavigation.ContentAlign.Center,
                    // The modal's drag indicator band, drawn over the content in the overlaid chrome.
                    windowInsets = WindowInsets(top = 16.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    fadeEnabled = false,
                    blurBackground = false,
                    onBack = onBackClick.takeIf { header.isBackShown },
                    onClose = onCloseClick,
                )
            }
        }
    }
}

private fun sharedAxisY(forward: Boolean): ContentTransform {
    val offsetSpec = spring(
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )
    val alphaSpec = spring<Float>(stiffness = Spring.StiffnessMediumLow)

    val enter = fadeIn(animationSpec = alphaSpec) +
        slideInVertically(animationSpec = offsetSpec) { height -> if (forward) height / 2 else -height / 2 }
    val exit = fadeOut(animationSpec = alphaSpec) +
        slideOutVertically(animationSpec = offsetSpec) { height -> if (forward) -height / 2 else height / 2 }

    return enter togetherWith exit
}