package com.tangem.core.abtests.manager.impl

import com.amplitude.analytics.connector.Identity
import com.amplitude.analytics.connector.IdentityStore
import com.google.common.truth.Truth.assertThat
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class AmplitudeDeviceIdSourceTest {

    private val identityStore: IdentityStore = mockk()
    private val listener = slot<(Identity) -> Unit>()

    private val source = AmplitudeDeviceIdSource(identityStore)

    @BeforeEach
    fun resetMocks() {
        clearMocks(identityStore)
        listener.clear()
        every { identityStore.addIdentityListener(capture(listener)) } just Runs
        every { identityStore.removeIdentityListener(any()) } just Runs
    }

    @Test
    fun `GIVEN the identity has a device id WHEN await THEN returns it`() = runTest {
        // Arrange
        every { identityStore.getIdentity() } returns Identity(deviceId = DEVICE_ID)

        // Act
        val actual = source.await()

        // Assert
        assertThat(actual).isEqualTo(DEVICE_ID)
    }

    @Test
    fun `GIVEN the device id is set later WHEN await THEN returns it`() = runTest {
        // Arrange
        every { identityStore.getIdentity() } returns Identity()
        val deferred = async { source.await() }
        runCurrent()

        // Act
        listener.captured(Identity(deviceId = DEVICE_ID))

        // Assert
        assertThat(deferred.await()).isEqualTo(DEVICE_ID)
    }

    @Test
    fun `GIVEN the device id is never set WHEN await THEN returns null`() = runTest {
        // Arrange
        every { identityStore.getIdentity() } returns Identity()

        // Act
        val actual = source.await()

        // Assert
        assertThat(actual).isNull()
    }

    private companion object {
        const val DEVICE_ID = "device_id"
    }
}