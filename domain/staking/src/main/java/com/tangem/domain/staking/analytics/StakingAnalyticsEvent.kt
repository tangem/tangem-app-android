package com.tangem.domain.staking.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.AppsFlyerIncludedEvent
import com.tangem.core.analytics.models.OtelIncludedEvent
import com.tangem.core.analytics.models.OtelMetric
import com.tangem.domain.staking.model.stakekit.StakingError
import com.tangem.domain.staking.model.action.StakingActionType

sealed class StakingAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(
    category = "Staking",
    event = event,
    params = params,
) {

    data class StakingInfoScreenOpened(
        val validatorsCount: Int?,
        val source: AnalyticsParam.ScreensSources? = null,
    ) : StakingAnalyticsEvent(
        event = "Staking Info Screen Opened",
        params = buildMap {
            validatorsCount?.let { put("Validators Count", it.toString()) }
            source?.let { put(AnalyticsParam.Key.SOURCE, it.value) }
        },
    ), AppsFlyerIncludedEvent

    class WhatIsStaking : StakingAnalyticsEvent(
        event = "Link - What Is Staking",
    )

    class AmountScreenOpened : StakingAnalyticsEvent(
        event = "Amount Screen Opened",
    )

    data class ConfirmationScreenOpened(
        val validator: String,
        val action: StakingActionType,
    ) : StakingAnalyticsEvent(
        event = "Confirmation Screen Opened",
        params = mapOf(
            "Validator" to validator,
            "Action" to action.asAnalyticName,
        ),
    ), AppsFlyerIncludedEvent

    data class StakeInProgressScreenOpened(
        val validator: String,
        val action: StakingActionType,
        val feeAssetType: AnalyticsParam.FeeAssetType,
    ) : StakingAnalyticsEvent(
        event = "Stake In Progress Screen Opened",
        params = mapOf(
            "Validator" to validator,
            "Action" to action.asAnalyticName,
            AnalyticsParam.Key.FEE_ASSET_TYPE to feeAssetType.value,
        ),
    ), AppsFlyerIncludedEvent

    class RewardScreenOpened : StakingAnalyticsEvent(
        event = "Reward Screen Opened",
    )

    data class AmountSelectCurrency(
        val isAppCurrency: Boolean,
    ) : StakingAnalyticsEvent(
        event = "Selected Currency",
        params = mapOf(
            TYPE to if (isAppCurrency) "App Currency" else "Token",
        ),
    )

    class ButtonMax : StakingAnalyticsEvent(
        event = "Button - Max",
    )

    data class ButtonCancel(
        val source: StakeScreenSource,
    ) : StakingAnalyticsEvent(
        event = "Button - Cancel",
        params = mapOf(
            AnalyticsParam.SOURCE to source.name,
        ),
    )

    data class ValidatorChosen(
        val validator: String,
    ) : StakingAnalyticsEvent(
        event = "Validator Chosen",
        params = mapOf(
            "Validator" to validator,
        ),
    )

    data class ButtonValidator(
        val source: StakeScreenSource,
    ) : StakingAnalyticsEvent(
        event = "Button - Validator",
        params = mapOf(
            AnalyticsParam.SOURCE to source.name,
        ),
    )

    class ButtonRewards : StakingAnalyticsEvent(
        event = "Button - Rewards",
    )

    data class ButtonAction(
        val action: StakingActionType,
        val validator: String,
    ) : StakingAnalyticsEvent(
        event = "Button - ${action.asAnalyticName}",
        params = mapOf(
            "Validator" to validator,
        ),
    )

    class ButtonShare : StakingAnalyticsEvent(event = "Button - Share")

    class ButtonExplore : StakingAnalyticsEvent(event = "Button - Explore")

    data class StakeKitApiError(
        val stakingError: StakingError.StakeKitApiError,
    ) : StakingAnalyticsEvent(
        event = "Errors",
        params = buildMap {
            addIfValueIsNotNull(ERROR_MESSAGE, stakingError.message)
            addIfValueIsNotNull(AnalyticsParam.ERROR_CODE, stakingError.code)
            addIfValueIsNotNull(METHOD_NAME, stakingError.methodName)
        },
    )

    data class StakeKitApiUnknownError(
        val stakeKitUnknownError: StakingError.StakeKitUnknownError,
    ) : StakingAnalyticsEvent(
        event = "Errors",
        params = buildMap {
            addIfValueIsNotNull(AnalyticsParam.ERROR_DESCRIPTION, stakeKitUnknownError.jsonString)
        },
    )

    data class DomainError(
        val stakeKitDomainError: StakingError.DomainError,
    ) : StakingAnalyticsEvent(
        event = "App Errors",
        params = buildMap {
            addIfValueIsNotNull(AnalyticsParam.ERROR_DESCRIPTION, stakeKitDomainError.message)
        },
    ), OtelIncludedEvent {

        // Token is injected by StakingParamsInterceptor
        override val otelMetric = OtelMetric.Counter(allowedParams = setOf(AnalyticsParam.TOKEN_PARAM))
    }

    data class TransactionError(
        val errorCode: String,
    ) : StakingAnalyticsEvent(
        event = "Error - Transaction Rejected",
        params = mapOf(
            AnalyticsParam.ERROR_CODE to errorCode,
        ),
    ), OtelIncludedEvent {

        // Token is injected by StakingParamsInterceptor
        override val otelMetric = OtelMetric.Counter(
            allowedParams = setOf(AnalyticsParam.ERROR_CODE, AnalyticsParam.TOKEN_PARAM),
        )
    }

    data class UninitializedAddress(val token: String) : StakingAnalyticsEvent(
        event = "Notice - Uninitialized Address",
        params = mapOf(AnalyticsParam.TOKEN_PARAM to token),
    )

    data class UninitializedAddressScreen(val token: String) : StakingAnalyticsEvent(
        event = "Uninitialized Address Screen",
        params = mapOf(AnalyticsParam.TOKEN_PARAM to token),
    )

    data class ButtonActivate(val token: String) : StakingAnalyticsEvent(
        event = "Button - Activate",
        params = mapOf(AnalyticsParam.TOKEN_PARAM to token),
    )

    data class NotEnoughFee(
        val token: String,
        val blockchain: String,
        val balance: AnalyticsParam.TokenBalanceState,
    ) : StakingAnalyticsEvent(
        event = "Notice - Not Enough Fee",
        params = mapOf(
            AnalyticsParam.TOKEN_PARAM to token,
            AnalyticsParam.BLOCKCHAIN to blockchain,
            AnalyticsParam.BALANCE to balance.value,
        ),
    )

    data class SumLimitError(
        val token: String,
        val blockchain: String,
        val maxAmount: String,
    ) : StakingAnalyticsEvent(
        event = "Error - Sum Limit",
        params = mapOf(
            AnalyticsParam.TOKEN_PARAM to token,
            AnalyticsParam.BLOCKCHAIN to blockchain,
            ERROR_MESSAGE to "Maximum amount: $maxAmount",
        ),
    )

    data class ScamVerification(
        val token: String,
        val blockchain: String,
        val provider: String,
        val blockaid: String,
        val mobileCheck: String,
    ) : StakingAnalyticsEvent(
        event = "Scam verification",
        params = mapOf(
            AnalyticsParam.TOKEN_PARAM to token,
            AnalyticsParam.BLOCKCHAIN to blockchain,
            PROVIDER to provider,
            "Blockaid" to blockaid,
            "Mobile_check" to mobileCheck,
        ),
    )
}

enum class StakeScreenSource {
    Info, Amount, Confirmation, Validators,
}

@Suppress("CanBeNonNullable")
fun MutableMap<String, String>.addIfValueIsNotNull(key: String, value: Any?) {
    if (value != null) {
        put(key, value.toString())
    }
}

private const val TYPE = "Type"
private const val ERROR_MESSAGE = "Error Message"
private const val METHOD_NAME = "Method Name"
private const val PROVIDER = "Provider"