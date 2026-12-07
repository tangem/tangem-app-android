package com.tangem.features.jointaccount.compromised

import com.tangem.domain.models.wallet.UserWalletId

/** What every entry to a joint account whose composition does not verify shows instead of opening it */
interface JointAccountCompromisedAlert {

    fun show(userWalletId: UserWalletId)

    /**
     * Shows the alert when [accountId] is a joint account whose composition does not verify.
     *
     * @return `true` when the account must not be opened: the alert was shown, or the account's owner key is not
     * derived yet — that one is blocked silently
     */
    suspend fun showIfCompromised(userWalletId: UserWalletId, accountId: String): Boolean
}