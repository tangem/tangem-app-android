package com.tangem.store.datasource.jointaccount

import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.NetworkErrorBodyDecoder
import com.tangem.core.remote.response.decode
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.store.datasource.jointaccount.models.JointAccountErrorDto

class JointWalletNotLinkedResolver(private val errorBodyDecoder: NetworkErrorBodyDecoder) {

    fun isWalletNotLinked(error: Throwable): Boolean {
        if (error !is ApiResponseError.HttpException || error.code != Code.FORBIDDEN) return false

        val bodyCode = error.errorBody?.let { body -> errorBodyDecoder.decode<JointAccountErrorDto>(body) }?.code

        return bodyCode == WALLET_NOT_AUTHORIZED
    }

    private companion object {
        const val WALLET_NOT_AUTHORIZED = "WALLET_NOT_AUTHORIZED"
    }
}