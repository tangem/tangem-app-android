package com.tangem.features.onboarding.v2.multiwallet.impl.child.accesscode.model

import androidx.compose.ui.text.input.TextFieldValue
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.features.onboarding.v2.OnboardingV2FeatureToggles
import com.tangem.features.onboarding.v2.common.analytics.OnboardingEvent
import com.tangem.features.onboarding.v2.common.analytics.OnboardingEvent.Backup.AccessCodeSource
import com.tangem.features.onboarding.v2.multiwallet.api.OnboardingMultiWalletComponent
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.multiwallet.impl.child.accesscode.ui.state.MultiWalletAccessCodeUM.Step
import com.tangem.features.onboarding.v2.multiwallet.impl.model.OnboardingMultiWalletState
import com.tangem.operations.backup.BackupService
import com.tangem.sdk.api.BackupServiceProvider
import com.tangem.sdk.api.featuretoggles.CardSdkFeatureToggles
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import com.tangem.test.core.ProvideTestModels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MultiWalletAccessCodeModelTest {

    private val multiWalletStateFlow = MutableStateFlow(
        OnboardingMultiWalletState(
            currentStep = OnboardingMultiWalletState.Step.SeedPhrase,
            accessCode = null,
            isThreeCards = true,
            currentScanResponse = mockk(),
            startFromFinalize = null,
            resultUserWallet = null,
        ),
    )

    private val parentParams: OnboardingMultiWalletComponent.Params = mockk {
        every { mode } returns OnboardingMultiWalletComponent.Mode.Onboarding
    }

    private val params: MultiWalletChildParams = mockk {
        every { multiWalletState } returns multiWalletStateFlow
        every { parentParams } returns this@MultiWalletAccessCodeModelTest.parentParams
    }

    private val analyticsHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    private val paramsContainer: ParamsContainer = mockk {
        every { require<MultiWalletChildParams>() } returns params
    }

    private val onboardingV2FeatureToggles: OnboardingV2FeatureToggles = mockk {
        every { isNewUserCodeFlowsEnabled } returns true
    }

    private val cardSdkFeatureToggles: CardSdkFeatureToggles = mockk()

    private val backupService: BackupService = mockk(relaxed = true)

    private val backupServiceProvider: BackupServiceProvider = mockk {
        every { backupService } returns this@MultiWalletAccessCodeModelTest.backupService
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsHandler, answers = false)
        clearMocks(backupService)
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(accessCode = null)
        every { cardSdkFeatureToggles.isAccessCodeEdgeSpacesEnabled } returns false
    }

    @Test
    fun `GIVEN codes do not match WHEN going back from re-enter THEN the mismatch error is cleared`() = runTest {
        // Arrange
        val model = createModel()
        val state = model.uiState.value
        state.onContinue()
        state.onAccessCodeFirstChange(TextFieldValue(FIRST_CODE))
        state.onContinue()
        state.onAccessCodeSecondChange(TextFieldValue(OTHER_CODE))
        state.onContinue()
        assertThat(model.uiState.value.hasCodesNotMatchError).isTrue()

        // Act
        model.onBack()

        // Assert
        val result = model.uiState.value
        assertThat(result.step).isEqualTo(Step.AccessCode)
        assertThat(result.hasCodesNotMatchError).isFalse()
        assertThat(result.accessCodeSecond.text).isEmpty()
        assertThat(result.accessCodeFirst.text).isEqualTo(FIRST_CODE)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN mode WHEN sheet opened THEN screen opened and setting started are sent with its source`(
        model: SourceModel,
    ) = runTest {
        // Arrange
        every { parentParams.mode } returns model.mode

        // Act
        createModel()

        // Assert
        verifyOrder {
            analyticsHandler.send(OnboardingEvent.Backup.CreateAccessCodeScreenOpened(model.expectedSource))
            analyticsHandler.send(OnboardingEvent.Backup.SettingAccessCodeStarted(model.expectedSource))
        }
    }

    @Test
    fun `GIVEN edge spaces toggle off WHEN code with edge spaces set THEN code is set as typed without warning`() =
        runTest {
            // Arrange
            val model = createModel()
            val code = " $FIRST_CODE "

            // Act
            model.enterFirstCode(code)
            val hasWarning = model.uiState.value.hasEdgeSpacesWarning
            model.confirmCode(code)

            // Assert
            assertThat(hasWarning).isFalse()
            verify { backupService.setAccessCode(code) }
            assertThat(multiWalletStateFlow.value.accessCode?.accessCode).isEqualTo(code)
        }

    @Test
    fun `GIVEN edge spaces toggle off WHEN code of spaces only THEN too short error`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        model.enterFirstCode("    ")

        // Assert
        assertThat(model.uiState.value.step).isEqualTo(Step.AccessCode)
        assertThat(model.uiState.value.hasAtLeast4CharError).isTrue()
    }

    @Test
    fun `GIVEN edge spaces toggle on WHEN first continue with edge spaces THEN warning shown and step kept`() = runTest {
        // Arrange
        every { cardSdkFeatureToggles.isAccessCodeEdgeSpacesEnabled } returns true
        val model = createModel()

        // Act
        model.enterFirstCode(" $FIRST_CODE")

        // Assert
        assertThat(model.uiState.value.step).isEqualTo(Step.AccessCode)
        assertThat(model.uiState.value.hasEdgeSpacesWarning).isTrue()
    }

    @Test
    fun `GIVEN edge spaces warning shown WHEN continue again with the same code THEN confirm step opened`() = runTest {
        // Arrange
        every { cardSdkFeatureToggles.isAccessCodeEdgeSpacesEnabled } returns true
        val model = createModel()
        model.enterFirstCode(" $FIRST_CODE")

        // Act
        model.uiState.value.onContinue()

        // Assert
        assertThat(model.uiState.value.step).isEqualTo(Step.ConfirmAccessCode)
        assertThat(model.uiState.value.hasEdgeSpacesWarning).isFalse()
    }

    @Test
    fun `GIVEN edge spaces warning shown WHEN code changed THEN warning hidden and shown again on continue`() =
        runTest {
            // Arrange
            every { cardSdkFeatureToggles.isAccessCodeEdgeSpacesEnabled } returns true
            val model = createModel()
            model.enterFirstCode(" $FIRST_CODE")

            // Act
            model.uiState.value.onAccessCodeFirstChange(TextFieldValue("$FIRST_CODE "))
            val isWarningShownAfterChange = model.uiState.value.hasEdgeSpacesWarning
            model.uiState.value.onContinue()

            // Assert
            assertThat(isWarningShownAfterChange).isFalse()
            assertThat(model.uiState.value.step).isEqualTo(Step.AccessCode)
            assertThat(model.uiState.value.hasEdgeSpacesWarning).isTrue()
        }

    @Test
    fun `GIVEN edge spaces warning shown WHEN back to intro and the same code entered THEN warning shown again`() =
        runTest {
            // Arrange
            every { cardSdkFeatureToggles.isAccessCodeEdgeSpacesEnabled } returns true
            val model = createModel()
            model.enterFirstCode(" $FIRST_CODE")

            // Act
            model.onBack()
            model.enterFirstCode(" $FIRST_CODE")

            // Assert
            assertThat(model.uiState.value.step).isEqualTo(Step.AccessCode)
            assertThat(model.uiState.value.hasEdgeSpacesWarning).isTrue()
        }

    @Test
    fun `GIVEN edge spaces toggle on WHEN code of spaces only THEN too short error`() = runTest {
        // Arrange
        every { cardSdkFeatureToggles.isAccessCodeEdgeSpacesEnabled } returns true
        val model = createModel()

        // Act
        model.enterFirstCode("    ")

        // Assert
        assertThat(model.uiState.value.hasAtLeast4CharError).isTrue()
        assertThat(model.uiState.value.hasEdgeSpacesWarning).isFalse()
    }

    @Test
    fun `GIVEN edge spaces toggle on WHEN code with edge spaces confirmed THEN code is set as typed`() = runTest {
        // Arrange
        every { cardSdkFeatureToggles.isAccessCodeEdgeSpacesEnabled } returns true
        val model = createModel()
        model.enterFirstCode(" $FIRST_CODE")
        model.uiState.value.onContinue()

        // Act
        model.confirmCode(" $FIRST_CODE")

        // Assert
        verify { backupService.setAccessCode(" $FIRST_CODE") }
        assertThat(multiWalletStateFlow.value.accessCode?.accessCode).isEqualTo(" $FIRST_CODE")
    }

    @Test
    fun `GIVEN edge spaces toggle on WHEN confirmation lacks the edge space THEN codes do not match`() = runTest {
        // Arrange
        every { cardSdkFeatureToggles.isAccessCodeEdgeSpacesEnabled } returns true
        val model = createModel()
        model.enterFirstCode(" $FIRST_CODE")
        model.uiState.value.onContinue()

        // Act
        model.confirmCode(FIRST_CODE)

        // Assert
        assertThat(model.uiState.value.hasCodesNotMatchError).isTrue()
        verify(exactly = 0) { backupService.setAccessCode(any()) }
    }

    @Test
    fun `GIVEN edge spaces toggle on WHEN sheet opened THEN paste is not allowed`() = runTest {
        // Arrange
        every { cardSdkFeatureToggles.isAccessCodeEdgeSpacesEnabled } returns true

        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value.isPasteAllowed).isFalse()
    }

    @Test
    fun `GIVEN edge spaces toggle off WHEN sheet opened THEN paste is allowed`() = runTest {
        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value.isPasteAllowed).isTrue()
    }

    private fun provideTestModels() = listOf(
        SourceModel(OnboardingMultiWalletComponent.Mode.Onboarding, AccessCodeSource.Onboarding),
        SourceModel(OnboardingMultiWalletComponent.Mode.AddBackup, AccessCodeSource.WalletSettingsBackup),
    )

    data class SourceModel(val mode: OnboardingMultiWalletComponent.Mode, val expectedSource: AccessCodeSource)

    private fun TestScope.createModel() = MultiWalletAccessCodeModel(
        paramsContainer = paramsContainer,
        dispatchers = createTestingCoroutineDispatcherProvider(),
        backupServiceProvider = backupServiceProvider,
        analyticsHandler = analyticsHandler,
        onboardingV2FeatureToggles = onboardingV2FeatureToggles,
        cardSdkFeatureToggles = cardSdkFeatureToggles,
    )

    private fun MultiWalletAccessCodeModel.enterFirstCode(code: String) {
        uiState.value.onContinue()
        uiState.value.onAccessCodeFirstChange(TextFieldValue(code))
        uiState.value.onContinue()
    }

    private fun MultiWalletAccessCodeModel.confirmCode(code: String) {
        uiState.value.onAccessCodeSecondChange(TextFieldValue(code))
        uiState.value.onContinue()
    }

    private companion object {
        const val FIRST_CODE = "1234"
        const val OTHER_CODE = "5678"
    }
}