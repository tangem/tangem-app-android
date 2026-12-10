package com.tangem.sdk.api.experiments

import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestTarget
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultSimpleRestoreExperimentsTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val abTestsManager: ABTestsManager = mockk()

    private val experiments = DefaultSimpleRestoreExperiments(featureTogglesManager, abTestsManager)

    @BeforeEach
    fun resetMocks() {
        clearMocks(featureTogglesManager, abTestsManager)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN toggle and device variant WHEN flag read THEN treatment only when toggle on`(model: VariantModel) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1814_NEW_USER_CODE_FLOWS_ENABLED)
        } returns model.isToggleEnabled
        every {
            abTestsManager.getCachedValue(key = model.flag.key, defaultValue = CONTROL, target = ABTestTarget.Device)
        } returns model.variant

        // Act
        val actual = model.flag.read(experiments)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        verify(exactly = if (model.isToggleEnabled) 1 else 0) {
            abTestsManager.getCachedValue(key = any(), defaultValue = any(), target = any())
        }
    }

    private fun provideTestModels(): List<VariantModel> = Flag.entries.flatMap { flag ->
        listOf(
            VariantModel(flag = flag, isToggleEnabled = false, variant = TREATMENT, expected = false),
            VariantModel(flag = flag, isToggleEnabled = true, variant = TREATMENT, expected = true),
            VariantModel(flag = flag, isToggleEnabled = true, variant = CONTROL, expected = false),
            VariantModel(flag = flag, isToggleEnabled = true, variant = "unknown", expected = false),
        )
    }

    data class VariantModel(
        val flag: Flag,
        val isToggleEnabled: Boolean,
        val variant: String,
        val expected: Boolean,
    )

    enum class Flag(val key: String, val read: (SimpleRestoreExperiments) -> Boolean) {
        AccessCodeScreens("twi_1814_access_code_screens", { it.isAccessCodeScreensEnabled }),
        ForgotAccessCode("twi_1815_forgot_access_code", { it.isForgotAccessCodeEnabled }),
        ActivatedWalletOnboarding("twi_1348_activated_wallet_onboarding", { it.isActivatedWalletSyncEnabled }),
    }

    private companion object {
        const val CONTROL = "control"
        const val TREATMENT = "treatment"
    }
}