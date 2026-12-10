package com.tangem.features.yield.supply.impl.subcomponents.startearning

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.tangem.common.ui.blockaid.BlockaidBottomSheetComponent
import com.tangem.common.ui.cosign.CosignRequestBanner
import com.tangem.core.ui.R
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.common.ui.userwallet.ext.walletInterationIcon
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.components.HoldToConfirmButton
import com.tangem.core.ui.components.PrimaryButtonIconEnd
import com.tangem.core.ui.components.bottomsheets.modal.TangemModalBottomSheetTitle
import com.tangem.core.ui.components.currency.icon.CurrencyIcon
import com.tangem.core.ui.decompose.ComposableModularContentComponent
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.test.YieldSupplyTestTags
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorComponent
import com.tangem.features.yield.supply.impl.common.YieldSupplyFeeCurrencySelector
import com.tangem.features.yield.supply.impl.common.entity.YieldSupplyActionUM
import com.tangem.features.yield.supply.impl.common.entity.YieldSupplyFeeUM
import com.tangem.features.yield.supply.impl.common.ui.YieldSupplyActionContent
import com.tangem.features.yield.supply.impl.subcomponents.notifications.YieldSupplyNotificationsComponent
import com.tangem.features.yield.supply.impl.subcomponents.startearning.model.YieldSupplyStartEarningModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import com.tangem.core.res.R as CoreResR

internal class YieldSupplyStartEarningComponent(
    private val appComponentContext: AppComponentContext,
    private val params: Params,
) : ComposableModularContentComponent, AppComponentContext by appComponentContext {

    private val model: YieldSupplyStartEarningModel = getOrCreateModel(params = params)

    private val yieldSupplyNotificationsComponent = YieldSupplyNotificationsComponent(
        appComponentContext = child("yieldSupplyEnterNotifications"),
        params = YieldSupplyNotificationsComponent.Params(
            userWalletId = params.userWalletId,
            cryptoCurrencyStatusFlow = model.cryptoCurrencyStatusFlow,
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

    init {
        model.uiState.onEach(params.callback::onResult).launchIn(componentScope)
    }

    @Composable
    override fun Title() {
        TangemModalBottomSheetTitle(
            endIconRes = R.drawable.ic_close_24,
            onEndClick = params.callback::onBackClick,
        )
    }

    @Suppress("MagicNumber")
    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val jointBanner by model.jointBanner.collectAsStateWithLifecycle()
        val jointBlockaid by jointBlockaidSlot.subscribeAsState()

        YieldSupplyActionContent(
            yieldSupplyActionUM = state,
            onFooterClick = params.callback::onFeePolicyClick,
            enableFooterClick = state.yieldSupplyFeeUM is YieldSupplyFeeUM.Content,
            yieldSupplyNotificationsComponent = yieldSupplyNotificationsComponent,
            onFeeClick = feeCurrencySelector::show,
            banner = jointBanner?.let { bannerUM -> { CosignRequestBanner(state = bannerUM) } },
            modifier = modifier,
        ) {
            Box(
                modifier = Modifier
                    .width(80.dp)
                    .padding(vertical = 1.dp),
            ) {
                CurrencyIcon(
                    state = state.currencyIconState,
                    shouldDisplayNetwork = false,
                    iconSize = 48.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(48.dp))
                        .align(Alignment.CenterStart),
                )
                Image(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_aave_36),
                    contentDescription = null,
                    modifier = Modifier
                        .background(TangemTheme.colors3.bg.primary, RoundedCornerShape(51.dp))
                        .padding(3.dp)
                        .size(48.dp)
                        .align(Alignment.CenterEnd),
                )
            }
        }
        feeCurrencySelector.BottomSheet()
        jointBlockaid.child?.instance?.BottomSheet()
    }

    @Composable
    override fun Footer() {
        val state by model.uiState.collectAsStateWithLifecycle()
        val textRes = if (model.isJointRequest) {
            CoreResR.string.joint_account_send_create_request
        } else {
            CoreResR.string.yield_module_start_earning
        }
        val text = stringResourceSafe(textRes)

        val modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag(YieldSupplyTestTags.START_EARNING_BUTTON)

        if (state.isHoldToConfirmEnabled) {
            HoldToConfirmButton(
                text = text,
                onConfirm = model::onClick,
                enabled = state.isPrimaryButtonEnabled,
                isLoading = state.isTransactionSending,
                modifier = modifier,
            )
        } else {
            val icon = if (state.isPrimaryButtonEnabled) {
                walletInterationIcon(model.userWallet)
            } else {
                null
            }
            PrimaryButtonIconEnd(
                text = text,
                onClick = model::onClick,
                enabled = state.isPrimaryButtonEnabled,
                iconResId = icon,
                showProgress = state.isTransactionSending,
                modifier = modifier,
            )
        }
    }

    data class Params(
        val userWalletId: UserWalletId,
        val cryptoCurrency: CryptoCurrency,
        val account: AccountKind,
        val yieldSupplyActionUM: YieldSupplyActionUM,
        val callback: ModelCallback,
        val feeSelectorComponentFactory: FeeSelectorComponent.Factory,
    )

    interface ModelCallback {
        fun onResult(yieldSupplyActionUM: YieldSupplyActionUM)
        fun onBackClick()
        fun onFeePolicyClick()
        fun onTransactionSent()
    }
}