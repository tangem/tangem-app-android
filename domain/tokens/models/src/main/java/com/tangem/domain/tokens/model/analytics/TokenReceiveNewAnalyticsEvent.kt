package com.tangem.domain.tokens.model.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.AnalyticsParam.Key.BLOCKCHAIN
import com.tangem.core.analytics.models.AnalyticsParam.Key.ENS
import com.tangem.core.analytics.models.AnalyticsParam.Key.EXCHANGE
import com.tangem.core.analytics.models.AnalyticsParam.Key.SOURCE
import com.tangem.core.analytics.models.AnalyticsParam.Key.TOKEN_PARAM
import com.tangem.core.analytics.models.AppsFlyerIncludedEvent

sealed class TokenReceiveNewAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent("Token / Receive", event, params) {

    class ReceiveScreenOpened(
        token: String,
        blockchainName: String,
        ensStatus: AnalyticsParam.EmptyFull,
    ) : TokenReceiveNewAnalyticsEvent(
        event = "Receive Screen Opened",
        params = mapOf(
            TOKEN_PARAM to token,
            BLOCKCHAIN to blockchainName,
            ENS to ensStatus.value,
        ),
    )

    class ButtonCopyAddress(
        token: String,
        blockchainName: String,
        tokenReceiveSource: TokenReceiveCopyActionSource,
        exchange: String? = null,
    ) : TokenReceiveNewAnalyticsEvent(
        event = "Button - Copy Address",
        params = buildMap {
            put(TOKEN_PARAM, token)
            put(BLOCKCHAIN, blockchainName)
            put(SOURCE, tokenReceiveSource.value)
            exchange?.let { put(EXCHANGE, it) }
        },
    ), AppsFlyerIncludedEvent

    class ButtonCopyEns(
        token: String,
        blockchainName: String,
    ) : TokenReceiveNewAnalyticsEvent(
        event = "Button - ENS",
        params = mapOf(
            TOKEN_PARAM to token,
            BLOCKCHAIN to blockchainName,
        ),
    )

    class ButtonShareAddress(
        token: String,
        blockchainName: String,
        source: TokenReceiveCopyActionSource,
    ) : TokenReceiveNewAnalyticsEvent(
        event = "Button - Share Address",
        params = mapOf(
            TOKEN_PARAM to token,
            BLOCKCHAIN to blockchainName,
            SOURCE to source.value,
        ),
    )

    class ButtonHowToReceive(
        token: String,
        blockchainName: String,
    ) : TokenReceiveNewAnalyticsEvent(
        event = "Button - How To Receive",
        params = mapOf(
            TOKEN_PARAM to token,
            BLOCKCHAIN to blockchainName,
        ),
    )

    class InstructionOpened(
        token: String,
        blockchainName: String,
        exchange: String,
    ) : TokenReceiveNewAnalyticsEvent(
        event = "Instruction Opened",
        params = mapOf(
            TOKEN_PARAM to token,
            BLOCKCHAIN to blockchainName,
            EXCHANGE to exchange,
        ),
    )

    class ButtonNeedHelp(
        token: String,
        blockchainName: String,
        exchange: String,
    ) : TokenReceiveNewAnalyticsEvent(
        event = "Button - Need Help",
        params = mapOf(
            TOKEN_PARAM to token,
            BLOCKCHAIN to blockchainName,
            EXCHANGE to exchange,
        ),
    )

    class QrScreenOpened(
        token: String,
        blockchainName: String,
    ) : TokenReceiveNewAnalyticsEvent(
        event = "QR Screen Opened",
        params = mapOf(
            TOKEN_PARAM to token,
            BLOCKCHAIN to blockchainName,
        ),
    )
}

enum class TokenReceiveCopyActionSource(val value: String) {
    Main("Main"),
    Token("Token"),
    Receive("Receive"),
    QR("QR"),
    CopyButton("Copy button"),
    QrCode("QR code"),
    Instruction("Instruction"),
}