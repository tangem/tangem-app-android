package com.tangem.feature.usedesk.api

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.feedback.models.SupportChatSwapInfo
import com.tangem.domain.feedback.models.WalletMetaInfo

/**
 * Support chat (UsedeskEntry) screen.
 *
 * @property walletMetaInfo   wallet meta info; its user wallet id is the client email unless [clientEmail] is set
 * @property source           source of the chat opening (Settings by default). Drives both
 *                            analytics and the UsedeskEntry additional fields mapped by the component.
 * @property prefilledMessage optional message sent to the chat on behalf of the user right after init
 * @property clientEmail      client email for UsedeskEntry, for flows that have no wallet yet
 * @property subject          passed as is to the logs provider of the [source] topic, e.g. a failed tx id
 * @property swap             swap the chat is opened about, attached to the ticket for support
 */
data class UsedeskEntry(
    val walletMetaInfo: WalletMetaInfo,
    val source: AnalyticsParam.ScreensSources = AnalyticsParam.ScreensSources.Settings,
    val prefilledMessage: String? = null,
    val clientEmail: String? = null,
    val subject: String? = null,
    val swap: SupportChatSwapInfo? = null,
) : FeatureEntry