package com.tangem.scenarios

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.MoneyAccountSpeiQuoteRecipient
import com.tangem.common.constants.TangemPayBankRoute
import com.tangem.common.utils.findWireMockRequestBodies
import com.tangem.common.utils.findWireMockRequestBodiesNewestFirst
import com.tangem.common.utils.findWireMockRequestHeaderValuesNewestFirst
import com.tangem.common.utils.getWireMockRequestCount
import com.tangem.screens.VirtualAccountRequisitesBottomSheetPageObject
import com.tangem.screens.moneyaccount.onMoneyAccountAddFundsSheet
import com.tangem.screens.onVirtualAccountRequisitesBottomSheet
import com.tangem.screens.tangempay.TangemPayBankWithdrawField
import com.tangem.screens.tangempay.onTangemPayBankWithdrawFormScreen
import io.qameta.allure.kotlin.Allure.step
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

fun BaseTestCase.openMoneyAccountSpeiRecipientForm(amount: String, speiRoute: TangemPayBankRoute) {
    step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
    enterTangemPayBankWithdrawAmount(amount)
    chooseTangemPayBankWithdrawRoute(speiRoute)
    step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
    step("Assert 'CLABE' field is displayed") {
        awaitSuccess {
            onTangemPayBankWithdrawFormScreen { field(TangemPayBankWithdrawField.Clabe).assertIsDisplayed() }
        }
    }
}

fun BaseTestCase.openMoneyAccountMxnBankDetails(clabe: String) {
    step("Click on 'From a bank account' option") {
        onMoneyAccountAddFundsSheet { bankTransferOption.performClick() }
    }
    step("Assert 'Account details' screen with CLABE '$clabe' is displayed") {
        awaitSuccess {
            onVirtualAccountRequisitesBottomSheet {
                requisiteValue(VirtualAccountRequisitesBottomSheetPageObject.CLABE).assertTextEquals(clabe)
            }
        }
        onVirtualAccountRequisitesBottomSheet { accountDetailsTitle.assertIsDisplayed() }
    }
}

fun countMoneyAccountSpeiQuotes(): Int = getWireMockRequestCount("POST", BANK_OFFRAMP_QUOTE_ENDPOINT)

fun countMoneyAccountSpeiQuotes(recipient: MoneyAccountSpeiQuoteRecipient): Int =
    findWireMockRequestBodies(method = "POST", urlPath = BANK_OFFRAMP_QUOTE_ENDPOINT)
        .count { body -> body.toMoneyAccountSpeiQuoteRecipient() == recipient }

fun BaseTestCase.assertMoneyAccountSpeiQuoteSent(recipient: MoneyAccountSpeiQuoteRecipient, countBefore: Int) {
    awaitSuccess {
        if (countMoneyAccountSpeiQuotes(recipient) <= countBefore) {
            throw AssertionError("The SPEI quote for $recipient should be sent")
        }
    }
}

fun BaseTestCase.assertMoneyAccountSpeiQuoteRequested(countBefore: Int) {
    awaitSuccess {
        if (countMoneyAccountSpeiQuotes() <= countBefore) {
            throw AssertionError("The SPEI quote should be requested")
        }
    }
}

fun assertMoneyAccountSpeiQuotesCarryIdempotencyKey(quotesBefore: Int) {
    val keys = findMoneyAccountSpeiQuoteIdempotencyKeysSince(quotesBefore)
    assertTrue("A SPEI quote should be requested", keys.isNotEmpty())
    assertTrue("Every SPEI quote should carry '$IDEMPOTENCY_KEY_HEADER', got $keys", keys.none(String::isBlank))
}

private fun findMoneyAccountSpeiQuoteIdempotencyKeysSince(quotesBefore: Int): List<String> {
    val keys = findWireMockRequestHeaderValuesNewestFirst("POST", BANK_OFFRAMP_QUOTE_ENDPOINT, IDEMPOTENCY_KEY_HEADER)
    return keys.take((keys.size - quotesBefore).coerceAtLeast(0))
}

fun countMoneyAccountSpeiTransfers(): Int = getWireMockRequestCount("POST", BANK_OFFRAMP_TRANSFER_ENDPOINT)

fun assertMoneyAccountSpeiTransferSentOnceWithOnlyQuoteId(quoteId: String, transfersBefore: Int) {
    val bodies = findMoneyAccountSpeiTransferBodiesSince(transfersBefore)
    assertEquals("The SPEI transfer should be requested once", 1, bodies.size)
    val body = bodies.single()
    assertEquals(listOf(QUOTE_ID_KEY), body.keys().asSequence().toList())
    assertEquals(quoteId, body.getString(QUOTE_ID_KEY))
}

private fun findMoneyAccountSpeiTransferBodiesSince(transfersBefore: Int): List<JSONObject> {
    val bodies = findWireMockRequestBodiesNewestFirst("POST", BANK_OFFRAMP_TRANSFER_ENDPOINT)
    return bodies.take((bodies.size - transfersBefore).coerceAtLeast(0)).map(::JSONObject)
}

private fun String.toMoneyAccountSpeiQuoteRecipient(): MoneyAccountSpeiQuoteRecipient? = runCatching {
    val details = JSONObject(this).getJSONObject("bank_account").getJSONObject("details")
    val beneficiary = details.getJSONObject("beneficiary")
    MoneyAccountSpeiQuoteRecipient(
        currency = details.getString("currency"),
        rail = details.getString("rail"),
        isThirdParty = details.getBoolean("third_party"),
        accountNumber = details.getString("account_number"),
        firstName = beneficiary.getString("first_name"),
        lastName = beneficiary.getString("last_name"),
    )
}.getOrNull()

private const val BANK_OFFRAMP_QUOTE_ENDPOINT = "/bff-v2/v1/account/bank-offramp/quote"
private const val BANK_OFFRAMP_TRANSFER_ENDPOINT = "/bff-v2/v1/account/bank-offramp/transfer"
private const val IDEMPOTENCY_KEY_HEADER = "X-Idempotency-Key"
private const val QUOTE_ID_KEY = "quote_id"