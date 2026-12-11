package com.tangem.store.features.cardsettings.impl.coderecovery.model

import com.tangem.common.CompletionResult
import com.tangem.common.SuccessResponse
import com.tangem.common.test.domain.card.MockScanResponseFactory
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.Router
import com.tangem.domain.card.configs.GenericCardConfig
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.store.features.cardsettings.impl.domain.CardSettingsInteractor
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class AccessCodeRecoveryModelTest {

    private val tangemSdkManager: TangemSdkManager = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val router: Router = mockk(relaxed = true)
    private val cardSettingsInteractor = CardSettingsInteractor()

    @Test
    fun `GIVEN recovery toggled WHEN save changes THEN card session runs from card settings`() = runTest {
        // Arrange
        val scanResponse = MockScanResponseFactory.create(
            cardConfig = GenericCardConfig(maxWalletCount = 1),
            derivedKeys = emptyMap(),
        )
        cardSettingsInteractor.initialize(scanResponse)
        coEvery {
            tangemSdkManager.setAccessCodeRecoveryEnabled(any(), any(), any())
        } returns CompletionResult.Success(SuccessResponse(cardId = scanResponse.card.cardId))
        val model = createModel()
        val isEnabled = !model.uiState.value.isEnabledOnCard

        // Act
        model.uiState.value.onOptionClick(isEnabled)
        model.uiState.value.onSaveChangesClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            tangemSdkManager.setAccessCodeRecoveryEnabled(
                cardId = scanResponse.card.cardId,
                enabled = isEnabled,
                analyticsSource = AnalyticsParam.ScreensSources.CardSettings,
            )
        }

        model.onDestroy()
    }

    private fun TestScope.createModel() = AccessCodeRecoveryModel(
        dispatchers = createTestingCoroutineDispatcherProvider(),
        tangemSdkManager = tangemSdkManager,
        cardSettingsInteractor = cardSettingsInteractor,
        router = router,
        analyticsEventHandler = analyticsEventHandler,
    )
}