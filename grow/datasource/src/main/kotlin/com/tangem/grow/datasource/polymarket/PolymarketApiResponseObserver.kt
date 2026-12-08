package com.tangem.grow.datasource.polymarket

import com.tangem.core.remote.response.ApiResponse

fun interface PolymarketApiResponseObserver {

    fun onResponse(response: ApiResponse<*>, sentAtMillis: Long)
}