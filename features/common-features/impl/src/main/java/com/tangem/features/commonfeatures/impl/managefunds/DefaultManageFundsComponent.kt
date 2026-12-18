package com.tangem.features.commonfeatures.impl.managefunds

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.common.ui.markets.action.TokenActionsContext
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.components.bottomsheets.*
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.ds2.modal.modalHeightFromMeasure
import com.tangem.core.ui.ds2.modal.reportMeasuredHeight
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemeRedesign
import com.tangem.features.commonfeatures.api.choosetoken.ChooseTokenComponent
import com.tangem.features.commonfeatures.api.managefunds.ManageFundsComponent
import com.tangem.features.commonfeatures.impl.managefunds.model.ManageFundsModel
import com.tangem.features.commonfeatures.impl.managefunds.model.uiSpec
import com.tangem.features.commonfeatures.impl.tokenactions.TokenActionsComponent
import com.tangem.features.commonfeatures.impl.userportfolio.UserPortfolioComponent
import com.tangem.features.jointaccount.slotbusy.JointOperationSlotBusyComponent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

@Suppress("LongParameterList")
internal class DefaultManageFundsComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted private val params: ManageFundsComponent.Params,
    chooseTokenComponentFactory: ChooseTokenComponent.Factory,
    tokenActionsComponentFactory: TokenActionsComponent.Factory,
    userPortfolioComponentFactory: UserPortfolioComponent.Factory,
    jointOperationSlotBusyComponentFactory: JointOperationSlotBusyComponent.Factory,
) : AppComponentContext by appComponentContext, ManageFundsComponent {

    private val model: ManageFundsModel = getOrCreateModel(params)

    private val isCompactTokenActions: Boolean = params.launchMode is ManageFundsComponent.LaunchMode.TokenActionsOnly

    private val tokenActionsComponent: TokenActionsComponent by lazy {
        tokenActionsComponentFactory.create(
            context = child(key = "manageFundsTokenActions"),
            params = TokenActionsComponent.Params(
                data = model.tokenActionsData,
                callbacks = model,
                bottomAction = model.currentBottomAction,
                isRedesignForced = true,
                isCompact = isCompactTokenActions,
                context = when (model.flowType) {
                    ManageFundsComponent.FlowType.AddFunds -> TokenActionsContext.AddFunds
                    ManageFundsComponent.FlowType.Transfer -> TokenActionsContext.Transfer
                },
                isRegionRestricted = params.isRegionRestricted,
            ),
        )
    }

    private val chooseTokenComponent: ChooseTokenComponent? by lazy {
        (params.launchMode as? ManageFundsComponent.LaunchMode.ChooseToken)?.let {
            chooseTokenComponentFactory.create(
                context = child(key = "manageFundsChooseToken"),
                params = ChooseTokenComponent.Params(
                    bridge = model.chooseTokenBridge,
                ),
            )
        }
    }

    private val userPortfolioComponent: UserPortfolioComponent by lazy {
        userPortfolioComponentFactory.create(
            context = child(key = "manageFundsUserPortfolio"),
            params = UserPortfolioComponent.Params(
                uiState = model.userPortfolioStateController.uiState,
                callbacks = object : UserPortfolioComponent.Callbacks {
                    override fun onContinueFromUserPortfolio() = Unit
                },
            ),
        )
    }

    private val jointSlotBusySlot = childSlot(
        source = model.jointSlotBusyNavigation,
        serializer = null,
        handleBackButton = false,
        key = "manageFundsJointSlotBusy",
        childFactory = { networkName, componentContext ->
            jointOperationSlotBusyComponentFactory.create(
                context = childByContext(componentContext),
                params = JointOperationSlotBusyComponent.Params(
                    networkName = networkName,
                    onDismiss = model.jointSlotBusyNavigation::dismiss,
                ),
            )
        },
    )

    override fun dismiss() = model.onDismiss()

    @Composable
    override fun BottomSheet() {
        val route by model.uiRoute.collectAsStateWithLifecycle()
        val canGoBack by model.canGoBack.collectAsStateWithLifecycle()
        val jointSlotBusy by jointSlotBusySlot.subscribeAsState()

        LaunchedEffect(route) {
            if (route != ManageFundsModel.UiRoute.UserPortfolio) return@LaunchedEffect
            val mode = params.launchMode as? ManageFundsComponent.LaunchMode.FilteredByRawId ?: return@LaunchedEffect
            model.userPortfolioStateController.updateAndWaitNotNullState(
                allAvailableData = model.buildAvailableToAddDataForChooser(),
                rawCurrencyId = mode.rawCurrencyId,
            )
        }

        TangemThemeRedesign {
            ManageFundsModal(route = route, canGoBack = canGoBack)
            jointSlotBusy.child?.instance?.BottomSheet()
        }
    }

    @Composable
    private fun ManageFundsModal(route: ManageFundsModel.UiRoute, canGoBack: Boolean) {
        val spec = route.uiSpec(model.flowType)
        TangemModal<TangemBottomSheetConfigContent.Empty>(
            config = TangemBottomSheetConfig(
                isShown = true,
                onDismissRequest = ::dismiss,
                content = TangemBottomSheetConfigContent.Empty,
            ),
            onBack = if (canGoBack) model::onBack else ::dismiss,
            scrollableContent = false,
            containerColor = TangemTheme.colors3.bg.primary,
            title = {
                TangemModal.TopNavigation(
                    title = route.barTitle(),
                    subtitle = spec.subtitle,
                    onBack = if (canGoBack) model::onBack else null,
                    onClose = ::dismiss,
                )
            },
            content = {
                // The lazy list of choose token, the scrolled user portfolio and the weighted token header need a bounded height
                val heightModifier = when (params.launchMode) {
                    is ManageFundsComponent.LaunchMode.ChooseToken,
                    is ManageFundsComponent.LaunchMode.FilteredByRawId,
                    -> Modifier.modalHeightFromMeasure(isFullHeight = true)
                    is ManageFundsComponent.LaunchMode.TokenActionsOnly -> Modifier.reportMeasuredHeight()
                }
                ManageFundsAnimatedContent(route = route, modifier = heightModifier)
            },
        )
    }

    @Composable
    private fun ManageFundsAnimatedContent(route: ManageFundsModel.UiRoute, modifier: Modifier = Modifier) {
        AnimatedContent(
            targetState = route,
            modifier = modifier,
            transitionSpec = { fadeIn().togetherWith(fadeOut()) },
            contentKey = { key -> key::class },
            label = "ManageFundsContentAnimation",
        ) { animatedRoute ->
            ManageFundsRouteContent(
                route = animatedRoute,
                shouldFillHeight = !isCompactTokenActions &&
                    animatedRoute.uiSpec(model.flowType).shouldFillHeight,
            )
        }
    }

    @Composable
    private fun ManageFundsRouteContent(route: ManageFundsModel.UiRoute, shouldFillHeight: Boolean) {
        val spec = route.uiSpec(model.flowType)
        val horizontalPadding = if (spec.shouldApplyHorizontalPadding) {
            Modifier.padding(horizontal = 16.dp)
        } else {
            Modifier
        }
        val sizeModifier = if (shouldFillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
        RenderRoute(route, horizontalPadding.then(sizeModifier))
    }

    @Composable
    private fun RenderRoute(route: ManageFundsModel.UiRoute, modifier: Modifier = Modifier) {
        when (route) {
            ManageFundsModel.UiRoute.Loading -> Unit
            ManageFundsModel.UiRoute.ChooseToken -> chooseTokenComponent?.Content(modifier)
            ManageFundsModel.UiRoute.UserPortfolio -> CompositionLocalProvider(
                LocalTangemBottomSheetContentBottomInset provides 16.dp,
            ) {
                // The step is not lazy, so the host scrolls it
                userPortfolioComponent.Content(modifier.verticalScroll(rememberScrollState()))
            }
            is ManageFundsModel.UiRoute.TokenActions -> tokenActionsComponent.Content(modifier)
        }
    }

    private fun ManageFundsModel.UiRoute.barTitle(): TextReference =
        if (this is ManageFundsModel.UiRoute.TokenActions) title else uiSpec(model.flowType).title

    @AssistedFactory
    interface Factory : ManageFundsComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: ManageFundsComponent.Params,
        ): DefaultManageFundsComponent
    }
}