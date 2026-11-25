package com.tangem.core.local.connection

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.getEmittedValues
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class NetworkConnectionFlowExtTest {

    private val isOnline = MutableStateFlow(true)
    private val upstream = MutableStateFlow(VALUE)
    private val networkConnectionManager: NetworkConnectionManager = mockk {
        every { isOnline } returns this@NetworkConnectionFlowExtTest.isOnline
    }

    private val marked = upstream.mapOnConnectionLost(networkConnectionManager) { value -> "$value$MARK" }

    @BeforeEach
    fun resetState() {
        isOnline.value = true
        upstream.value = VALUE
    }

    @Test
    fun `GIVEN network is online WHEN collect THEN emits upstream value as is`() = runTest {
        // Act
        val emitted = getEmittedValues(marked)
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(VALUE)
    }

    @Test
    fun `GIVEN network is offline WHEN collect THEN emits only the marked value`() = runTest {
        // Arrange
        isOnline.value = false

        // Act
        val emitted = getEmittedValues(marked)
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly("$VALUE$MARK")
    }

    @Test
    fun `GIVEN network is lost and restored WHEN upstream emits nothing new THEN marked value is kept`() = runTest {
        // Act
        val emitted = getEmittedValues(marked)
        isOnline.value = false
        runCurrent()
        isOnline.value = true
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(VALUE, "$VALUE$MARK").inOrder()
    }

    @Test
    fun `GIVEN network is lost and restored WHEN upstream emits a new value THEN emits it as is`() = runTest {
        // Act
        val emitted = getEmittedValues(marked)
        isOnline.value = false
        runCurrent()
        isOnline.value = true
        runCurrent()
        upstream.value = NEW_VALUE
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(VALUE, "$VALUE$MARK", NEW_VALUE).inOrder()
    }

    @Test
    fun `GIVEN network is lost WHEN upstream emits a new value THEN emits it marked`() = runTest {
        // Act
        val emitted = getEmittedValues(marked)
        isOnline.value = false
        runCurrent()
        upstream.value = NEW_VALUE
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(VALUE, "$VALUE$MARK", "$NEW_VALUE$MARK").inOrder()
    }

    private companion object {
        const val VALUE = "value"
        const val NEW_VALUE = "new_value"
        const val MARK = "_marked"
    }
}