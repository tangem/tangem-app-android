package com.tangem.domain.feedback.pay

import com.tangem.utils.annotations.RemoveWithToggle

enum class PaySupportSource(
    val id: String,
    val destination: PaySupportDestination,
    val topic: String,
    val openedFrom: String,
) {
    PAY_MAIN_MENU(
        id = "pay_main_menu",
        destination = PaySupportDestination.L1,
        topic = "General question",
        openedFrom = "Pay main (⋯ menu)",
    ),
    CARD_SCREEN_MENU(
        id = "card_screen_menu",
        destination = PaySupportDestination.L1,
        topic = "Card",
        openedFrom = "Card screen (⋯ menu)",
    ),
    CARD_SCREEN_FOOTER(
        id = "card_screen_footer",
        destination = PaySupportDestination.L1,
        topic = "Card delivery",
        openedFrom = "Card screen (Contact support button)",
    ),
    PAY_MAIN_FAILED_TO_ISSUE_BANNER(
        id = "pay_main_failed_to_issue_banner",
        destination = PaySupportDestination.L1,
        topic = "Card issuing",
        openedFrom = "Pay main (Failed to issue card banner)",
    ),

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    VIRTUAL_ACCOUNT_ERROR(
        id = "virtual_account_error",
        destination = PaySupportDestination.DESK,
        topic = "Banking details",
        openedFrom = "Virtual account (banking details error)",
    ),
    KYC_REJECTED_POPUP(
        id = "kyc_rejected_popup",
        destination = PaySupportDestination.DESK,
        topic = "Verification",
        openedFrom = "KYC rejected (popup)",
    ),
    CLOSE_CARD_ERROR(
        id = "close_card_error",
        destination = PaySupportDestination.L1,
        topic = "Card closing",
        openedFrom = "Close card error",
    ),
    MONEY_ACCOUNT_FAILED(
        id = "money_account_failed",
        destination = PaySupportDestination.L1,
        topic = "Money account",
        openedFrom = "Money Account (account failed popup)",
    ),
    WITHDRAWAL_ERROR(
        id = "withdrawal_error",
        destination = PaySupportDestination.L1,
        topic = "Withdrawal",
        openedFrom = "Withdrawal (provider error)",
    ),
    MONEY_ACCOUNT_MENU(
        id = "money_account_menu",
        destination = PaySupportDestination.L1,
        topic = "Money account",
        openedFrom = "Money Account (menu)",
    ),
    TRANSACTION_DETAILS(
        id = "transaction_details",
        destination = PaySupportDestination.L1,
        topic = "Transaction",
        openedFrom = "Transaction details",
    ),
    REGION_UNAVAILABLE_POPUP(
        id = "region_unavailable_popup",
        destination = PaySupportDestination.L1,
        topic = "Region",
        openedFrom = "Region unavailable (popup)",
    ),
}