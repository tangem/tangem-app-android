package com.tangem.features.yield.supply.impl.subcomponents.stopearning

import androidx.compose.foundation.background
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
import com.tangem.features.yield.supply.impl.R
import com.tangem.features.yield.supply.impl.common.ui.YieldSupplyActionContent
import com.tangem.features.yield.supply.impl.subcomponents.notifications.YieldSupplyNotificationsComponent
import com.tangem.features.yield.supply.impl.subcomponents.stopearning.model.YieldSupplyStopEarningModel
import kotlinx.coroutines.flow.StateFlow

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

    override fun dismiss() {
        params.callback.onDismissClick()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.uiState.collectAsStateWithLifecycle()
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
                    endIconRes = R.drawable.ic_close_24,
                    onEndClick = params.callback::onDismissClick,
                )
            },
            footer = {
                val modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .testTag(YieldSupplyTestTags.STOP_EARNING_CONFIRM_BUTTON)

                if (state.isHoldToConfirmEnabled) {
                    HoldToConfirmButton(
                        text = stringResourceSafe(R.string.common_confirm),
                        onConfirm = model::onClick,
                        enabled = state.isPrimaryButtonEnabled,
                        isLoading = state.isTransactionSending,
                        modifier = modifier,
                    )
                } else {
                    PrimaryButtonIconEnd(
                        text = stringResourceSafe(R.string.common_confirm),
                        onClick = model::onClick,
                        iconResId = walletInterationIcon(params.userWallet),
                        enabled = state.isPrimaryButtonEnabled,
                        showProgress = state.isTransactionSending,
                        modifier = modifier,
                    )
                }
            },
            content = {
                YieldSupplyActionContent(
                    yieldSupplyActionUM = state,
                    onFooterClick = model::onReadMoreClick,
                    yieldSupplyNotificationsComponent = yieldSupplyNotificationsComponent,
                    onFeeClick = feeCurrencySelector::show,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(TangemTheme.colors3.bg.accent.yellow.copy(0.1f), CircleShape),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_alert_triangle_20),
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