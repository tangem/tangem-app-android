package com.tangem.feature.tokendetails.offramp.usdaccount

import com.tangem.domain.core.flow.FlowSupplier
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId

internal interface UsdAccountSellSupplier : FlowSupplier<UserWalletId, UsdAccountSellStatusUpdate> {
    val isEnabled: Boolean

    suspend fun resolve(userWalletId: UserWalletId): UsdAccountSellStatus?

    suspend fun refreshActiveAccount(userWalletId: UserWalletId): UsdAccountSellStatus.Active?
}

internal sealed interface UsdAccountSellStatusUpdate {
    data object Unconfirmed : UsdAccountSellStatusUpdate
    data class Confirmed(val status: UsdAccountSellStatus?) : UsdAccountSellStatusUpdate
}

internal sealed interface UsdAccountSellStatus {
    data object None : UsdAccountSellStatus
    data object VerificationInProgress : UsdAccountSellStatus
    data class Rejected(val customerId: String) : UsdAccountSellStatus
    data class Active(val account: MoneyAccountStatusValue.Account.Active) : UsdAccountSellStatus
}