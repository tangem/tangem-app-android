package com.tangem.feature.usedesk.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.domain.feedback.GetSupportChatLogsUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.SupportChatSwapInfo
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.settings.UsedeskTokenTtlManager
import com.tangem.feature.usedesk.analytics.UsedeskAnalyticsEvents
import com.tangem.feature.usedesk.api.UsedeskComponent
import com.tangem.store.datasource.preferences.StorePreferencesKeys
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class UsedeskModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val appPreferencesStore: AppPreferencesStore = mockk(relaxed = true)
    private val storePreferencesKeys: StorePreferencesKeys = mockk(relaxed = true)
    private val getSupportChatLogsUseCase: GetSupportChatLogsUseCase = mockk(relaxed = true)
    private val usedeskTokenTtlManager: UsedeskTokenTtlManager = mockk(relaxed = true)
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)

    @Test
    fun `GIVEN chat opened from swap WHEN chat loaded twice THEN opened event with swap source sent once`() = runTest {
        // Arrange
        val model = createModel(params = swapParams())
        advanceUntilIdle()

        // Act
        model.onChatLoaded()
        model.onChatLoaded()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(UsedeskAnalyticsEvents.ChatScreenOpened(ScreensSources.Swap)) }
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN chat opened from swap WHEN model created THEN chat configuration carries the swap fields`() = runTest {
        // Arrange
        val model = createModel(params = swapParams())

        // Act
        advanceUntilIdle()

        // Assert
        val actual = model.state.value.usedeskChatConfiguration?.additionalFields
        assertThat(actual).isEqualTo(
            mapOf(
                245L to "swap",
                275L to "swap-1",
                276L to "Provider: provider-x",
                277L to "From: ETH / ethereum / native",
                278L to "From amount: 1.5 (decimals 18)",
                279L to "Payin hash: 0xPAYIN",
                280L to "Payout address: 0xPAYOUT",
            ),
        )
        model.onDestroy()
    }

    private fun swapParams() = UsedeskComponent.Params(
        walletMetaInfo = WalletMetaInfo(userWalletId = null),
        source = ScreensSources.Swap,
        swap = SupportChatSwapInfo(
            swapId = "swap-1",
            details = "Provider: provider-x",
            route = "From: ETH / ethereum / native",
            amounts = "From amount: 1.5 (decimals 18)",
            hashes = "Payin hash: 0xPAYIN",
            addresses = "Payout address: 0xPAYOUT",
        ),
    )

    private fun TestScope.createModel(params: UsedeskComponent.Params) = UsedeskModel(
        dispatchers = createTestingCoroutineDispatcherProvider(),
        appPreferencesStore = appPreferencesStore,
        storePreferencesKeys = storePreferencesKeys,
        analyticsEventHandler = analyticsEventHandler,
        getSupportChatLogsUseCase = getSupportChatLogsUseCase,
        usedeskTokenTtlManager = usedeskTokenTtlManager,
        sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
        paramsContainer = MutableParamsContainer(params),
    )
}