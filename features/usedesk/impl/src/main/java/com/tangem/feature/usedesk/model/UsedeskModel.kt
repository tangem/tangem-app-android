package com.tangem.feature.usedesk.model

import androidx.compose.runtime.Stable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.store.datasource.preferences.StorePreferencesKeys
import com.tangem.domain.feedback.GetSupportChatLogsUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.SupportChatTopic
import com.tangem.domain.settings.UsedeskTokenTtlManager
import com.tangem.feature.usedesk.analytics.UsedeskAnalyticsEvents
import com.tangem.feature.usedesk.api.UsedeskComponent
import com.tangem.usedesk.chat_sdk.entity.UsedeskChatConfiguration
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

@Stable
@ModelScoped
@Suppress("LongParameterList")
internal class UsedeskModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val appPreferencesStore: AppPreferencesStore,
    private val storePreferencesKeys: StorePreferencesKeys,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val getSupportChatLogsUseCase: GetSupportChatLogsUseCase,
    private val usedeskTokenTtlManager: UsedeskTokenTtlManager,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    paramsContainer: ParamsContainer,
) : Model() {

    private val params = paramsContainer.require<UsedeskComponent.Params>()

    private val logsTopic = logsTopicFor(params.source)

    val state: StateFlow<UsedeskState>
        field = MutableStateFlow(UsedeskState(usedeskChatConfiguration = null))

    private var isScreenLoadEventSent = false

    init {
        modelScope.launch {
            val clientId = getOrCreateClientId()
            state.update { current ->
                current.copy(
                    usedeskChatConfiguration = UsedeskChatConfiguration(
                        urlChat = URL_CHAT,
                        urlChatApi = URL_CHAT_API,
                        companyId = COMPANY_ID,
                        channelId = CHANNEL_ID,
                        clientId = clientId,
                        clientEmail = params.clientEmail ?: params.walletMetaInfo.userWalletId?.stringValue,
                        clientInitMessage = params.prefilledMessage,
                        additionalFields = additionalFieldsFor(params.source),
                        tokenTtlMillis = usedeskTokenTtlManager.getTokenTtlMillisSync(),
                    ),
                )
            }
        }
    }

    fun onChatLoaded() {
        if (isScreenLoadEventSent) return
        isScreenLoadEventSent = true
        analyticsEventHandler.send(
            UsedeskAnalyticsEvents.ChatScreenOpened(source = params.source),
        )
    }

    fun onChatLoadError() {
        if (isScreenLoadEventSent) return
        isScreenLoadEventSent = true
        analyticsEventHandler.send(UsedeskAnalyticsEvents.ChatScreenError())
    }

    fun onSupportClick() {
        modelScope.launch {
            runSuspendCatching {
                sendFeedbackEmailUseCase(FeedbackEmailType.DirectUserRequest(params.walletMetaInfo))
            }
        }
    }

    /**
     * Collects the app logs and the wallet/device info into a zip archive
     * and returns it via [onReady] on the main thread, or null if there are no logs.
     */
    fun provideLogsFile(onReady: (File?) -> Unit) {
        modelScope.launch {
            val file = runSuspendCatching {
                getSupportChatLogsUseCase(
                    walletMetaInfo = params.walletMetaInfo,
                    topic = logsTopic,
                    subject = params.subject,
                )
            }.getOrNull()
            withContext(dispatchers.main) { onReady(file) }
        }
    }

    override fun onDestroy() {
        analyticsEventHandler.send(UsedeskAnalyticsEvents.ChatScreenClosed())
        super.onDestroy()
    }

    private fun additionalFieldsFor(source: ScreensSources): Map<Long, String> = when (source) {
        ScreensSources.Swap -> mapOf(SOURCE_ADDITIONAL_FIELD_ID to SWAP_ADDITIONAL_FIELD_VALUE)
        ScreensSources.SocialLogin -> mapOf(SOURCE_ADDITIONAL_FIELD_ID to SOCIAL_LOGIN_ADDITIONAL_FIELD_VALUE)
        ScreensSources.Predictions -> mapOf(SOURCE_ADDITIONAL_FIELD_ID to PREDICTIONS_ADDITIONAL_FIELD_VALUE)
        ScreensSources.Collectibles -> mapOf(SOURCE_ADDITIONAL_FIELD_ID to COLLECTIBLES_ADDITIONAL_FIELD_VALUE)
        else -> emptyMap()
    }

    private fun logsTopicFor(source: ScreensSources): SupportChatTopic? = when (source) {
        ScreensSources.Predictions -> SupportChatTopic.PREDICTIONS
        ScreensSources.Collectibles -> SupportChatTopic.PACKS
        else -> null
    }

    private suspend fun getOrCreateClientId(): String {
        var clientId = ""
        appPreferencesStore.editData { preferences ->
            val existing = preferences[storePreferencesKeys.usedeskClientIdKey]
            clientId = if (existing.isNullOrBlank()) {
                UUID.randomUUID().toString().also { preferences[storePreferencesKeys.usedeskClientIdKey] = it }
            } else {
                existing
            }
        }
        return clientId
    }

    private companion object {
        const val URL_CHAT = "https://pubsub.tangem.org"
        const val URL_CHAT_API = "https://ud.tangem.org"
        const val COMPANY_ID = "2"
        const val CHANNEL_ID = "54"

        const val SOURCE_ADDITIONAL_FIELD_ID = 245L
        const val SWAP_ADDITIONAL_FIELD_VALUE = "swap"
        const val SOCIAL_LOGIN_ADDITIONAL_FIELD_VALUE = "social_login"
        const val PREDICTIONS_ADDITIONAL_FIELD_VALUE = "polymarket"
        const val COLLECTIBLES_ADDITIONAL_FIELD_VALUE = "Packs"
    }
}