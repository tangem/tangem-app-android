package com.tangem.features.onboarding.v2.multiwallet.impl.child.accesscode.model

import androidx.compose.ui.text.input.TextFieldValue
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.features.onboarding.v2.OnboardingV2FeatureToggles
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.multiwallet.impl.child.accesscode.ui.state.MultiWalletAccessCodeUM.Step
import com.tangem.features.onboarding.v2.multiwallet.impl.model.OnboardingMultiWalletState
import com.tangem.sdk.api.BackupServiceProvider
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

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

    private val params: MultiWalletChildParams = mockk {
        every { multiWalletState } returns multiWalletStateFlow
    }

    private val paramsContainer: ParamsContainer = mockk {
        every { require<MultiWalletChildParams>() } returns params
    }

    private val onboardingV2FeatureToggles: OnboardingV2FeatureToggles = mockk {
        every { isNewUserCodeFlowsEnabled } returns true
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

    private fun TestScope.createModel() = MultiWalletAccessCodeModel(
        paramsContainer = paramsContainer,
        dispatchers = createTestingCoroutineDispatcherProvider(),
        backupServiceProvider = mockk<BackupServiceProvider>(),
        analyticsHandler = mockk<AnalyticsEventHandler>(relaxUnitFun = true),
        onboardingV2FeatureToggles = onboardingV2FeatureToggles,
    )

    private companion object {
        const val FIRST_CODE = "1234"
        const val OTHER_CODE = "5678"
    }
}