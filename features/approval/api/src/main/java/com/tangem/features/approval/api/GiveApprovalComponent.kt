package com.tangem.features.approval.api

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.decompose.ComposableModularContentComponent
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId

interface GiveApprovalComponent : ComposableBottomSheetComponent, ComposableModularContentComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val cryptoCurrencyStatus: CryptoCurrencyStatus,
        val feeCryptoCurrencyStatus: CryptoCurrencyStatus,
        val amount: String,
        val spenderAddress: String,
        val amountFooter: TextReference,
        val feeFooter: TextReference,
        val isHoldToConfirm: Boolean = false,
        val isResetApproval: Boolean = false,
        val isTronGaslessSupported: Boolean = false,
        val isExactApprovalOnly: Boolean = false,
        val isFeePaidOnlyInToken: Boolean = false,
        val callback: Callback,
    )

    interface Callback {
        fun onApproveClick()
        fun onApproveDone()
        fun onApproveFailed()
        fun onCancelClick()
    }

    interface Factory {
        fun create(context: AppComponentContext, params: Params): GiveApprovalComponent
    }
}