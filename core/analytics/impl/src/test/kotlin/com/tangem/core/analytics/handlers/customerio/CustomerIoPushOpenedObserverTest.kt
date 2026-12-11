package com.tangem.core.analytics.handlers.customerio

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.core.app.OnNewIntentProvider
import androidx.core.util.Consumer
import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import io.customer.sdk.CustomerIO
import io.customer.sdk.events.Metric
import io.customer.sdk.events.TrackMetric
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CustomerIoPushOpenedObserverTest {

    private val customerIo: CustomerIO = mockk(relaxUnitFun = true)
    private val activity: Activity = mockk(relaxUnitFun = true, moreInterfaces = arrayOf(OnNewIntentProvider::class))
    private val newIntentProvider = activity as OnNewIntentProvider
    private val newIntentListener = slot<Consumer<Intent>>()

    private val observer = CustomerIoPushOpenedObserver()

    @BeforeAll
    fun mockCustomerIo() {
        mockkObject(CustomerIO.Companion)
    }

    @AfterAll
    fun unmockCustomerIo() {
        unmockkObject(CustomerIO.Companion)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(customerIo, activity)
        newIntentListener.clear()
        every { CustomerIO.instance() } returns customerIo
        every { activity.intent } returns null
        every { newIntentProvider.addOnNewIntentListener(capture(newIntentListener)) } returns Unit
    }

    @Test
    fun `GIVEN new intent from CIO push WHEN received THEN opened is tracked once`() {
        // Arrange
        observer.onActivityCreated(activity, null)
        val intent = createIntent(
            extras = mapOf(
                "CIO-Delivery-ID" to "delivery-id",
                "CIO-Delivery-Token" to "delivery-token",
                "link" to "tangem://markets",
            ),
        )

        // Act
        newIntentListener.captured.accept(intent)

        // Assert
        val expected = TrackMetric.Push(
            metric = Metric.Opened,
            deliveryId = "delivery-id",
            deviceToken = "delivery-token",
        )
        verify(exactly = 1) { customerIo.trackMetric(expected) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN new intent without CIO delivery WHEN received THEN nothing is tracked`(model: NotTrackedModel) {
        // Arrange
        observer.onActivityCreated(activity, null)

        // Act
        newIntentListener.captured.accept(createIntent(model.extras))

        // Assert
        verify(exactly = 0) { customerIo.trackMetric(any()) }
    }

    @Test
    fun `GIVEN restored activity WHEN new intent from CIO push received THEN opened is tracked once`() {
        // Arrange
        observer.onActivityCreated(activity, mockk())
        val intent = createIntent(
            extras = mapOf("CIO-Delivery-ID" to "delivery-id", "CIO-Delivery-Token" to "delivery-token"),
        )

        // Act
        newIntentListener.captured.accept(intent)

        // Assert
        val expected = TrackMetric.Push(
            metric = Metric.Opened,
            deliveryId = "delivery-id",
            deviceToken = "delivery-token",
        )
        verify(exactly = 1) { customerIo.trackMetric(expected) }
    }

    @Test
    fun `GIVEN activity created from CIO push WHEN created THEN opened is left to SDK`() {
        // Arrange
        val intent = createIntent(
            extras = mapOf("CIO-Delivery-ID" to "delivery-id", "CIO-Delivery-Token" to "delivery-token"),
        )
        every { activity.intent } returns intent

        // Act
        observer.onActivityCreated(activity, null)

        // Assert
        verify(exactly = 0) { customerIo.trackMetric(any()) }
    }

    @ParameterizedTest
    @MethodSource("provideCreationModels")
    fun `GIVEN CIO push launch intent WHEN activity created THEN delivery keys are removed only on repeated launch`(
        model: CreationModel,
    ) {
        // Arrange
        val intent = createIntent(
            extras = mapOf("CIO-Delivery-ID" to "delivery-id", "CIO-Delivery-Token" to "delivery-token"),
            flags = model.flags,
        )
        every { activity.intent } returns intent

        // Act
        observer.onActivityCreated(activity, model.savedInstanceState)

        // Assert
        verify(exactly = model.expectedKeyRemovals) { intent.removeExtra("CIO-Delivery-ID") }
        verify(exactly = model.expectedKeyRemovals) { intent.removeExtra("CIO-Delivery-Token") }
    }

    @Test
    fun `GIVEN activity without new intents WHEN created THEN nothing is tracked`() {
        // Arrange
        val plainActivity: Activity = mockk { every { intent } returns null }

        // Act
        observer.onActivityCreated(plainActivity, null)

        // Assert
        verify(exactly = 0) { customerIo.trackMetric(any()) }
    }

    @Test
    fun `GIVEN SDK not initialized WHEN new intent from CIO push received THEN it does not throw`() {
        // Arrange
        every { CustomerIO.instance() } throws IllegalStateException("CustomerIO is not initialized")
        observer.onActivityCreated(activity, null)
        val intent = createIntent(
            extras = mapOf("CIO-Delivery-ID" to "delivery-id", "CIO-Delivery-Token" to "delivery-token"),
        )

        // Act
        val actual = runCatching { newIntentListener.captured.accept(intent) }.exceptionOrNull()

        // Assert
        assertThat(actual).isNull()
    }

    private fun createIntent(extras: Map<String, String>?, flags: Int = PUSH_INTENT_FLAGS): Intent {
        val intent = mockk<Intent>()
        every { intent.getStringExtra(any()) } answers { extras?.get(firstArg<String>()) }
        every { intent.flags } returns flags
        every { intent.removeExtra("CIO-Delivery-ID") } returns Unit
        every { intent.removeExtra("CIO-Delivery-Token") } returns Unit

        return intent
    }

    private fun provideTestModels() = listOf(
        NotTrackedModel(extras = null),
        NotTrackedModel(extras = mapOf("CIO-Delivery-Token" to "delivery-token")),
        NotTrackedModel(extras = mapOf("CIO-Delivery-ID" to "delivery-id")),
        NotTrackedModel(
            extras = mapOf(
                "type" to "income_transaction",
                "network_id" to "ethereum",
                "token_id" to "ethereum",
                "user_wallet_id" to "wallet-id",
            ),
        ),
    )

    private fun provideCreationModels() = listOf(
        CreationModel(savedInstanceState = null, flags = PUSH_INTENT_FLAGS, expectedKeyRemovals = 0),
        CreationModel(savedInstanceState = mockk(), flags = PUSH_INTENT_FLAGS, expectedKeyRemovals = 1),
        CreationModel(
            savedInstanceState = null,
            flags = PUSH_INTENT_FLAGS or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY,
            expectedKeyRemovals = 1,
        ),
    )

    data class NotTrackedModel(val extras: Map<String, String>?)

    data class CreationModel(val savedInstanceState: Bundle?, val flags: Int, val expectedKeyRemovals: Int)

    private companion object {
        const val PUSH_INTENT_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
}