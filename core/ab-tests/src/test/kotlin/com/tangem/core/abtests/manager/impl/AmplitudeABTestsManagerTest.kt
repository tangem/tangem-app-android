package com.tangem.core.abtests.manager.impl

import android.app.Application
import com.amplitude.experiment.Experiment
import com.amplitude.experiment.ExperimentClient
import com.amplitude.experiment.ExperimentConfig
import com.amplitude.experiment.ExperimentUser
import com.amplitude.experiment.Variant
import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestTarget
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
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AmplitudeABTestsManagerTest {

    private val application: Application = mockk()
    private val client: ExperimentClient = mockk()
    private val fetchFuture: Future<ExperimentClient> = mockk()
    private val config = slot<ExperimentConfig>()
    private val deviceVariants: AmplitudeDeviceVariants = mockk(relaxed = true)
    private val walletsVariants: AmplitudeWalletsVariants = mockk(relaxed = true)

    private val walletUser = experimentUser(USER_ID)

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
        clearMocks(client, fetchFuture, deviceVariants, walletsVariants)
        clearStaticMockk(Experiment::class)
        config.clear()
        every { Experiment.initializeWithAmplitudeAnalytics(application, API_KEY, capture(config)) } returns client
        every { client.fetch(any()) } returns fetchFuture
        every { client.setUser(any()) } just Runs
        every { fetchFuture.get() } returns client
        every { client.all() } returns emptyMap()
    }

    @Test
    fun `GIVEN new manager WHEN init THEN automatic fetch on identity change is disabled`() {
        // Act
        createManager().init()

        // Assert
        assertThat(config.captured.automaticFetchOnAmplitudeIdentityChange).isFalse()
    }

    @Test
    fun `GIVEN new manager WHEN init THEN variants are fetched once`() {
        // Act
        createManager().init()

        // Assert
        verify(exactly = 1) { client.fetch(any()) }
    }

    @Test
    fun `GIVEN new manager WHEN init THEN device and wallets variants are initialized`() {
        // Act
        createManager().init()

        // Assert
        verify(exactly = 1) { deviceVariants.init() }
        verify(exactly = 1) { walletsVariants.init() }
    }

    @Test
    fun `GIVEN launch wallets WHEN setLaunchWallets THEN they go to the wallets variants`() {
        // Arrange
        val users = listOf(ABTestsUser(userId = USER_ID, batch = BATCH, productType = PRODUCT_TYPE, firmware = FIRMWARE))

        // Act
        createManager().setLaunchWallets(users)

        // Assert
        verify(exactly = 1) { walletsVariants.setLaunchUsers(users) }
    }

    @Test
    fun `GIVEN any wallet target WHEN getValue THEN the wallets variant is returned without the main client`() =
        runTest {
            // Arrange
            coEvery { walletsVariants.getValue(FLAG_KEY, DEFAULT_VALUE) } returns ENABLED_VALUE
            val manager = createManager()
            manager.init()

            // Act
            val actual = manager.getValue(FLAG_KEY, DEFAULT_VALUE, ABTestTarget.AnyWallet)

            // Assert
            assertThat(actual).isEqualTo(ENABLED_VALUE)
            verify(exactly = 0) { client.variant(any()) }
        }

    @Test
    fun `GIVEN device target WHEN getValue THEN the device variant is returned without the main client`() = runTest {
        // Arrange
        coEvery { deviceVariants.getValue(FLAG_KEY, DEFAULT_VALUE) } returns ENABLED_VALUE
        val manager = createManager()
        manager.init()

        // Act
        val actual = manager.getValue(FLAG_KEY, DEFAULT_VALUE, ABTestTarget.Device)

        // Assert
        assertThat(actual).isEqualTo(ENABLED_VALUE)
        verify(exactly = 0) { client.variant(any()) }
    }

    @Test
    fun `GIVEN selected wallet target WHEN getValue THEN the main client variant is returned`() = runTest {
        // Arrange
        every { client.variant(FLAG_KEY) } returns Variant(value = ENABLED_VALUE)
        val manager = createManager()
        manager.init()

        // Act
        val actual = manager.getValue(FLAG_KEY, DEFAULT_VALUE, ABTestTarget.SelectedWallet)

        // Assert
        assertThat(actual).isEqualTo(ENABLED_VALUE)
        coVerify(exactly = 0) { walletsVariants.getValue(any(), any()) }
        coVerify(exactly = 0) { deviceVariants.getValue(any(), any()) }
    }

    @Test
    fun `GIVEN any wallet target WHEN getCachedValue THEN the wallets variant is returned without the main client`() {
        // Arrange
        every { walletsVariants.getCachedValue(FLAG_KEY, DEFAULT_VALUE) } returns ENABLED_VALUE
        val manager = createManager()
        manager.init()

        // Act
        val actual = manager.getCachedValue(FLAG_KEY, DEFAULT_VALUE, ABTestTarget.AnyWallet)

        // Assert
        assertThat(actual).isEqualTo(ENABLED_VALUE)
        verify(exactly = 0) { client.variant(any()) }
    }

    @Test
    fun `GIVEN device target WHEN getCachedValue THEN the device variant is returned without the main client`() {
        // Arrange
        every { deviceVariants.getCachedValue(FLAG_KEY, DEFAULT_VALUE) } returns ENABLED_VALUE
        val manager = createManager()
        manager.init()

        // Act
        val actual = manager.getCachedValue(FLAG_KEY, DEFAULT_VALUE, ABTestTarget.Device)

        // Assert
        assertThat(actual).isEqualTo(ENABLED_VALUE)
        verify(exactly = 0) { client.variant(any()) }
    }

    @Test
    fun `GIVEN initialized manager WHEN init again THEN client is not recreated`() {
        // Arrange
        val manager = createManager()
        manager.init()

        // Act
        manager.init()

        // Assert
        verify(exactly = 1) { Experiment.initializeWithAmplitudeAnalytics(any(), any(), any()) }
        verify(exactly = 1) { client.fetch(any()) }
    }

    @Test
    fun `GIVEN initialized manager WHEN setUserProperties THEN variants are fetched for the user`() {
        // Arrange
        val manager = createManager()
        manager.init()

        // Act
        manager.setWalletUser()

        // Assert
        verify(exactly = 1) { client.fetch(walletUser) }
    }

    @Test
    fun `GIVEN user already set WHEN setUserProperties with the same user THEN variants are not fetched again`() {
        // Arrange
        val manager = createManager()
        manager.init()
        manager.setWalletUser()

        // Act
        manager.setWalletUser()

        // Assert
        verify(exactly = 1) { client.fetch(walletUser) }
    }

    @Test
    fun `GIVEN user set WHEN removeUserProperties THEN user is cleared without a fetch`() {
        // Arrange
        val manager = createManager()
        manager.init()
        manager.setWalletUser()

        // Act
        manager.removeUserProperties()

        // Assert
        verify(exactly = 1) { client.setUser(ExperimentUser()) }
        verify(exactly = 0) { client.fetch(ExperimentUser()) }
    }

    @Test
    fun `GIVEN user removed WHEN setUserProperties with the same user THEN variants are fetched again`() {
        // Arrange
        val manager = createManager()
        manager.init()
        manager.setWalletUser()
        manager.removeUserProperties()

        // Act
        manager.setWalletUser()

        // Assert
        verify(exactly = 2) { client.fetch(walletUser) }
    }

    @Test
    fun `GIVEN no variant on device WHEN getCachedValue THEN returns null without exposure`() {
        // Arrange
        val manager = createManager()
        manager.init()

        // Act
        val actual = manager.getCachedValue(FLAG_KEY)

        // Assert
        assertThat(actual).isNull()
        verify(exactly = 0) { client.variant(any()) }
    }

    @Test
    fun `GIVEN variant on device WHEN getCachedValue THEN returns it through the exposure tracking read`() {
        // Arrange
        val variant = Variant(value = "treatment")
        every { client.all() } returns mapOf(FLAG_KEY to variant)
        every { client.variant(FLAG_KEY) } returns variant
        val manager = createManager()
        manager.init()

        // Act
        val actual = manager.getCachedValue(FLAG_KEY)

        // Assert
        assertThat(actual).isEqualTo("treatment")
        verify(exactly = 1) { client.variant(FLAG_KEY) }
    }

    @Test
    fun `GIVEN manager not initialized WHEN getCachedValue THEN returns null`() {
        // Act
        val actual = createManager().getCachedValue(FLAG_KEY)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN a variant with a payload WHEN peekPayload THEN its JSON text is returned`() {
        // Arrange
        val payload = JSONObject().put("survey_id", 283996)
        every { client.all() } returns mapOf(KEY to Variant(value = "funded_30d", payload = payload))
        val manager = createManager()
        manager.init()

        // Act
        val actual = manager.peekPayload(KEY)

        // Assert
        assertThat(actual).isEqualTo(PAYLOAD)
    }

    @Test
    fun `GIVEN a variant without a payload WHEN peekPayload THEN there is none`() {
        // Arrange
        every { client.all() } returns mapOf(KEY to Variant(value = "funded_30d"))
        val manager = createManager()
        manager.init()

        // Act
        val actual = manager.peekPayload(KEY)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN a manager not initialized WHEN peekPayload THEN there is none`() {
        // Act
        val actual = createManager().peekPayload(KEY)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN variants fetched for the user WHEN hasFetchedVariants THEN only that user has them`() {
        // Arrange
        val manager = createManager()
        manager.init()

        // Act
        manager.setWalletUser()

        // Assert
        assertThat(listOf(manager.hasFetchedVariants(USER_ID), manager.hasFetchedVariants(OTHER_USER_ID)))
            .containsExactly(true, false)
            .inOrder()
    }

    @Test
    fun `GIVEN the fetch for the user fails WHEN hasFetchedVariants THEN the variants are not the user's`() {
        // Arrange
        val manager = createManager()
        manager.init()
        every { fetchFuture.get() } throws ExecutionException(IOException())

        // Act
        manager.setWalletUser()

        // Assert
        assertThat(manager.hasFetchedVariants(USER_ID)).isFalse()
    }

    @Test
    fun `GIVEN variants fetched for the user WHEN the user is removed THEN they are no longer the user's`() {
        // Arrange
        val manager = createManager()
        manager.init()
        manager.setWalletUser()

        // Act
        manager.removeUserProperties()

        // Assert
        assertThat(manager.hasFetchedVariants(USER_ID)).isFalse()
    }

    @Test
    fun `GIVEN variants fetched for the user WHEN another user is set THEN they are no longer the user's`() = runTest {
        // Arrange
        val manager = createManager(scope = TestAppCoroutineScope(backgroundScope.coroutineContext))
        manager.init()
        manager.setWalletUser()
        runCurrent()

        // Act
        manager.setWalletUser(userId = OTHER_USER_ID)

        // Assert
        assertThat(manager.hasFetchedVariants(USER_ID)).isFalse()
    }

    @Test
    fun `GIVEN another user set while a fetch is in flight WHEN it completes THEN it is not marked as that user's`() {
        // Arrange
        val failedFetch: Future<ExperimentClient> = mockk()
        every { failedFetch.get() } throws ExecutionException(IOException())
        every { client.fetch(experimentUser(OTHER_USER_ID)) } returns failedFetch
        val manager = createManager()
        manager.init()
        every { client.fetch(walletUser) } answers {
            manager.setWalletUser(userId = OTHER_USER_ID)
            fetchFuture
        }

        // Act
        manager.setWalletUser()

        // Assert
        assertThat(manager.hasFetchedVariants(USER_ID)).isFalse()
    }

    @Test
    fun `GIVEN the user switched away and back while its fetch is in flight WHEN it completes THEN it is the user's`() {
        // Arrange
        val manager = createManager()
        manager.init()
        every { client.fetch(walletUser) } answers {
            manager.setWalletUser(userId = OTHER_USER_ID)
            manager.setWalletUser()
            fetchFuture
        }

        // Act
        manager.setWalletUser()

        // Assert
        assertThat(manager.hasFetchedVariants(USER_ID)).isTrue()
        verify(exactly = 1) { client.fetch(walletUser) }
        verify(exactly = 0) { client.fetch(experimentUser(OTHER_USER_ID)) }
    }

    @Test
    fun `GIVEN the launch fetch in flight WHEN a user is set THEN the user's fetch waits for it`() {
        // Arrange
        val pool = Executors.newFixedThreadPool(2)
        val launchFetch: Future<ExperimentClient> = mockk()
        val launchFetchStarted = CountDownLatch(1)
        val userFetchStarted = CountDownLatch(1)
        val isUserFetchedMeanwhile = CompletableFuture<Boolean>()
        every { client.fetch(null) } returns launchFetch
        every { launchFetch.get() } answers {
            launchFetchStarted.countDown()
            isUserFetchedMeanwhile.complete(userFetchStarted.await(OVERLAP_WAIT_MILLIS, TimeUnit.MILLISECONDS))
            client
        }
        every { client.fetch(walletUser) } answers {
            userFetchStarted.countDown()
            fetchFuture
        }
        val manager = createManager(scope = TestAppCoroutineScope(pool.asCoroutineDispatcher()))
        manager.init()
        launchFetchStarted.await(START_WAIT_SECONDS, TimeUnit.SECONDS)

        // Act
        manager.setWalletUser()
        val actual = isUserFetchedMeanwhile.get(START_WAIT_SECONDS, TimeUnit.SECONDS)
        pool.shutdown()
        pool.awaitTermination(START_WAIT_SECONDS, TimeUnit.SECONDS)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN a fetch queued behind the launch fetch WHEN another user is set THEN only the latest user is fetched`() =
        runTest {
            // Arrange
            val manager = createManager(scope = TestAppCoroutineScope(backgroundScope.coroutineContext))
            manager.init()
            manager.setWalletUser()

            // Act
            manager.setWalletUser(userId = OTHER_USER_ID)
            runCurrent()

            // Assert
            verify(exactly = 0) { client.fetch(walletUser) }
            verify(exactly = 1) { client.fetch(experimentUser(OTHER_USER_ID)) }
        }

    private fun AmplitudeABTestsManager.setWalletUser(userId: String = USER_ID) {
        setUserProperties(userId = userId, batch = BATCH, productType = PRODUCT_TYPE, firmware = FIRMWARE)
    }

    private fun experimentUser(userId: String) = ExperimentUser.builder()
        .userId(userId)
        .userProperties(
            mapOf(
                AnalyticsParam.BATCH to BATCH,
                AnalyticsParam.PRODUCT_TYPE to PRODUCT_TYPE,
                AnalyticsParam.FIRMWARE to FIRMWARE,
            ),
        )
        .build()

    private fun createManager(scope: AppCoroutineScope = TestAppCoroutineScope()) = AmplitudeABTestsManager(
        application = application,
        apiKey = API_KEY,
        scope = scope,
        deviceVariants = deviceVariants,
        walletsVariants = walletsVariants,
    )

    private companion object {
        const val API_KEY = "api_key"
        const val USER_ID = "user_id"
        const val OTHER_USER_ID = "other_user_id"
        const val OVERLAP_WAIT_MILLIS = 200L
        const val START_WAIT_SECONDS = 5L
        const val BATCH = "AC03"
        const val PRODUCT_TYPE = "Wallet"
        const val FIRMWARE = "4.52r"
        const val FLAG_KEY = "flag_key"
        const val ENABLED_VALUE = "treatment"
        const val DEFAULT_VALUE = "control"
        const val KEY = "twi_1898_nps_survey"
        const val PAYLOAD = """{"survey_id":283996}"""
    }
}