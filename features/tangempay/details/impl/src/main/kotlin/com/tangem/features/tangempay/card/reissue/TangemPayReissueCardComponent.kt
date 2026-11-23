package com.tangem.features.tangempay.card.reissue

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.wallet.UserWalletId

internal class TangemPayReissueCardComponent(
    appComponentContext: AppComponentContext,
    private val params: Params,
) : ComposableBottomSheetComponent, AppComponentContext by appComponentContext {

    private val model: TangemPayReissueCardModel = getOrCreateModel(params = params)

    override fun dismiss() = model.onDismiss()

    @Composable
    override fun BottomSheet() {
        val state by model.state.collectAsStateWithLifecycle()
        TangemPayReissueCardContent(state)
    }

    data class Params(
        val listener: ReissueCardListener,
        val userWalletId: UserWalletId,
        val card: TangemPayCard,
    )
}

internal interface ReissueCardListener {
    fun onDismissReissueCard()
    fun onClickAddFunds()
}