package com.tangem.scenarios

import com.tangem.common.BaseTestCase
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import com.tangem.common.constants.TestConstants.HOLD_DURATION_MS
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.utils.findWireMockRequestBodiesByPathPattern
import com.tangem.common.utils.findWireMockRequestUrls
import com.tangem.screens.onGiveApprovalBottomSheet
import org.json.JSONObject
import java.math.BigInteger
import org.junit.Assert.assertTrue

fun countExpressQuoteRequests(providerId: String, fromAmount: String): Int =
    findWireMockRequestUrls(method = "GET", urlPath = "/v[12]/exchange-quote").count { url ->
        "providerId=$providerId" in url && "fromAmount=$fromAmount" in url
    }

fun BaseTestCase.awaitExpressQuoteRequests(providerId: String, fromAmount: String, moreThan: Int = 0) {
    awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
        val count = countExpressQuoteRequests(providerId, fromAmount)
        assertTrue(
            "Quote of '$providerId' for '$fromAmount' requested $count times, expected > $moreThan",
            count > moreThan,
        )
    }
}

fun BaseTestCase.awaitExpressDataRequest(providerId: String, fromAmount: String) {
    awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
        val found = findWireMockRequestUrls(method = "GET", urlPath = "/v[12]/exchange-data").any { url ->
            "providerId=$providerId" in url && "fromAmount=$fromAmount" in url
        }
        assertTrue("Swap data of '$providerId' for '$fromAmount' was not requested", found)
    }
}

private const val TRON_GASLESS_SUBMIT_PATH = "/gasless/api/v1/tron/transaction/submit"

fun countTronGaslessSubmits(): Int = findWireMockRequestUrls(method = "POST", urlPath = TRON_GASLESS_SUBMIT_PATH).size

fun BaseTestCase.holdToApprove() {
    awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
        onGiveApprovalBottomSheet { approveButton.assertIsEnabled() }
    }
    onGiveApprovalBottomSheet {
        approveButton.performTouchInput { longClick(durationMillis = HOLD_DURATION_MS) }
    }
}

private const val TRON_GASLESS_ESTIMATE_PATH = "/gasless/api/v1/tron/transaction/estimate"

fun countTronGaslessSwapEstimates(amount: String): Int =
    findWireMockRequestBodiesByPathPattern(method = "POST", urlPathPattern = TRON_GASLESS_ESTIMATE_PATH)
        .map(::JSONObject)
        .count { body -> body.has("swap") && body.getString("amount") == amount }

private const val APPROVE_SELECTOR = "095ea7b3"
private const val HEX_RADIX = 16

fun findTronGaslessApproveAmounts(): List<BigInteger> {
    val approveCallData = Regex("$APPROVE_SELECTOR[0-9a-f]{64}([0-9a-f]{64})", RegexOption.IGNORE_CASE)
    return findWireMockRequestBodiesByPathPattern(method = "POST", urlPathPattern = TRON_GASLESS_SUBMIT_PATH)
        .flatMap { body -> approveCallData.findAll(body).map { match -> BigInteger(match.groupValues[1], HEX_RADIX) } }
        .toList()
}