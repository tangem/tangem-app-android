package com.tangem.tap.routing.utils

import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.FeatureEntry
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class RecoverStackTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN routes with failed screens WHEN recoverStack THEN returns the stack to go to`(model: RecoverStackModel) {
        // Act
        val actual = recoverStack(model.routes, model.failedRoutes, model.lastShownStack)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        RecoverStackModel(
            name = "pushed screen failed",
            routes = listOf(First, Second),
            failedRoutes = setOf(Second),
            lastShownStack = listOf(First),
            expected = listOf(First),
        ),
        RecoverStackModel(
            name = "screen failed under the active one",
            routes = listOf(First, Second),
            failedRoutes = setOf(First),
            lastShownStack = listOf(Third),
            expected = listOf(Second),
        ),
        RecoverStackModel(
            name = "only screen failed",
            routes = listOf(Second),
            failedRoutes = setOf(Second),
            lastShownStack = listOf(First),
            expected = listOf(First),
        ),
        RecoverStackModel(
            name = "every screen failed",
            routes = listOf(Second, Third),
            failedRoutes = setOf(Second, Third),
            lastShownStack = listOf(First),
            expected = listOf(First),
        ),
        RecoverStackModel(
            name = "last shown stack failed again",
            routes = listOf(First),
            failedRoutes = setOf(First),
            lastShownStack = listOf(First),
            expected = null,
        ),
    )

    data class RecoverStackModel(
        val name: String,
        val routes: List<FeatureEntry>,
        val failedRoutes: Set<FeatureEntry>,
        val lastShownStack: List<FeatureEntry>,
        val expected: List<FeatureEntry>?,
    ) {
        override fun toString(): String = name
    }

    private data object First : FeatureEntry

    private data object Second : FeatureEntry

    private data object Third : FeatureEntry
}