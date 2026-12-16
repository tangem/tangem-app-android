@file:RemoveWithToggle(
    toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
    description = "Rename over the old file",
)

package com.tangem.features.commonfeatures.impl.addtoportfolio

import androidx.compose.animation.*
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.router.stack.ChildStack
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.components.haze.hazeSourceTangem
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.excludeExitingFromModalHeight
import com.tangem.core.ui.ds2.modal.modalHeightFromMeasure
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.LocalHazeState
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.commonfeatures.impl.addtoportfolio.model.AddToPortfolioFooterKind
import com.tangem.features.commonfeatures.impl.addtoportfolio.model.AddToPortfolioRoutes
import com.tangem.features.commonfeatures.impl.addtoportfolio.model.uiSpec
import com.tangem.features.commonfeatures.impl.userportfolio.model.UserPortfolioUM
import com.tangem.utils.annotations.RemoveWithToggle
import dev.chrisbanes.haze.rememberHazeState

private const val FADE_OUT_MILLIS = 90
private const val FADE_IN_MILLIS = 150

/**
 * DS3 modal host of the add-to-portfolio flow. The header's back and close replace the legacy Cancel footer,
 * so only the user-portfolio Add footer is kept. The header floats over the steps, which scroll under it
 * through a blurring fade.
 */
@Composable
internal fun AddToPortfolioModal(
    childStack: State<ChildStack<AddToPortfolioRoutes, ComposableContentComponent>>,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    userPortfolioState: State<UserPortfolioUM?>?,
    onAddFromUserPortfolioClick: (() -> Unit)?,
) {
    val stack by childStack
    val contentStack = remember { mutableStateOf(stack) }
    val isNotEmpty = stack.active.configuration != AddToPortfolioRoutes.Empty
    if (isNotEmpty) {
        contentStack.value = stack
    }
    val shownStack = contentStack.value

    TangemModal<TangemBottomSheetConfigContent.Empty>(
        config = TangemBottomSheetConfig(
            isShown = isNotEmpty,
            onDismissRequest = onDismiss,
            content = TangemBottomSheetConfigContent.Empty,
        ),
        onBack = onBack,
        scrollableContent = false,
        isMaterialEnabled = false,
        chromePlacement = TangemModal.ChromePlacement.Overlay,
        content = {
            AddToPortfolioModalContent(
                shownStack = shownStack,
                onBack = onBack,
                onDismiss = onDismiss,
                userPortfolioState = userPortfolioState,
                onAddFromUserPortfolioClick = onAddFromUserPortfolioClick,
            )
        },
    )
}

/**
 * Mirrors TangemTopBarScaffold, which can't be used here (TangemModal measures intrinsics): the steps scroll in a
 * haze source drawn on an opaque fill, and the header is a sibling above it. TangemModal's own content source has
 * no fill, so a header in its title slot shows the unblurred content through the blur.
 */
@Composable
private fun AddToPortfolioModalContent(
    shownStack: ChildStack<AddToPortfolioRoutes, ComposableContentComponent>,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    userPortfolioState: State<UserPortfolioUM?>?,
    onAddFromUserPortfolioClick: (() -> Unit)?,
) {
    // A state of its own: glass inside the steps keeps sampling the modal's isolated content state
    val headerHazeState = rememberHazeState()
    val outerHazeState = LocalHazeState.current
    SideEffect { headerHazeState.blurEnabled = outerHazeState.blurEnabled }
    var headerHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    // Token actions centre their header in a weighted slot, which collapses to zero inside a vertical scroll
    val isFullHeightRoute = shownStack.active.configuration is AddToPortfolioRoutes.TokenActions

    Box {
        Column {
            Column(
                modifier = Modifier
                    .weight(weight = 1f, fill = false)
                    .hazeSourceTangem(state = headerHazeState)
                    .background(TangemTheme.colors3.bg.primary)
                    .then(if (isFullHeightRoute) Modifier else Modifier.verticalScroll(scrollState)),
            ) {
                AnimatedContent(
                    targetState = shownStack,
                    transitionSpec = {
                        fadeIn(tween(durationMillis = FADE_IN_MILLIS, delayMillis = FADE_OUT_MILLIS)) togetherWith
                            fadeOut(tween(durationMillis = FADE_OUT_MILLIS)) using
                            SizeTransform(clip = false) { _, _ -> snap() }
                    },
                    label = "AddToPortfolioModalRoute",
                ) { animatedStack ->
                    val isFullHeight = animatedStack.active.configuration is AddToPortfolioRoutes.TokenActions
                    Box(
                        modifier = Modifier
                            .excludeExitingFromModalHeight(scope = this)
                            .then(if (isFullHeight) Modifier.modalHeightFromMeasure(isFullHeight = true) else Modifier),
                    ) {
                        RouteContent(
                            stack = animatedStack,
                            topPadding = if (isFullHeight) headerHeight else headerHeight + 8.dp,
                            isFullHeight = isFullHeight,
                        )
                    }
                }
            }

            val currentRoute = shownStack.active.configuration
            if (currentRoute.uiSpec().footer == AddToPortfolioFooterKind.UserPortfolioAdd) {
                AddToPortfolioBottomSheetFooter(
                    currentRoute = currentRoute,
                    userPortfolioState = userPortfolioState,
                    onBack = onBack,
                    onAddFromUserPortfolioClick = onAddFromUserPortfolioClick,
                )
            }
        }

        CompositionLocalProvider(LocalHazeState provides headerHazeState) {
            TangemTopNavigation(
                title = shownStack.modalTitle(),
                contentAlign = TangemTopNavigation.ContentAlign.Center,
                windowInsets = WindowInsets(top = 16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                onBack = onBack.takeIf { shownStack.backStack.isNotEmpty() },
                onClose = onDismiss,
                modifier = Modifier.onSizeChanged { size ->
                    headerHeight = with(density) { size.height.toDp() }
                },
            )
        }
    }
}

@Composable
private fun RouteContent(
    stack: ChildStack<AddToPortfolioRoutes, ComposableContentComponent>,
    topPadding: Dp,
    isFullHeight: Boolean,
) {
    val spec = stack.active.configuration.uiSpec()
    val horizontalPadding = if (spec.shouldApplyHorizontalPadding) 16.dp else 0.dp
    // Token actions end on their button's own 16dp spacer, so 8dp more keeps the 24dp the other steps leave
    val bottomPadding = if (isFullHeight) 8.dp else 24.dp

    stack.active.instance.Content(
        modifier = Modifier
            .then(if (isFullHeight) Modifier.fillMaxSize() else Modifier)
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = topPadding,
                bottom = bottomPadding,
            ),
    )
}

@Composable
private fun ChildStack<AddToPortfolioRoutes, ComposableContentComponent>.modalTitle(): TextReference {
    return if (active.configuration is AddToPortfolioRoutes.NetworkSelector) {
        resourceReference(R.string.common_choose_network)
    } else {
        titleOfActiveRoute()
    }
}