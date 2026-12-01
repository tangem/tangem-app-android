package com.tangem.data.staking.converters.error

import com.tangem.core.remote.response.NetworkJsonDecoder
import com.tangem.core.remote.response.decode
import com.tangem.grow.datasource.stakekit.models.response.model.error.StakeKitErrorResponse
import com.tangem.domain.staking.model.stakekit.StakingError
import com.tangem.utils.converter.Converter

internal class StakeKitErrorConverter(
    private val errorBodyDecoder: NetworkJsonDecoder,
) : Converter<String, StakingError> {

    override fun convert(value: String): StakingError {
        return try {
            val stakeKitErrorResponse = errorBodyDecoder.decode<StakeKitErrorResponse>(value)
                ?: return StakingError.StakeKitUnknownError(value)

            return StakingError.StakeKitApiError(
                message = stakeKitErrorResponse.message,
                code = stakeKitErrorResponse.code,
                methodName = stakeKitErrorResponse.path,
                details = stakeKitErrorResponse.details?.let(StakeKitErrorDetailsConverter::convert),
            )
        } catch (e: Exception) {
            StakingError.StakeKitUnknownError(value)
        }
    }
}