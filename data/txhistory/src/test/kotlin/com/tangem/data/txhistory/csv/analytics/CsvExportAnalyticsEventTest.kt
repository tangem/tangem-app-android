package com.tangem.data.txhistory.csv.analytics

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

internal class CsvExportAnalyticsEventTest {

    @Nested
    inner class ButtonUploadTransactionHistory {

        @Test
        fun `GIVEN networks count WHEN event created THEN id and params follow the spec`() {
            // Act
            val actual = CsvExportAnalyticsEvent.ButtonUploadTransactionHistory(networksCount = 5)

            // Assert
            assertThat(actual.id).isEqualTo("[Settings / Wallet Settings] Button - Upload Transaction History")
            assertThat(actual.params).isEqualTo(mapOf("Networks Count" to "5"))
        }
    }

    @Nested
    inner class ButtonExportAgain {

        @Test
        fun `GIVEN networks count WHEN event created THEN id and params follow the spec`() {
            // Act
            val actual = CsvExportAnalyticsEvent.ButtonExportAgain(networksCount = 0)

            // Assert
            assertThat(actual.id).isEqualTo("[Settings / Wallet Settings] Button - Export Again")
            assertThat(actual.params).isEqualTo(mapOf("Networks Count" to "0"))
        }
    }

    @Nested
    inner class ExportFinished {

        @Test
        fun `GIVEN nothing failed WHEN event created THEN it is a success with no failed networks and providers`() {
            // Act
            val actual = CsvExportAnalyticsEvent.ExportFinished(
                source = CsvExportAnalyticsEvent.Source.Upload,
                networksCount = 3,
                failedNetworks = emptyList(),
                failedProviders = emptyList(),
                durationSeconds = 42,
            )

            // Assert
            assertThat(actual.id).isEqualTo("[Transaction History] Export Finished")
            assertThat(actual.params).isEqualTo(
                mapOf(
                    "Source" to "Upload",
                    "Result" to "Success",
                    "Networks Count" to "3",
                    "Duration" to "42",
                ),
            )
        }

        @Test
        fun `GIVEN some networks failed WHEN event created THEN it is partial and names networks and providers`() {
            // Act
            val actual = CsvExportAnalyticsEvent.ExportFinished(
                source = CsvExportAnalyticsEvent.Source.ExportAgain,
                networksCount = 4,
                failedNetworks = listOf("ethereum", "tron"),
                failedProviders = listOf("Etherscan", "BlockBook"),
                durationSeconds = 7,
            )

            // Assert
            assertThat(actual.params).isEqualTo(
                mapOf(
                    "Source" to "Export Again",
                    "Result" to "Partial",
                    "Networks Count" to "4",
                    "Failed Networks" to "ethereum,tron",
                    "Failed Providers" to "Etherscan,BlockBook",
                    "Duration" to "7",
                ),
            )
        }
    }

    @Nested
    inner class ExportFailed {

        @Test
        fun `GIVEN source and duration WHEN event created THEN id and params follow the spec`() {
            // Act
            val actual = CsvExportAnalyticsEvent.ExportFailed(
                source = CsvExportAnalyticsEvent.Source.ExportAgain,
                durationSeconds = 15,
            )

            // Assert
            assertThat(actual.id).isEqualTo("[Transaction History] Export Failed")
            assertThat(actual.params).isEqualTo(mapOf("Source" to "Export Again", "Duration" to "15"))
        }
    }
}