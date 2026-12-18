package com.tangem.data.txhistory.csv.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.txhistory.models.CsvExportSource
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.Runs
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

internal class CsvExportAnalyticsSenderTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk()
    private val sender = CsvExportAnalyticsSender(analyticsEventHandler)

    @BeforeEach
    fun setUp() {
        clearMocks(analyticsEventHandler)
        every { analyticsEventHandler.send(any()) } just Runs
    }

    @Nested
    inner class SendButtonTapped {

        @Test
        fun `GIVEN upload source WHEN sendButtonTapped THEN the upload button event is sent`() {
            // Act
            sender.sendButtonTapped(source = CsvExportSource.Upload, networksCount = 2)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(CsvExportAnalyticsEvent.ButtonUploadTransactionHistory(networksCount = 2))
            }
        }

        @Test
        fun `GIVEN export again source WHEN sendButtonTapped THEN the export again button event is sent`() {
            // Act
            sender.sendButtonTapped(source = CsvExportSource.ExportAgain, networksCount = 2)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(CsvExportAnalyticsEvent.ButtonExportAgain(networksCount = 2))
            }
        }
    }

    @Test
    fun `GIVEN failed networks WHEN sendFinished THEN the finished event of that source is sent`() {
        // Act
        sender.sendFinished(
            source = CsvExportSource.ExportAgain,
            networksCount = 3,
            failedNetworks = listOf("ethereum"),
            failedProviders = listOf("Etherscan"),
            durationSeconds = 9,
        )

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                CsvExportAnalyticsEvent.ExportFinished(
                    source = CsvExportAnalyticsEvent.Source.ExportAgain,
                    networksCount = 3,
                    failedNetworks = listOf("ethereum"),
                    failedProviders = listOf("Etherscan"),
                    durationSeconds = 9,
                ),
            )
        }
    }

    @Test
    fun `GIVEN upload source WHEN sendFailed THEN the failed event of that source is sent`() {
        // Act
        sender.sendFailed(source = CsvExportSource.Upload, durationSeconds = 4)

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                CsvExportAnalyticsEvent.ExportFailed(source = CsvExportAnalyticsEvent.Source.Upload, durationSeconds = 4),
            )
        }
    }
}