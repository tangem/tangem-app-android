package com.tangem.features.moneyaccount.main.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.TermsDocument
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.moneyaccount.main.model.MoneyAccountTermsModel
import com.tangem.features.moneyaccount.main.ui.MoneyAccountTermsBottomSheet
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class MoneyAccountTermsComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: Params,
) : ComposableBottomSheetComponent, AppComponentContext by context {

    private val model: MoneyAccountTermsModel = getOrCreateModel(params = params)

    override fun dismiss() {
        model.onDismiss()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.uiState.collectAsStateWithLifecycle()
        MoneyAccountTermsBottomSheet(state = state)
    }

    data class Params(
        val userWalletId: UserWalletId,
        val orderId: String,
        val termsDocuments: List<TermsDocument>,
        val callback: ModelCallback,
    )

    interface ModelCallback {
        fun onTermsDismiss()
    }

    @AssistedFactory
    interface Factory {
        fun create(context: AppComponentContext, params: Params): MoneyAccountTermsComponent
    }
}