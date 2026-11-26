package com.tangem.store.features.appsettings.impl.model

import com.tangem.common.CompletionResult
import com.tangem.common.core.TangemSdkError
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.settings.SettingsManager
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.appcurrency.repository.AppCurrencyRepository
import com.tangem.domain.apptheme.model.AppThemeMode
import com.tangem.domain.apptheme.repository.AppThemeModeRepository
import com.tangem.domain.balancehiding.BalanceHidingSettings
import com.tangem.domain.balancehiding.repositories.BalanceHidingRepository
import com.tangem.domain.card.repository.CardSdkConfigRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.settings.repositories.SettingsRepository
import com.tangem.domain.wallets.repository.WalletsRepository
import com.tangem.hot.sdk.TangemHotSdk
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.store.features.appsettings.impl.AppSettingsItemsFactory
import com.tangem.store.features.appsettings.impl.AppSettingsScreenState
import com.tangem.store.features.appsettings.impl.analytics.AppSettingsAnalyticsEvent
import com.tangem.store.features.appsettings.impl.analytics.AppSettingsItemsAnalyticsSender
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AppSettingsModelAnalyticsTest {

    private val appCurrencyRepository: AppCurrencyRepository = mockk()
    private val walletsRepository: WalletsRepository = mockk(relaxed = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk(relaxed = true)
    private val balanceHidingRepository: BalanceHidingRepository = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val appThemeModeRepository: AppThemeModeRepository = mockk(relaxed = true)
    private val itemsAnalyticsSender: AppSettingsItemsAnalyticsSender = mockk(relaxed = true)
    private val tangemSdkManager: TangemSdkManager = mockk(relaxed = true)
    private val settingsManager: SettingsManager = mockk(relaxed = true)
    private val settingsRepository: SettingsRepository = mockk(relaxed = true)
    private val cardSdkConfigRepository: CardSdkConfigRepository = mockk(relaxed = true)
    private val tangemHotSdk: TangemHotSdk = mockk(relaxed = true)
    private val router: Router = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)

    private val dialog = slot<DialogMessage>()

    @BeforeEach
    fun resetMocks() {
        dialog.clear()
        clearMocks(
            appCurrencyRepository, walletsRepository, userWalletsListRepository, balanceHidingRepository,
            analyticsEventHandler, appThemeModeRepository, itemsAnalyticsSender, tangemSdkManager,
            settingsManager, settingsRepository, cardSdkConfigRepository, tangemHotSdk, router, uiMessageSender,
        )
        every { appCurrencyRepository.getSelectedAppCurrency() } returns flowOf(AppCurrency.Default)
        every { appThemeModeRepository.getAppThemeMode() } returns flowOf(AppThemeMode.DEFAULT)
        every { balanceHidingRepository.getBalanceHidingSettingsFlow() } returns flowOf(hidingSettings)
        coEvery { balanceHidingRepository.getBalanceHidingSettings() } returns hidingSettings
        every { userWalletsListRepository.selectedUserWallet } returns MutableStateFlow(null)
        coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
    }

    @Test
    fun `GIVEN enroll biometrics card WHEN clicked THEN enable biometric authentication button event sent`() = runTest {
        // Arrange
        every { tangemSdkManager.isEnrollBiometricsNeeded } returns true
        val model = createModel()
        advanceUntilIdle()
        val card = model.item<AppSettingsScreenState.Item.Card>(AppSettingsItemsFactory.ID_ENROLL_BIOMETRICS_CARD)

        // Act
        card.onClick()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(AppSettingsAnalyticsEvent.ButtonEnableBiometricAuthentication())
        }
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN theme mode WHEN selected THEN theme switched event sent with mapped theme`(model: ThemeModel) = runTest {
        // Arrange
        val appSettingsModel = createModel()
        advanceUntilIdle()

        // Act
        appSettingsModel.onThemeModeSelected(AppThemeMode.available.indexOf(model.mode))

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(AppSettingsAnalyticsEvent.ThemeSwitched(model.expectedTheme))
        }
        appSettingsModel.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideHideBalanceModels")
    fun `GIVEN flip to hide balance switch WHEN toggled THEN hide balance changed event sent with state`(
        model: HideBalanceModel,
    ) = runTest {
        // Arrange
        val appSettingsModel = createModel()
        advanceUntilIdle()
        val switch = appSettingsModel.item<AppSettingsScreenState.Item.Switch>(
            AppSettingsItemsFactory.ID_FLIP_TO_HIDE_BALANCE_SWITCH,
        )

        // Act
        switch.onCheckedChange(model.isChecked)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(AppSettingsAnalyticsEvent.HideBalanceChanged(model.expectedState))
        }
        appSettingsModel.onDestroy()
    }

    @Test
    fun `GIVEN saved codes cleared WHEN biometrics disabled THEN save access code switcher off event sent`() = runTest {
        // Arrange
        coEvery { tangemSdkManager.clearSavedUserCodes() } returns CompletionResult.Success(Unit)
        givenBiometricsEnabled()
        val model = createModel()
        advanceUntilIdle()

        // Act
        disableBiometrics(model)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                AppSettingsAnalyticsEvent.SaveAccessCodeSwitcherChanged(AnalyticsParam.OnOffState.Off),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN clearing saved codes fails WHEN biometrics disabled THEN save access code switcher event not sent`() =
        runTest {
            // Arrange
            coEvery { tangemSdkManager.clearSavedUserCodes() } returns
                CompletionResult.Failure(TangemSdkError.UserCancelled())
            givenBiometricsEnabled()
            val model = createModel()
            advanceUntilIdle()

            // Act
            disableBiometrics(model)

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(match { it is AppSettingsAnalyticsEvent.SaveAccessCodeSwitcherChanged })
            }
            model.onDestroy()
        }

    private fun givenBiometricsEnabled() {
        coEvery { userWalletsListRepository.hasSecuredWallets() } returns true
        coEvery { walletsRepository.useBiometricAuthentication() } returns true
        every { uiMessageSender.send(capture(dialog)) } returns Unit
    }

    private fun TestScope.disableBiometrics(model: AppSettingsModel) {
        val switch = model.item<AppSettingsScreenState.Item.Switch>(AppSettingsItemsFactory.ID_USE_BIOMETRICS_SWITCH)
        switch.onCheckedChange(false)
        dialog.captured.firstAction.onClick()
        advanceUntilIdle()
    }

    private inline fun <reified T : AppSettingsScreenState.Item> AppSettingsModel.item(id: String): T {
        val content = uiState.value as AppSettingsScreenState.Content
        return content.items.filterIsInstance<T>().single { it.id == id }
    }

    private fun TestScope.createModel() = AppSettingsModel(
        dispatchers = createTestingCoroutineDispatcherProvider(),
        appCurrencyRepository = appCurrencyRepository,
        walletsRepository = walletsRepository,
        userWalletsListRepository = userWalletsListRepository,
        balanceHidingRepository = balanceHidingRepository,
        analyticsEventHandler = analyticsEventHandler,
        appThemeModeRepository = appThemeModeRepository,
        appSettingsItemsAnalyticsSender = itemsAnalyticsSender,
        tangemSdkManager = tangemSdkManager,
        settingsManager = settingsManager,
        settingsRepository = settingsRepository,
        cardSdkConfigRepository = cardSdkConfigRepository,
        tangemHotSdk = tangemHotSdk,
        router = router,
        uiMessageSender = uiMessageSender,
    )

    private fun provideTestModels() = listOf(
        ThemeModel(mode = AppThemeMode.FORCE_DARK, expectedTheme = AppSettingsAnalyticsEvent.ThemeSwitched.Theme.Dark),
        ThemeModel(
            mode = AppThemeMode.FORCE_LIGHT,
            expectedTheme = AppSettingsAnalyticsEvent.ThemeSwitched.Theme.Light,
        ),
        ThemeModel(
            mode = AppThemeMode.FOLLOW_SYSTEM,
            expectedTheme = AppSettingsAnalyticsEvent.ThemeSwitched.Theme.System,
        ),
    )

    fun provideHideBalanceModels() = listOf(
        HideBalanceModel(isChecked = true, expectedState = AnalyticsParam.OnOffState.On),
        HideBalanceModel(isChecked = false, expectedState = AnalyticsParam.OnOffState.Off),
    )

    data class ThemeModel(val mode: AppThemeMode, val expectedTheme: AppSettingsAnalyticsEvent.ThemeSwitched.Theme)

    data class HideBalanceModel(val isChecked: Boolean, val expectedState: AnalyticsParam.OnOffState)

    private companion object {
        val hidingSettings = BalanceHidingSettings(
            isHidingEnabledInSettings = false,
            isBalanceHidden = false,
            isBalanceHidingNotificationEnabled = false,
        )
    }
}