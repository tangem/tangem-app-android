package com.tangem.domain.feedback.models

import kotlinx.serialization.Serializable

/**
 * The swap a support chat is opened about. Attached to the chat as Usedesk additional fields, so support sees the
 * deal in the ticket card without asking the user. Every group is one line of `Key: value` pairs joined by `; `.
 *
 * @property swapId Express id of the swap (`txId`), the key support looks the deal up by.
 * @property details Provider, status, provider-side id and creation time.
 * @property route What is swapped from and to: symbol, network and contract.
 * @property amounts Amounts sent and received, with the decimals of each side.
 * @property hashes Pay-in and pay-out transaction hashes.
 * @property addresses Pay-out and refund addresses.
 */
@Serializable
data class SupportChatSwapInfo(
    val swapId: String,
    val details: String,
    val route: String,
    val amounts: String,
    val hashes: String,
    val addresses: String,
) {

    // Navigation logs a route with toString() into the exportable log file, which must not carry the deal's data
    override fun toString(): String = "SupportChatSwapInfo(redacted)"
}