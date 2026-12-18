package com.tangem.features.earn.impl.entry

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.EarnFeatureEntry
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
            SourceModel(EarnFeatureEntry.Source.TokenPage, EarnEntrySource.TokenPage),
            SourceModel(EarnFeatureEntry.Source.Markets, EarnEntrySource.Markets),
            SourceModel(EarnFeatureEntry.Source.Deeplink, EarnEntrySource.Deeplink),
            SourceModel(EarnFeatureEntry.Source.EarnBanner, EarnEntrySource.EarnBanner),
            SourceModel(EarnFeatureEntry.Source.YieldSheet, EarnEntrySource.YieldSheet),
            SourceModel(EarnFeatureEntry.Source.ForYou, EarnEntrySource.ForYou),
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
            StartModel(EarnFeatureEntry.Start.Auto, EarnEntryStart.Auto),
            StartModel(EarnFeatureEntry.Start.Picker(preselected = null), EarnEntryStart.Picker(preselected = null)),
            StartModel(
                start = EarnFeatureEntry.Start.Picker(preselected = LENDING),
                expected = EarnEntryStart.Picker(preselected = LENDING),
            ),
            StartModel(
                start = EarnFeatureEntry.Start.Info(productId = LENDING),
                expected = EarnEntryStart.Info(productId = LENDING),
            ),
            StartModel(
                start = EarnFeatureEntry.Start.Product(productId = LENDING),
                expected = EarnEntryStart.Product(productId = LENDING),
            ),
            StartModel(
                start = EarnFeatureEntry.Start.FinishedTx(transactionId = "tx-1"),
                expected = EarnEntryStart.FinishedTx(transactionId = "tx-1"),
            ),
            StartModel(
                start = EarnFeatureEntry.Start.Flow(productId = LENDING, actionId = "unwrap"),
                expected = EarnEntryStart.Flow(productId = LENDING, actionId = "unwrap"),
            ),
        )
    }

    internal data class SourceModel(val source: EarnFeatureEntry.Source, val expected: EarnEntrySource) {
        override fun toString(): String = source.toString()
    }

    internal data class StartModel(val start: EarnFeatureEntry.Start, val expected: EarnEntryStart) {
        override fun toString(): String = start.toString()
    }

    private companion object {
        val LENDING = EarnProductId("lending")
    }
}