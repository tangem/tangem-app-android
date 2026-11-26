package com.tangem.features.tangempay.model.converter

import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.domain.models.wallet.UserWalletId

internal interface TangemPayMainBlockIntents {

    fun openDetails(status: AccountStatus.Payment)

    fun onKycProgressClicked(userWalletId: UserWalletId)

    fun onKycRequiredClicked(
        userWalletId: UserWalletId,
        customerId: String?,
        customerResidency: TangemPayCustomerResidency?,
    )

    fun onVerifiedClicked(userWalletId: UserWalletId)

    fun onKycRejectedClicked(userWalletId: UserWalletId, customerId: String)

    fun onGroupClick(accountId: AccountId, isExpanded: Boolean)
}