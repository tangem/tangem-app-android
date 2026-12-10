package com.tangem.features.allservices.impl

import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestTarget
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class DefaultAllServicesFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val abTestsManager: ABTestsManager = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(featureTogglesManager, abTestsManager)
        every { featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1720_ALL_SERVICES_ENABLED) } returns true
    }

    @Test
    fun `GIVEN toggle on and any wallet in treatment WHEN variant fetched THEN enabled`() = runTest {
        // Arrange
        stubVariant(TREATMENT)
        val toggles = createToggles()

        // Act
        toggles.fetchAllServicesVariant()

        // Assert
        assertThat(toggles.isAllServicesEnabled).isTrue()
        coVerify(exactly = 1) { abTestsManager.getValue(EXPERIMENT_KEY, CONTROL, ABTestTarget.AnyWallet) }
    }

    @Test
    fun `GIVEN toggle on and control WHEN variant fetched THEN disabled`() = runTest {
        // Arrange
        stubVariant(CONTROL)
        val toggles = createToggles()

        // Act
        toggles.fetchAllServicesVariant()

        // Assert
        assertThat(toggles.isAllServicesEnabled).isFalse()
    }

    @Test
    fun `GIVEN treatment WHEN variant not fetched yet THEN disabled without reading it`() {
        // Arrange
        stubVariant(TREATMENT)

        // Act
        val actual = createToggles().isAllServicesEnabled

        // Assert
        assertThat(actual).isFalse()
        coVerify(exactly = 0) { abTestsManager.getValue(any(), any(), any()) }
    }

    @Test
    fun `GIVEN toggle off WHEN variant fetched THEN disabled without reading the variant`() = runTest {
        // Arrange
        every { featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1720_ALL_SERVICES_ENABLED) } returns false
        stubVariant(TREATMENT)
        val toggles = createToggles()

        // Act
        toggles.fetchAllServicesVariant()

        // Assert
        assertThat(toggles.isAllServicesEnabled).isFalse()
        coVerify(exactly = 0) { abTestsManager.getValue(any(), any(), any()) }
    }

    @Test
    fun `GIVEN variant fetched WHEN fetched again THEN the variant is not read again`() = runTest {
        // Arrange
        stubVariant(TREATMENT)
        val toggles = createToggles()
        toggles.fetchAllServicesVariant()

        // Act
        toggles.fetchAllServicesVariant()

        // Assert
        assertThat(toggles.isAllServicesEnabled).isTrue()
        coVerify(exactly = 1) { abTestsManager.getValue(any(), any(), any()) }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN phase two toggle WHEN read THEN phase two follows it`(isToggleEnabled: Boolean) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_2020_ALL_SERVICES_PHASE_TWO_ENABLED)
        } returns isToggleEnabled

        // Act
        val actual = createToggles().isPhaseTwoEnabled

        // Assert
        assertThat(actual).isEqualTo(isToggleEnabled)
    }

    private fun stubVariant(value: String) {
        coEvery { abTestsManager.getValue(EXPERIMENT_KEY, CONTROL, ABTestTarget.AnyWallet) } returns value
    }

    private fun createToggles() = DefaultAllServicesFeatureToggles(
        featureTogglesManager = featureTogglesManager,
        abTestsManager = abTestsManager,
        appScope = TestAppCoroutineScope(),
    )

    private companion object {
        const val EXPERIMENT_KEY = "twi_1720_all_services"
        const val CONTROL = "control"
        const val TREATMENT = "treatment"
    }
}