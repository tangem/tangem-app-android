package com.tangem.domain.models.earn

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EarnProductIdTest {

    private val json = Json

    @Test
    fun `GIVEN product id WHEN encode THEN it is written as a plain json string`() {
        // Arrange
        val productId = EarnProductId("lending")

        // Act
        val actual = json.encodeToString(EarnProductId.serializer(), productId)

        // Assert
        assertThat(actual).isEqualTo("\"lending\"")
    }

    @Test
    fun `GIVEN json string WHEN decode THEN product id is restored`() {
        // Act
        val actual = json.decodeFromString(EarnProductId.serializer(), "\"vault\"")

        // Assert
        assertThat(actual).isEqualTo(EarnProductId("vault"))
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN product id WHEN read key and variant THEN parts around the first separator`(model: PartsModel) {
        // Act
        val actual = EarnProductId(model.value).let { it.productKey to it.variant }

        // Assert
        assertThat(actual).isEqualTo(model.expectedKey to model.expectedVariant)
    }

    @Test
    fun `GIVEN key and variant WHEN offer THEN joined with the separator`() {
        // Act
        val actual = EarnProductId.offer(productKey = "multi", variant = "first")

        // Assert
        assertThat(actual).isEqualTo(EarnProductId("multi:first"))
    }

    private fun provideTestModels() = listOf(
        PartsModel(value = "lending", expectedKey = "lending", expectedVariant = null),
        PartsModel(value = "multi:first", expectedKey = "multi", expectedVariant = "first"),
        PartsModel(value = "multi:a:b", expectedKey = "multi", expectedVariant = "a:b"),
        PartsModel(value = "multi:", expectedKey = "multi", expectedVariant = null),
    )

    data class PartsModel(val value: String, val expectedKey: String, val expectedVariant: String?)
}