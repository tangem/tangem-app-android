package com.tangem.core.abtests.manager.impl

import android.app.Application
import com.amplitude.experiment.Experiment
import com.amplitude.experiment.ExperimentClient
import com.amplitude.experiment.ExperimentConfig
import com.amplitude.experiment.ExperimentUser
import com.amplitude.experiment.ExposureTrackingProvider
import com.amplitude.experiment.Variant
import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.clearStaticMockk
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.util.concurrent.Future

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AmplitudeDeviceVariantsTest {

    private val application: Application = mockk()
    private val client: ExperimentClient = mockk()
    private val fetchFuture: Future<ExperimentClient> = mockk()
    private val deviceIdSource: AmplitudeDeviceIdSource = mockk()
    private val exposureTrackingProvider: ExposureTrackingProvider = mockk()
    private val config = slot<ExperimentConfig>()

    private val deviceUser = ExperimentUser.builder().deviceId(DEVICE_ID).userProperties(emptyMap()).build()

    @BeforeAll
    fun mockExperiment() {
        mockkStatic(Experiment::class)
    }

    @AfterAll
    fun unmockExperiment() {
        unmockkStatic(Experiment::class)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(client, fetchFuture, deviceIdSource)
        clearStaticMockk(Experiment::class)
        config.clear()
        every { Experiment.initialize(application, API_KEY, capture(config)) } returns client
        every { client.fetch(any()) } returns fetchFuture
        every { fetchFuture.get() } returns client
        every { client.all() } returns emptyMap()
        coEvery { deviceIdSource.await() } returns DEVICE_ID
    }

    @Test
    fun `GIVEN new variants WHEN init THEN a separate client with analytics exposure tracking is created`() {
        // Act
        createVariants().init()

        // Assert
        assertThat(config.captured.instanceName).isNotEqualTo(ExperimentConfig.Defaults.INSTANCE_NAME)
        assertThat(config.captured.exposureTrackingProvider).isSameInstanceAs(exposureTrackingProvider)
    }

    @Test
    fun `GIVEN a device id WHEN init THEN variants are fetched for the device id alone`() {
        // Act
        createVariants().init()

        // Assert
        verify(exactly = 1) { client.fetch(deviceUser) }
    }

    @Test
    fun `GIVEN no device id WHEN init THEN nothing is fetched`() {
        // Arrange
        coEvery { deviceIdSource.await() } returns null

        // Act
        createVariants().init()

        // Assert
        verify(exactly = 0) { client.fetch(any()) }
    }

    @Test
    fun `GIVEN the device assigned a value WHEN getValue THEN returns it through the exposure tracking read`() = runTest {
        // Arrange
        every { client.variant(FLAG_KEY) } returns Variant(value = ENABLED_VALUE)
        val variants = createVariants()
        variants.init()

        // Act
        val actual = variants.getValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(ENABLED_VALUE)
        verify(exactly = 1) { client.variant(FLAG_KEY) }
    }

    @Test
    fun `GIVEN the device assigned no value WHEN getValue THEN returns the default`() = runTest {
        // Arrange
        every { client.variant(FLAG_KEY) } returns Variant()
        val variants = createVariants()
        variants.init()

        // Act
        val actual = variants.getValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(CONTROL_VALUE)
    }

    @Test
    fun `GIVEN variants not initialized WHEN getValue THEN returns the default`() = runTest {
        // Act
        val actual = createVariants().getValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(CONTROL_VALUE)
    }

    @Test
    fun `GIVEN the device assigned a value WHEN getCachedValue THEN returns it through the exposure tracking read`() {
        // Arrange
        every { client.variant(FLAG_KEY) } returns Variant(value = ENABLED_VALUE)
        val variants = createVariants()
        variants.init()

        // Act
        val actual = variants.getCachedValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(ENABLED_VALUE)
        verify(exactly = 1) { client.variant(FLAG_KEY) }
    }

    @Test
    fun `GIVEN variants not fetched yet WHEN getCachedValue THEN the default without reading the client`() {
        // Arrange
        coEvery { deviceIdSource.await() } coAnswers { awaitCancellation() }
        val variants = createVariants()
        variants.init()

        // Act
        val actual = variants.getCachedValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(CONTROL_VALUE)
        verify(exactly = 0) { client.variant(any()) }
    }

    private fun createVariants() = AmplitudeDeviceVariants(
        application = application,
        apiKey = API_KEY,
        scope = TestAppCoroutineScope(),
        deviceIdSource = deviceIdSource,
        exposureTrackingProvider = exposureTrackingProvider,
    )

    private companion object {
        const val API_KEY = "api_key"
        const val DEVICE_ID = "device_id"
        const val FLAG_KEY = "flag_key"
        const val ENABLED_VALUE = "treatment"
        const val CONTROL_VALUE = "control"
    }
}