package com.tangem.features.yield.supply.impl.subcomponents.stopearning

import androidx.compose.foundation.background
import com.tangem.core.res.R
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorComponent
import com.tangem.features.yield.supply.impl.common.YieldSupplyFeeCurrencySelector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.tangem.common.ui.blockaid.BlockaidBottomSheetComponent
import com.tangem.common.ui.cosign.CosignRequestBanner
import com.tangem.common.ui.userwallet.ext.walletInterationIcon
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.components.HoldToConfirmButton
import com.tangem.core.ui.components.PrimaryButtonIconEnd
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.components.bottomsheets.modal.TangemModalBottomSheetTitle
import com.tangem.core.ui.components.bottomsheets.modal.TangemModalBottomSheetWithFooter
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.test.YieldSupplyTestTags
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.features.yield.supply.impl.common.entity.YieldSupplyActionUM
import com.tangem.features.yield.supply.impl.common.ui.YieldSupplyActionContent
import com.tangem.features.yield.supply.impl.subcomponents.notifications.YieldSupplyNotificationsComponent
import com.tangem.features.yield.supply.impl.subcomponents.stopearning.model.YieldSupplyStopEarningModel
import kotlinx.coroutines.flow.StateFlow
import com.tangem.core.ui.R as CoreUiR

@Suppress("MagicNumber")
internal class YieldSupplyStopEarningComponent(
    private val appComponentContext: AppComponentContext,
    private val params: Params,
) : ComposableBottomSheetComponent, AppComponentContext by appComponentContext {

    private val model: YieldSupplyStopEarningModel = getOrCreateModel(params = params)

    private val yieldSupplyNotificationsComponent = YieldSupplyNotificationsComponent(
        appComponentContext = child("yieldSupplyExitNotifications"),
        params = YieldSupplyNotificationsComponent.Params(
            userWalletId = params.userWallet.walletId,
            cryptoCurrencyStatusFlow = params.cryptoCurrencyStatusFlow,
            feeCryptoCurrencyStatusFlow = model.feeCryptoCurrencyStatusFlow,
            account = params.account,
            callback = model,
        ),
    )

    private val feeCurrencySelector = YieldSupplyFeeCurrencySelector(
        context = this,
        feeSelectorComponentFactory = params.feeSelectorComponentFactory,
        createParams = model::createFeeSelectorParams,
        onPicked = model::onFeeCurrencyPicked,
    )

    private val jointBlockaidSlot = childSlot(
        key = "yieldSupplyJointBlockaid",
        source = model.jointRequestDelegate.blockaidNavigation,
        serializer = null,
        handleBackButton = false,
        childFactory = { sheet, _ ->
            BlockaidBottomSheetComponent(state = model.jointRequestDelegate.blockaidSheetUM(sheet))
        },
    )

    override fun dismiss() {
        params.callback.onDismissClick()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.uiState.collectAsStateWithLifecycle()
        val jointBanner by model.jointBanner.collectAsStateWithLifecycle()
        val jointBlockaid by jointBlockaidSlot.subscribeAsState()
        val buttonText = stringResourceSafe(
            if (model.isJointRequest) R.string.joint_account_send_create_request else R.string.common_confirm,
        )
        val config = remember {
            TangemBottomSheetConfig(
                isShown = true,
                onDismissRequest = params.callback::onDismissClick,
                content = TangemBottomSheetConfigContent.Empty,
            )
        }

        TangemModalBottomSheetWithFooter<TangemBottomSheetConfigContent.Empty>(
            config = config,
            containerColor = TangemTheme.colors3.bg.primary,
            title = {
                TangemModalBottomSheetTitle(
                    endIconRes = CoreUiR.drawable.ic_close_24,
                    onEndClick = params.callback::onDismissClick,
                )
            },
            footer = { Footer(state = state, text = buttonText) },
            content = {
                YieldSupplyActionContent(
                    yieldSupplyActionUM = state,
                    onFooterClick = model::onReadMoreClick,
                    yieldSupplyNotificationsComponent = yieldSupplyNotificationsComponent,
                    onFeeClick = feeCurrencySelector::show,
                    banner = jointBanner?.let { bannerUM -> { CosignRequestBanner(state = bannerUM) } },
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(TangemTheme.colors3.bg.accent.yellow.copy(0.1f), CircleShape),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(CoreUiR.drawable.ic_alert_triangle_20),
                            contentDescription = null,
                            tint = TangemTheme.colors3.icon.accent.yellow,
                            modifier = Modifier
                                .padding(12.dp)
                                .size(32.dp),
                        )
                    }
                }
            },
        )
        feeCurrencySelector.BottomSheet()
        jointBlockaid.child?.instance?.BottomSheet()
    }

    @Composable
    private fun Footer(state: YieldSupplyActionUM, text: String) {
        val modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag(YieldSupplyTestTags.STOP_EARNING_CONFIRM_BUTTON)

        if (state.isHoldToConfirmEnabled) {
            HoldToConfirmButton(
                text = text,
                onConfirm = model::onClick,
                enabled = state.isPrimaryButtonEnabled,
                isLoading = state.isTransactionSending,
                modifier = modifier,
            )
        } else {
            PrimaryButtonIconEnd(
                text = text,
                onClick = model::onClick,
                iconResId = walletInterationIcon(params.userWallet),
                enabled = state.isPrimaryButtonEnabled,
                showProgress = state.isTransactionSending,
                modifier = modifier,
            )
        }
    }

    data class Params(
        val userWallet: UserWallet,
        val cryptoCurrencyStatusFlow: StateFlow<CryptoCurrencyStatus>,
        val account: AccountKind,
        val callback: ModelCallback,
        val feeSelectorComponentFactory: FeeSelectorComponent.Factory,
    )

    interface ModelCallback {
        fun onDismissClick()
        fun onTransactionProgress(inProgress: Boolean)
        fun onStopEarningTransactionSent()
    }
}