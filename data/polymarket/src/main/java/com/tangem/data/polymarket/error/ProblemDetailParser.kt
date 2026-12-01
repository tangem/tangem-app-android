package com.tangem.data.polymarket.error

import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.core.remote.response.NetworkJsonDecoder
import com.tangem.core.remote.response.decode
import com.tangem.grow.datasource.polymarket.models.ProblemDetailResponse
import javax.inject.Inject

internal class ProblemDetailParser @Inject constructor(
    private val errorBodyDecoder: NetworkJsonDecoder,
) {

    /** @return `null` when [errorBody] is absent or unparsable */
    fun parse(errorBody: String?): ProblemDetailResponse? =
        errorBody?.let { body -> errorBodyDecoder.decode<ProblemDetailResponse>(body) }

    /** @return `null` when [errorBody] is absent, unparsable or carries no `detail` */
    fun parseDetail(errorBody: String?): String? = parse(errorBody)?.detail

    fun isWalletNotAuthorized(error: ApiResponseError.HttpException): Boolean =
        error.code == Code.FORBIDDEN && parse(error.errorBody)?.code == WALLET_NOT_AUTHORIZED

    private companion object {
        const val WALLET_NOT_AUTHORIZED = "WALLET_NOT_AUTHORIZED"
    }
}