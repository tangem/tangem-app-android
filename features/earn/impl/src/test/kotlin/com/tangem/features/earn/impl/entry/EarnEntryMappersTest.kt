package com.tangem.features.earn.impl.entry

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.EarnEntry
import com.tangem.features.earn.api.EarnEntrySource
import com.tangem.features.earn.api.EarnEntryStart
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class EarnEntryMappersTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToEarnEntrySource {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN route source WHEN toEarnEntrySource THEN api source matches`(model: SourceModel) {
            // Act
            val actual = model.source.toEarnEntrySource()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SourceModel(EarnEntry.Source.TokenPage, EarnEntrySource.TokenPage),
            SourceModel(EarnEntry.Source.Markets, EarnEntrySource.Markets),
            SourceModel(EarnEntry.Source.Deeplink, EarnEntrySource.Deeplink),
            SourceModel(EarnEntry.Source.EarnBanner, EarnEntrySource.EarnBanner),
            SourceModel(EarnEntry.Source.YieldSheet, EarnEntrySource.YieldSheet),
            SourceModel(EarnEntry.Source.ForYou, EarnEntrySource.ForYou),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToEarnEntryStart {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN route start WHEN toEarnEntryStart THEN api start matches`(model: StartModel) {
            // Act
            val actual = model.start.toEarnEntryStart()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StartModel(EarnEntry.Start.Auto, EarnEntryStart.Auto),
            StartModel(EarnEntry.Start.Picker(preselected = null), EarnEntryStart.Picker(preselected = null)),
            StartModel(
                start = EarnEntry.Start.Picker(preselected = LENDING),
                expected = EarnEntryStart.Picker(preselected = LENDING),
            ),
            StartModel(
                start = EarnEntry.Start.Info(productId = LENDING),
                expected = EarnEntryStart.Info(productId = LENDING),
            ),
        )
    }

    internal data class SourceModel(val source: EarnEntry.Source, val expected: EarnEntrySource) {
        override fun toString(): String = source.toString()
    }

    internal data class StartModel(val start: EarnEntry.Start, val expected: EarnEntryStart) {
        override fun toString(): String = start.toString()
    }

    private companion object {
        val LENDING = EarnProductId("lending")
    }
}