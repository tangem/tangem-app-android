package com.tangem.domain.moneyaccount.model

sealed interface AccountIssueWalletSignResult {
    data object Signed : AccountIssueWalletSignResult
    data object Cancelled : AccountIssueWalletSignResult
}