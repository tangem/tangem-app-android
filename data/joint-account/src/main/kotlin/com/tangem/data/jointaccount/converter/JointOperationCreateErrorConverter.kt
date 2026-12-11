package com.tangem.data.jointaccount.converter

import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.NetworkJsonCodec
import com.tangem.core.remote.response.decode
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointOperationCreateError.YieldStateMoved
import com.tangem.store.datasource.jointaccount.models.JointAccountErrorDto
import com.tangem.utils.converter.Converter
import com.tangem.utils.logging.TangemLogger

internal class JointOperationCreateErrorConverter(
    private val errorBodyDecoder: NetworkJsonCodec,
) : Converter<Throwable, JointOperationCreateError> {

    override fun convert(value: Throwable): JointOperationCreateError {
        if (value !is ApiResponseError.HttpException) return JointOperationCreateError.Failed(cause = value)

        if (value.code == Code.CONFLICT) return JointOperationCreateError.SlotBusy

        val refusalCode = value.refusalCode()
        val yieldStateReason = YIELD_STATE_REASONS[refusalCode]
        val error = when {
            refusalCode in NETWORK_STATE_CODES -> JointOperationCreateError.NetworkStateMoved
            refusalCode == REFUND_RECEIVER_CODE -> JointOperationCreateError.RefundReceiverMoved
            yieldStateReason != null -> YieldStateMoved(reason = yieldStateReason)
            else -> return JointOperationCreateError.Failed(cause = value)
        }
        TangemLogger.e("The joint operation was refused by $refusalCode")

        return error
    }

    private fun ApiResponseError.HttpException.refusalCode(): String? {
        if (code != Code.BAD_REQUEST) return null

        return errorBody?.let { body -> errorBodyDecoder.decode<JointAccountErrorDto>(body) }?.code
    }

    private companion object {
        /** The chain moved between the reading the operation was built on and the backend's own check */
        val NETWORK_STATE_CODES = setOf("NONCE_MISMATCH", "GAS_PRICE_TOO_LOW", "GAS_PRICE_TOO_HIGH")

        const val REFUND_RECEIVER_CODE = "INVALID_REFUND_RECEIVER"

        val YIELD_STATE_REASONS = mapOf(
            "YIELD_MODULE_ALREADY_DEPLOYED" to YieldStateMoved.Reason.MODULE_ALREADY_DEPLOYED,
            "YIELD_TOKEN_ALREADY_ACTIVE" to YieldStateMoved.Reason.TOKEN_ALREADY_ACTIVE,
            "YIELD_TOKEN_NOT_ACTIVE" to YieldStateMoved.Reason.TOKEN_NOT_ACTIVE,
        )
    }
}