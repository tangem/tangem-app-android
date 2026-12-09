package com.tangem.features.jointaccount.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents.FakedoorAction
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents.FakedoorSource

internal class JointAccountFakedoorAnalyticsEvent(
    source: FakedoorSource,
    action: FakedoorAction,
    blockchain: String? = null,
    token: String? = null,
) : AnalyticsEvent(
    category = "Joint Account",
    event = "Fakedoor Popup Displayed",
    params = buildMap {
        put(AnalyticsParam.SOURCE, source.value)
        put(ACTION, action.value)
        blockchain?.let { put(AnalyticsParam.BLOCKCHAIN, it) }
        token?.let { put(AnalyticsParam.TOKEN_PARAM, it) }
    },
)

private val FakedoorSource.value: String
    get() = when (this) {
        FakedoorSource.WalletConnect -> "WalletConnect"
        FakedoorSource.Transfer -> "Transfer"
        FakedoorSource.MainScreenSwap -> "Main Screen Swap"
    }

private val FakedoorAction.value: String
    get() = when (this) {
        FakedoorAction.Connect -> "Connect"
        FakedoorAction.Swap -> "Swap"
        FakedoorAction.SwapAndSend -> "Swap&Send"
        FakedoorAction.Sell -> "Sell"
    }

private const val ACTION = "Action"