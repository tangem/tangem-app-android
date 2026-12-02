package com.tangem.common.utils

import android.net.Uri
import com.tangem.datasource.remote.interceptors.WireMockRedirectInterceptor
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import com.tangem.utils.logging.TangemLogger
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val DEFAULT_WIREMOCK_URL = "[REDACTED_ENV_URL]"
private const val ADMIN_TIMEOUT_SECONDS = 3L

/**
 * Shared client for the WireMock admin API. The timeouts are short on purpose: these calls run before and
 * during every test, so the default 10s connect + 10s read would add minutes to a suite whenever the
 * instance is unreachable — and an admin call that slow is a broken instance, not a slow one.
 */
private val adminClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(ADMIN_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    .readTimeout(ADMIN_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    .build()

/**
 * Returns the WireMock base URL to use.
 */
private fun getWireMockBaseUrl(): String =
    WireMockRedirectInterceptor.overriddenBaseUrl ?: DEFAULT_WIREMOCK_URL

/**
 * Method uses to set WireMock scenario state
 * @param scenarioName Name of the scenario to modify
 * @param state The target state to set (must be one of the scenario's possibleStates)
 * @param baseUrl WireMock base URL (defaults to local override if set, otherwise remote)
 * @return true if state was set successfully, false otherwise
 */
fun setWireMockScenarioState(
    scenarioName: String,
    state: String,
    baseUrl: String = getWireMockBaseUrl()
): Boolean {
    TangemLogger.i("=== WireMock Scenario Set ===")
    TangemLogger.i("Setting scenario '$scenarioName' to state: $state")
    val json = JSONObject().put("state", state).toString()
    val mediaType = "application/json".toMediaType()

    val request = Request.Builder()
        .url("$baseUrl/__admin/scenarios/$scenarioName/state")
        .put(json.toRequestBody(mediaType))
        .build()

    return try {
        adminClient.newCall(request).execute().use { response ->
            val body = response.body?.string() ?: ""
            TangemLogger.d("WireMock scenario request URL: ${request.url}")
            TangemLogger.d("WireMock scenario request body: $json")
            TangemLogger.d("WireMock scenario response: ${response.code} - ${response.message}")
            TangemLogger.d("WireMock scenario response body: $body")
            response.isSuccessful
        }
    } catch (e: IOException) {
        TangemLogger.e("WireMock scenario error", e)
        false
    }
}

/**
 * Counts requests matching [method] and [urlPathPattern] in the WireMock journal (`/__admin/requests/count`).
 * @param method HTTP method to match (e.g. "POST")
 * @param urlPathPattern Regex matched against the request URL path (e.g. "/v1/exchange-sent")
 * @param baseUrl WireMock base URL (defaults to local override if set, otherwise remote)
 * @return number of matching requests, or 0 if the journal could not be queried
 */
fun getWireMockRequestCount(
    method: String,
    urlPathPattern: String,
    bodyContains: List<String> = emptyList(),
    baseUrl: String = getWireMockBaseUrl(),
): Int {
    // Build via JSONObject so a regex urlPathPattern with quotes/backslashes stays valid JSON.
    val json = JSONObject()
        .put("method", method)
        .put("urlPathPattern", urlPathPattern)
        .apply {
            if (bodyContains.isNotEmpty()) {
                val patterns = JSONArray()
                bodyContains.forEach { patterns.put(JSONObject().put("contains", it)) }
                put("bodyPatterns", patterns)
            }
        }
        .toString()
    val mediaType = "application/json".toMediaType()

    val request = Request.Builder()
        .url("$baseUrl/__admin/requests/count")
        .post(json.toRequestBody(mediaType))
        .build()

    return try {
        adminClient.newCall(request).execute().use { response ->
            val body = response.body?.string() ?: ""
            TangemLogger.d("WireMock request count response: ${response.code} - $body")
            if (response.isSuccessful) JSONObject(body).getInt("count") else 0
        }
    } catch (e: IOException) {
        TangemLogger.e("WireMock request count error", e)
        0
    } catch (e: JSONException) {
        TangemLogger.e("WireMock request count: unexpected response body", e)
        0
    }
}

/**
 * Counts requests matching [method], [urlPath] and an exact query parameter value in the WireMock
 * journal (`/__admin/requests/count`).
 *
 * Unlike [getWireMockRequestCount], which only sees the path, this asserts on a query parameter —
 * e.g. that a pagination request carried a specific cursor.
 *
 * @param method HTTP method to match (e.g. "GET")
 * @param urlPath Request path regex, without the query string (e.g. "/bff-v2/v1/customer/transactions")
 * @param queryParam Query parameter name to match (e.g. "cursor")
 * @param queryValue Exact expected value of [queryParam]
 * @param baseUrl WireMock base URL (defaults to local override if set, otherwise remote)
 * @return number of matching requests, or 0 if the journal could not be queried
 */
fun getWireMockRequestCountByQueryParam(
    method: String,
    urlPath: String,
    queryParam: String,
    queryValue: String,
    baseUrl: String = getWireMockBaseUrl(),
): Int {
    // A queryParameters matcher instead of a urlPattern regex: no backslash escaping to get wrong.
    val json = JSONObject()
        .put("method", method)
        .put("urlPathPattern", urlPath)
        .put("queryParameters", JSONObject().put(queryParam, JSONObject().put("equalTo", queryValue)))
        .toString()
    val mediaType = "application/json".toMediaType()

    val request = Request.Builder()
        .url("$baseUrl/__admin/requests/count")
        .post(json.toRequestBody(mediaType))
        .build()

    return try {
        adminClient.newCall(request).execute().use { response ->
            val body = response.body?.string() ?: ""
            TangemLogger.d("WireMock request count ($queryParam=$queryValue): ${response.code} - $body")
            if (response.isSuccessful) JSONObject(body).getInt("count") else 0
        }
    } catch (e: IOException) {
        TangemLogger.e("WireMock request count (by query param) error", e)
        0
    } catch (e: JSONException) {
        TangemLogger.e("WireMock request count (by query param): unexpected response body", e)
        0
    }
}

/**
 * Returns the JSON bodies of the requests matching [method] and [urlPath] in the WireMock journal
 * (`/__admin/requests/find`).
 *
 * Use it when the assertion is about *what* the app sent rather than how often — e.g. that a withdrawal
 * named the chain and the token contract the user picked.
 *
 * @param method HTTP method to match (e.g. "POST")
 * @param urlPath Request path regex, without the query string
 * @param baseUrl WireMock base URL (defaults to local override if set, otherwise remote)
 * @return the matching request bodies in journal order, or an empty list if the journal could not be queried
 */
fun findWireMockRequestBodies(
    method: String,
    urlPath: String,
    baseUrl: String = getWireMockBaseUrl(),
): List<String> = findWireMockRequestBodies(
    requestPattern = JSONObject().put("method", method).put("urlPathPattern", urlPath),
    baseUrl = baseUrl,
)

fun findWireMockRequestBodiesByPathPattern(
    method: String,
    urlPathPattern: String,
    baseUrl: String = getWireMockBaseUrl(),
): List<String> = findWireMockRequestBodies(
    requestPattern = JSONObject().put("method", method).put("urlPathPattern", urlPathPattern),
    baseUrl = baseUrl,
)

fun findWireMockRequestTimestampsByQueryParam(
    method: String,
    urlPath: String,
    queryParam: String,
    queryValue: String,
    baseUrl: String = getWireMockBaseUrl(),
): List<Long> = findWireMockRequests(
    requestPattern = JSONObject()
        .put("method", method)
        .put("urlPathPattern", urlPath)
        .put("queryParameters", JSONObject().put(queryParam, JSONObject().put("equalTo", queryValue))),
    baseUrl = baseUrl,
).map { request -> request.getLong("loggedDate") }.sorted()

fun findWireMockRequestTimestamps(
    method: String,
    urlPath: String,
    baseUrl: String = getWireMockBaseUrl(),
): List<Long> = findWireMockRequests(
    requestPattern = JSONObject().put("method", method).put("urlPathPattern", urlPath),
    baseUrl = baseUrl,
).map { request -> request.getLong("loggedDate") }.sorted()

fun getWireMockRequestCountByHeaderWithoutQueryParam(
    method: String,
    urlPath: String,
    header: String,
    headerValue: String,
    absentQueryParam: String,
    baseUrl: String = getWireMockBaseUrl(),
): Int = findWireMockRequests(
    requestPattern = JSONObject()
        .put("method", method)
        .put("urlPathPattern", urlPath)
        .put("headers", JSONObject().put(header, JSONObject().put("equalTo", headerValue)))
        .put("queryParameters", JSONObject().put(absentQueryParam, JSONObject().put("absent", true))),
    baseUrl = baseUrl,
).size

fun findWireMockRequestHeaderValuesWithoutQueryParam(
    method: String,
    urlPath: String,
    header: String,
    absentQueryParam: String,
    baseUrl: String = getWireMockBaseUrl(),
): List<String> = findWireMockRequests(
    requestPattern = JSONObject()
        .put("method", method)
        .put("urlPathPattern", urlPath)
        .put("queryParameters", JSONObject().put(absentQueryParam, JSONObject().put("absent", true))),
    baseUrl = baseUrl,
).mapNotNull { request ->
    val headers = request.optJSONObject("headers") ?: JSONObject()
    headers.keys().asSequence().firstOrNull { name -> name.equals(header, ignoreCase = true) }
        ?.let(headers::optString)
}

fun findWireMockRequestQueryParamValues(
    method: String,
    urlPath: String,
    queryParam: String,
    baseUrl: String = getWireMockBaseUrl(),
): List<String> = findWireMockRequests(
    requestPattern = JSONObject().put("method", method).put("urlPathPattern", urlPath),
    baseUrl = baseUrl,
).mapNotNull { request -> Uri.parse(request.getString("url")).getQueryParameter(queryParam) }

fun findWireMockRequestUrls(
    method: String,
    urlPath: String,
    baseUrl: String = getWireMockBaseUrl(),
): List<String> = findWireMockRequests(
    requestPattern = JSONObject().put("method", method).put("urlPathPattern", urlPath),
    baseUrl = baseUrl,
).map { request -> request.getString("url") }

fun findWireMockRequestHeaders(
    method: String,
    urlPath: String,
    baseUrl: String = getWireMockBaseUrl(),
): List<Map<String, String>> = findWireMockRequests(
    requestPattern = JSONObject().put("method", method).put("urlPathPattern", urlPath),
    baseUrl = baseUrl,
).map { request ->
    val headers = request.optJSONObject("headers") ?: JSONObject()
    headers.keys().asSequence().associate { name -> name.lowercase() to headers.optString(name) }
}

fun findWireMockRequestBodiesNewestFirst(
    method: String,
    urlPathPattern: String,
    baseUrl: String = getWireMockBaseUrl(),
): List<String> = findWireMockRequestsNewestFirst(
    requestPattern = JSONObject().put("method", method).put("urlPathPattern", urlPathPattern),
    baseUrl = baseUrl,
).map { request -> request.optString("body") }

fun findWireMockRequestHeaderValuesNewestFirst(
    method: String,
    urlPath: String,
    header: String,
    baseUrl: String = getWireMockBaseUrl(),
): List<String> = findWireMockRequestsNewestFirst(
    requestPattern = JSONObject().put("method", method).put("urlPath", urlPath),
    baseUrl = baseUrl,
).map { request ->
    val headers = request.optJSONObject("headers") ?: JSONObject()
    headers.keys().asSequence().firstOrNull { name -> name.equals(header, ignoreCase = true) }
        ?.let(headers::optString)
        .orEmpty()
}

private fun findWireMockRequestsNewestFirst(requestPattern: JSONObject, baseUrl: String): List<JSONObject> =
    findWireMockRequests(requestPattern, baseUrl).sortedByDescending { request -> request.optLong("loggedDate") }

private fun findWireMockRequestBodies(requestPattern: JSONObject, baseUrl: String): List<String> =
    findWireMockRequests(requestPattern, baseUrl).map { request -> request.optString("body") }

private fun findWireMockRequests(requestPattern: JSONObject, baseUrl: String): List<JSONObject> {
    val mediaType = "application/json".toMediaType()

    val request = Request.Builder()
        .url("$baseUrl/__admin/requests/find")
        .post(requestPattern.toString().toRequestBody(mediaType))
        .build()

    return try {
        adminClient.newCall(request).execute().use { response ->
            val body = response.body?.string() ?: ""
            TangemLogger.d("WireMock request find response: ${response.code}")
            if (!response.isSuccessful) return emptyList()
            val requests = JSONObject(body).getJSONArray("requests")
            List(requests.length()) { index -> requests.getJSONObject(index) }
                .sortedBy { request -> request.optLong("loggedDate") }
        }
    } catch (e: IOException) {
        TangemLogger.e("WireMock request find error", e)
        emptyList()
    } catch (e: JSONException) {
        TangemLogger.e("WireMock request find: unexpected response body", e)
        emptyList()
    }
}

/**
 * Method checks accessibility of WireMock
 * @param baseUrl WireMock base URL (defaults to local override if set, otherwise remote)
 */
fun checkWireMockStatus(baseUrl: String = getWireMockBaseUrl()): Boolean {
    val request = Request.Builder()
        .url("$baseUrl/__admin/scenarios")
        .get()
        .build()

    return try {
        adminClient.newCall(request).execute().use { response ->
            val body = response.body?.string() ?: ""
            TangemLogger.d("WireMock status check: ${response.code}")
            TangemLogger.d("Available scenarios: $body")
            response.isSuccessful
        }
    } catch (e: IOException) {
        TangemLogger.e("WireMock not accessible", e)
        false
    }
}

/**
 * Method to reset all WireMock scenarios
 * @param baseUrl WireMock base URL (defaults to local override if set, otherwise remote)
 */
fun resetWireMockScenarios(baseUrl: String = getWireMockBaseUrl()): Boolean {
    TangemLogger.i("=== WireMock Scenarios Reset ===")
    TangemLogger.i("Base URL: $baseUrl")

    val url = "$baseUrl/__admin/scenarios/reset"
    TangemLogger.i("Request URL: $url")

    val request = Request.Builder()
        .url(url)
        .post("".toRequestBody())
        .build()

    return try {
        TangemLogger.d("Sending reset request...")
        adminClient.newCall(request).execute().use { response ->
            TangemLogger.d("Response code: ${response.code}")
            TangemLogger.d("Response message: ${response.message}")
            val responseBody = response.body?.string() ?: ""
            TangemLogger.d("Response body: $responseBody")

            val isSuccessful = response.isSuccessful
            TangemLogger.d("Is successful: $isSuccessful")
            isSuccessful
        }
    } catch (e: IOException) {
        TangemLogger.e("Exception during reset", e)
        false
    }
}

/**
 * Method to reset a specific WireMock scenario to its initial state.
 *
 * Resets via an empty-body `PUT` rather than setting the state to "Started": `possibleStates` holds only
 * the states a scenario's mappings name, so for the ones that never name "Started" (`tangem_pay_balance_update`,
 * `kaspa_utxo`, …) an explicit state change is rejected with HTTP 422 and the scenario stays dirty for the
 * next test on this WireMock instance.
 *
 * @param scenarioName Name of the scenario to reset
 * @param baseUrl WireMock base URL (defaults to local override if set, otherwise remote)
 * @return true if reset was successful, false otherwise
 */
fun resetWireMockScenarioState(scenarioName: String, baseUrl: String = getWireMockBaseUrl()): Boolean {
    TangemLogger.i("=== WireMock Scenario Reset ===")
    TangemLogger.i("Resetting scenario '$scenarioName' to its initial state")

    val request = Request.Builder()
        .url("$baseUrl/__admin/scenarios/$scenarioName/state")
        .put("".toRequestBody())
        .build()

    return try {
        adminClient.newCall(request).execute().use { response ->
            TangemLogger.d("WireMock scenario reset response: ${response.code} - ${response.message}")
            if (!response.isSuccessful) {
                TangemLogger.e("Failed to reset scenario '$scenarioName': ${response.code}")
            }
            response.isSuccessful
        }
    } catch (e: IOException) {
        TangemLogger.e("WireMock scenario reset error", e)
        false
    }
}