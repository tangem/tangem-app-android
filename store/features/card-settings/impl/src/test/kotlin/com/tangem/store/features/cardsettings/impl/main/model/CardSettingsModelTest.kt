package com.tangem.store.features.cardsettings.impl.main.model

import arrow.core.right
import com.tangem.common.CompletionResult
import com.tangem.common.SuccessResponse
import com.tangem.common.test.domain.card.MockScanResponseFactory
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.domain.card.ScanCardProcessor
import com.tangem.domain.card.configs.GenericCardConfig
import com.tangem.domain.card.repository.CardSdkConfigRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.settings.repositories.SettingsRepository
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.store.features.cardsettings.api.CardSettingsComponent
import com.tangem.store.features.cardsettings.impl.domain.CardSettingsInteractor
import com.tangem.store.features.cardsettings.impl.main.ui.state.CardInfoUM
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class CardSettingsModelTest {

    private val scanResponse = MockScanResponseFactory.create(
        cardConfig = GenericCardConfig(maxWalletCount = 1),
        derivedKeys = emptyMap(),
    )
    private val userWalletId = UserWalletId(stringValue = "011a")
    private val userWallet: UserWallet.Cold = mockk(relaxed = true) {
        every { scanResponse } returns this@CardSettingsModelTest.scanResponse
    }

    private val tangemSdkManager: TangemSdkManager = mockk(relaxed = true)
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val settingsRepository: SettingsRepository = mockk {
        coEvery { shouldSaveAccessCodes() } returns false
    }
    private val cardSettingsInteractor = CardSettingsInteractor()

    @Test
    fun `GIVEN scanned card WHEN change access code clicked THEN card session runs from card settings`() = runTest {
        // Arrange
        every { getUserWalletUseCase(userWalletId = userWalletId) } returns userWallet.right()
        cardSettingsInteractor.initialize(scanResponse)
        coEvery { tangemSdkManager.setAccessCode(any(), any()) } returns
            CompletionResult.Success(SuccessResponse(cardId = scanResponse.card.cardId))
        val model = createModel()

        // Act
        model.uiState.value.onElementClick(CardInfoUM.ChangeAccessCode)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            tangemSdkManager.setAccessCode(
                cardId = scanResponse.card.cardId,
                analyticsSource = AnalyticsParam.ScreensSources.CardSettings,
            )
        }

        model.onDestroy()
    }

    private fun TestScope.createModel() = CardSettingsModel(
        paramsContainer = MutableParamsContainer(value = CardSettingsComponent.Params(userWalletId)),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        scanCardProcessor = mockk<ScanCardProcessor>(relaxed = true),
        tangemSdkManager = tangemSdkManager,
        cardSettingsInteractor = cardSettingsInteractor,
        getUserWalletUseCase = getUserWalletUseCase,
        cardSdkConfigRepository = mockk<CardSdkConfigRepository>(relaxed = true),
        settingsRepository = settingsRepository,
        onboardingRepository = mockk<OnboardingRepository>(relaxed = true),
        uiMessageSender = mockk<UiMessageSender>(relaxed = true),
        router = mockk<Router>(relaxed = true),
        analyticsEventHandler = mockk<AnalyticsEventHandler>(relaxed = true),
    )
}