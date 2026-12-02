package com.tangem.core.abtests.manager.impl

import android.app.Application
import com.amplitude.experiment.Experiment
import com.amplitude.experiment.ExperimentClient
import com.amplitude.experiment.ExperimentConfig
import com.amplitude.experiment.ExperimentUser
import com.amplitude.experiment.Variant
import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestsUser
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.utils.coroutines.AppCoroutineScope
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.clearStaticMockk
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AmplitudeWalletsVariantsTest {

    private val application: Application = mockk()
    private val client: ExperimentClient = mockk()
    private val deviceIdSource: AmplitudeDeviceIdSource = mockk()
    private val exposureTracker: AmplitudeExposureTracker = mockk()
    private val config = slot<ExperimentConfig>()

    private var storedVariants: Map<String, Variant> = emptyMap()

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
        clearMocks(client, deviceIdSource, exposureTracker)
        clearStaticMockk(Experiment::class)
        config.clear()
        storedVariants = emptyMap()
        every { Experiment.initialize(application, API_KEY, capture(config)) } returns client
        every { client.all() } answers { storedVariants }
        every { exposureTracker.track(any(), any(), any(), any()) } just Runs
        coEvery { deviceIdSource.await() } returns DEVICE_ID
    }

    @Test
    fun `GIVEN new variants WHEN init THEN a separate client without its own exposure tracking is created`() {
        // Act
        createVariants().init()

        // Assert
        assertThat(config.captured.instanceName).isNotEqualTo(ExperimentConfig.Defaults.INSTANCE_NAME)
        assertThat(config.captured.automaticExposureTracking).isFalse()
    }

    @Test
    fun `GIVEN launch wallets WHEN fetched THEN every wallet is fetched with the device id`() {
        // Arrange
        stubFetch(FIRST_USER, mapOf())
        stubFetch(SECOND_USER, mapOf())
        val variants = createVariants()
        variants.init()

        // Act
        variants.setLaunchUsers(listOf(FIRST_USER, SECOND_USER))

        // Assert
        verify(exactly = 1) { client.fetch(experimentUser(FIRST_USER, DEVICE_ID)) }
        verify(exactly = 1) { client.fetch(experimentUser(SECOND_USER, DEVICE_ID)) }
    }

    @Test
    fun `GIVEN one wallet in treatment WHEN getValue THEN treatment is returned and its exposure tracked`() = runTest {
        // Arrange
        stubFetch(FIRST_USER, mapOf(FLAG_KEY to CONTROL_VARIANT))
        stubFetch(SECOND_USER, mapOf(FLAG_KEY to TREATMENT_VARIANT))
        val variants = createVariants()
        variants.init()
        variants.setLaunchUsers(listOf(FIRST_USER, SECOND_USER))

        // Act
        val actual = variants.getValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(TREATMENT_VALUE)
        verify(exactly = 1) { exposureTracker.track(FLAG_KEY, TREATMENT_VALUE, EXPERIMENT_KEY) }
        verify(exactly = 0) { client.variant(any()) }
    }

    @Test
    fun `GIVEN every wallet in control WHEN getValue THEN control is returned and its exposure tracked`() = runTest {
        // Arrange
        stubFetch(FIRST_USER, mapOf(FLAG_KEY to CONTROL_VARIANT))
        val variants = createVariants()
        variants.init()
        variants.setLaunchUsers(listOf(FIRST_USER))

        // Act
        val actual = variants.getValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(CONTROL_VALUE)
        verify(exactly = 1) { exposureTracker.track(FLAG_KEY, CONTROL_VALUE, EXPERIMENT_KEY) }
    }

    @Test
    fun `GIVEN an earlier wallet outside the experiment WHEN a later one is in treatment THEN treatment is returned`() =
        runTest {
            // Arrange
            stubFetch(FIRST_USER, mapOf(FLAG_KEY to OFF_VARIANT))
            stubFetch(SECOND_USER, mapOf(FLAG_KEY to TREATMENT_VARIANT))
            val variants = createVariants()
            variants.init()
            variants.setLaunchUsers(listOf(FIRST_USER, SECOND_USER))

            // Act
            val actual = variants.getValue(FLAG_KEY, CONTROL_VALUE)

            // Assert
            assertThat(actual).isEqualTo(TREATMENT_VALUE)
        }

    @Test
    fun `GIVEN only wallets outside the experiment WHEN getValue THEN the default is returned without exposure`() =
        runTest {
            // Arrange
            stubFetch(FIRST_USER, mapOf(FLAG_KEY to OFF_VARIANT))
            val variants = createVariants()
            variants.init()
            variants.setLaunchUsers(listOf(FIRST_USER))

            // Act
            val actual = variants.getValue(FLAG_KEY, CONTROL_VALUE)

            // Assert
            assertThat(actual).isEqualTo(CONTROL_VALUE)
            verify(exactly = 0) { exposureTracker.track(any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN a value already returned WHEN getValue again THEN the exposure is tracked once`() = runTest {
        // Arrange
        stubFetch(FIRST_USER, mapOf(FLAG_KEY to TREATMENT_VARIANT))
        val variants = createVariants()
        variants.init()
        variants.setLaunchUsers(listOf(FIRST_USER))
        variants.getValue(FLAG_KEY, CONTROL_VALUE)

        // Act
        variants.getValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        verify(exactly = 1) { exposureTracker.track(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a wallet still being fetched WHEN getValue times out on control THEN the default without exposure`() =
        runTest {
            // Arrange
            val pool = Executors.newSingleThreadExecutor()
            val secondFetchStarted = CountDownLatch(1)
            val releaseSecondFetch = CountDownLatch(1)
            val pendingFetch: Future<ExperimentClient> = mockk()
            every { pendingFetch.get() } answers {
                secondFetchStarted.countDown()
                releaseSecondFetch.await(WAIT_SECONDS, TimeUnit.SECONDS)
                client
            }
            stubFetch(FIRST_USER, mapOf(FLAG_KEY to CONTROL_VARIANT))
            every { client.fetch(experimentUser(SECOND_USER, DEVICE_ID)) } returns pendingFetch
            val variants = createVariants(scope = TestAppCoroutineScope(pool.asCoroutineDispatcher()))
            variants.init()
            variants.setLaunchUsers(listOf(FIRST_USER, SECOND_USER))
            secondFetchStarted.await(WAIT_SECONDS, TimeUnit.SECONDS)

            // Act
            val actual = variants.getValue(FLAG_KEY, CONTROL_VALUE)
            releaseSecondFetch.countDown()
            pool.shutdown()

            // Assert
            assertThat(actual).isEqualTo(CONTROL_VALUE)
            verify(exactly = 0) { exposureTracker.track(any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN no wallet assigned a variant WHEN getValue THEN the default is returned without exposure`() = runTest {
        // Arrange
        stubFetch(FIRST_USER, mapOf())
        val variants = createVariants()
        variants.init()
        variants.setLaunchUsers(listOf(FIRST_USER))

        // Act
        val actual = variants.getValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(CONTROL_VALUE)
        verify(exactly = 0) { exposureTracker.track(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a wallet fetch fails WHEN another wallet is in treatment THEN treatment is returned`() = runTest {
        // Arrange
        val failedFetch: Future<ExperimentClient> = mockk()
        every { failedFetch.get() } throws ExecutionException(IOException())
        every { client.fetch(experimentUser(FIRST_USER, DEVICE_ID)) } returns failedFetch
        stubFetch(SECOND_USER, mapOf(FLAG_KEY to TREATMENT_VARIANT))
        val variants = createVariants()
        variants.init()
        variants.setLaunchUsers(listOf(FIRST_USER, SECOND_USER))

        // Act
        val actual = variants.getValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(TREATMENT_VALUE)
    }

    @Test
    fun `GIVEN no device id WHEN fetched THEN wallets are fetched by user id alone`() {
        // Arrange
        coEvery { deviceIdSource.await() } returns null
        stubFetch(FIRST_USER, mapOf(), deviceId = null)
        val variants = createVariants()
        variants.init()

        // Act
        variants.setLaunchUsers(listOf(FIRST_USER))

        // Assert
        verify(exactly = 1) { client.fetch(experimentUser(FIRST_USER, deviceId = null)) }
    }

    @Test
    fun `GIVEN no launch wallets WHEN getValue THEN the default is returned without waiting for the device id`() =
        runTest {
            // Arrange
            val variants = createVariants()
            variants.init()

            // Act
            variants.setLaunchUsers(emptyList())
            val actual = variants.getValue(FLAG_KEY, CONTROL_VALUE)

            // Assert
            assertThat(actual).isEqualTo(CONTROL_VALUE)
            coVerify(exactly = 0) { deviceIdSource.await() }
        }

    @Test
    fun `GIVEN launch wallets already set WHEN set again THEN only the first set is fetched`() {
        // Arrange
        stubFetch(FIRST_USER, mapOf())
        val variants = createVariants()
        variants.init()
        variants.setLaunchUsers(listOf(FIRST_USER))

        // Act
        variants.setLaunchUsers(listOf(SECOND_USER))

        // Assert
        verify(exactly = 0) { client.fetch(experimentUser(SECOND_USER, DEVICE_ID)) }
    }

    @Test
    fun `GIVEN variants not initialized WHEN getValue THEN the default is returned`() = runTest {
        // Act
        val actual = createVariants().getValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(CONTROL_VALUE)
    }

    @Test
    fun `GIVEN one wallet in treatment WHEN getCachedValue twice THEN treatment with one exposure`() {
        // Arrange
        stubFetch(FIRST_USER, mapOf(FLAG_KEY to CONTROL_VARIANT))
        stubFetch(SECOND_USER, mapOf(FLAG_KEY to TREATMENT_VARIANT))
        val variants = createVariants()
        variants.init()
        variants.setLaunchUsers(listOf(FIRST_USER, SECOND_USER))

        // Act
        val first = variants.getCachedValue(FLAG_KEY, CONTROL_VALUE)
        val second = variants.getCachedValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(listOf(first, second)).containsExactly(TREATMENT_VALUE, TREATMENT_VALUE)
        verify(exactly = 1) { exposureTracker.track(FLAG_KEY, TREATMENT_VALUE, EXPERIMENT_KEY) }
    }

    @Test
    fun `GIVEN launch wallets not fetched yet WHEN getCachedValue THEN the default without exposure`() {
        // Arrange
        val variants = createVariants()
        variants.init()

        // Act
        val actual = variants.getCachedValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(CONTROL_VALUE)
        verify(exactly = 0) { exposureTracker.track(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN variants not initialized WHEN getCachedValue THEN the default is returned`() {
        // Act
        val actual = createVariants().getCachedValue(FLAG_KEY, CONTROL_VALUE)

        // Assert
        assertThat(actual).isEqualTo(CONTROL_VALUE)
    }

    private fun stubFetch(user: ABTestsUser, variants: Map<String, Variant>, deviceId: String? = DEVICE_ID) {
        val future: Future<ExperimentClient> = mockk()
        every { future.get() } answers {
            storedVariants = variants
            client
        }
        every { client.fetch(experimentUser(user, deviceId)) } returns future
    }

    private fun experimentUser(user: ABTestsUser, deviceId: String?) = ExperimentUser.builder()
        .userId(user.userId)
        .deviceId(deviceId)
        .userProperties(
            mapOf(
                AnalyticsParam.BATCH to BATCH,
                AnalyticsParam.PRODUCT_TYPE to PRODUCT_TYPE,
                AnalyticsParam.FIRMWARE to FIRMWARE,
            ),
        )
        .build()

    private fun createVariants(scope: AppCoroutineScope = TestAppCoroutineScope()) = AmplitudeWalletsVariants(
        application = application,
        apiKey = API_KEY,
        scope = scope,
        deviceIdSource = deviceIdSource,
        exposureTracker = exposureTracker,
    )

    private companion object {
        const val API_KEY = "api_key"
        const val DEVICE_ID = "device_id"
        const val FLAG_KEY = "flag_key"
        const val EXPERIMENT_KEY = "exp_1"
        const val TREATMENT_VALUE = "treatment"
        const val CONTROL_VALUE = "control"
        const val BATCH = "AC03"
        const val PRODUCT_TYPE = "Wallet"
        const val FIRMWARE = "4.52r"
        val TREATMENT_VARIANT = Variant(value = TREATMENT_VALUE, expKey = EXPERIMENT_KEY)
        val CONTROL_VARIANT = Variant(value = CONTROL_VALUE, expKey = EXPERIMENT_KEY)
        val OFF_VARIANT = Variant(value = "off", metadata = mapOf("default" to true))
        const val WAIT_SECONDS = 5L
        val FIRST_USER = ABTestsUser(userId = "first", batch = BATCH, productType = PRODUCT_TYPE, firmware = FIRMWARE)
        val SECOND_USER = ABTestsUser(userId = "second", batch = BATCH, productType = PRODUCT_TYPE, firmware = FIRMWARE)
    }
}