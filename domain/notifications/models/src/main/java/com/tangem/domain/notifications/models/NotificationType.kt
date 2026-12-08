package com.tangem.domain.notifications.models

enum class NotificationType(val type: String) {
    Promo("promo"),
    IncomeTransactions("income_transaction"),
    SwapStatus("swap_status_update"),
    OnrampStatus("onramp_status_update"),
    JointMembers("joint_members"),
    JointOverview("joint_overview"),
    JointTx("joint_tx"),
    JointTxSent("joint_tx_sent"),
    JointTokens("joint_tokens"),
    VaultWithdrawalCompleted("vault_withdrawal_completed"),
    VaultWithdrawalReturned("vault_withdrawal_returned"),
    SupportMessage("support_message"),
    Unknown("unknown"),
    ;

    val isVaultWithdrawal: Boolean
        get() = this == VaultWithdrawalCompleted || this == VaultWithdrawalReturned

    companion object {
        fun getType(type: String?): NotificationType {
            return entries.firstOrNull { it.type == type } ?: Unknown
        }
    }
}