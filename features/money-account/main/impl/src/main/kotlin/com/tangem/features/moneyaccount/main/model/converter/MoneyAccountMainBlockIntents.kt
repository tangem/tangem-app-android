package com.tangem.features.moneyaccount.main.model.converter

import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.TermsDocument
import com.tangem.domain.models.wallet.UserWalletId

internal interface MoneyAccountMainBlockIntents {

    fun onMoneyAccountNotStartedClicked(userWalletId: UserWalletId)

    fun onMoneyAccountActivatingClicked()

    fun onMoneyAccountVerificationClicked()

    fun onMoneyAccountCompleteVerificationClicked(userWalletId: UserWalletId, orderId: String, verificationUrl: String)

    fun onMoneyAccountCompleteAdditionalKycClicked(userWalletId: UserWalletId)

    fun onMoneyAccountAcceptTermsClicked(
        userWalletId: UserWalletId,
        orderId: String,
        termsDocuments: List<TermsDocument>,
    )

    fun onMoneyAccountSignWalletMessageClicked(userWalletId: UserWalletId, orderId: String)

    fun onMoneyAccountFailedClicked(userWalletId: UserWalletId, customerId: String)

    fun onMoneyAccountClicked(userWalletId: UserWalletId)
}