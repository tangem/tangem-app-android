package com.tangem.data.tokens.store

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.datastore.readStoredJson
import com.tangem.test.core.datastore.writeStoredJson
import org.junit.jupiter.api.Test

/**
 * Guards the stored format of the viewed token receive warnings: files written by the Moshi serializer before the store
 * moved to kotlinx must read back unchanged, and new writes keep that format.
 */
internal class TokenReceiveWarningStoredFormatTest {

    @Test
    fun `GIVEN stored format WHEN read from DataStore THEN keys are kept`() {
        // Act
        val actual = readStoredJson(json = JSON, defaultValue = emptySet<String>())

        // Assert
        assertThat(actual).containsExactlyElementsIn(KEYS).inOrder()
    }

    @Test
    fun `GIVEN keys WHEN written to DataStore THEN keeps the stored format`() {
        // Act
        val actual = writeStoredJson(value = KEYS, defaultValue = emptySet())

        // Assert
        assertThat(actual).isEqualTo(JSON)
    }

    private companion object {
        val KEYS = setOf("bitcoin", "ethereum#0xtoken")
        const val JSON = """["bitcoin","ethereum#0xtoken"]"""
    }
}