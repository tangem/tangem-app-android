package com.tangem.feature.walletsettings.utils

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.CsvHistoryLoadState
import com.tangem.feature.walletsettings.entity.WalletSettingsItemUM.ExportHistory.State
import org.junit.jupiter.api.Test
import java.io.File

internal class ExportHistoryItemBuilderTest {

    private val builder = ExportHistoryItemBuilder()

    private val wallet = UserWalletId("0102030405060708")
    private val otherWallet = UserWalletId("0807060504030201")
    private val report = File("/files/csv_history_reports/Main wallet_2026-11-27_14-30-05.csv")

    private var exportClicks = 0
    private var exportAgainClicks = 0
    private val sharedFiles = mutableListOf<File>()
    private val onExportClick: () -> Unit = { exportClicks++ }
    private val onExportAgainClick: () -> Unit = { exportAgainClicks++ }

    @Test
    fun `GIVEN nothing started WHEN build THEN the export is available`() {
        // Act
        val actual = build(CsvHistoryLoadState.NotStarted)

        // Assert
        assertThat(actual).isEqualTo(
            State.Available(
                title = resourceReference(R.string.wallet_settings_export_history_title),
                description = resourceReference(R.string.wallet_settings_export_history_description),
                onClick = onExportClick,
            ),
        )
    }

    @Test
    fun `GIVEN this wallet is loading WHEN build THEN the export is in progress`() {
        // Act
        val actual = build(CsvHistoryLoadState.InProgress(wallet))

        // Assert
        assertThat(actual).isEqualTo(
            State.InProgress(
                title = resourceReference(R.string.wallet_settings_export_history_in_progress_title),
                description = resourceReference(R.string.wallet_settings_export_history_in_progress_description),
            ),
        )
    }

    @Test
    fun `GIVEN another wallet is loading WHEN build THEN the export is unavailable`() {
        // Act
        val actual = build(CsvHistoryLoadState.InProgress(otherWallet))

        // Assert
        assertThat(actual).isEqualTo(
            State.Unavailable(
                title = resourceReference(R.string.wallet_settings_export_history_title),
                description = resourceReference(R.string.wallet_settings_export_history_unavailable_description),
            ),
        )
    }

    @Test
    fun `GIVEN a report of this wallet WHEN build THEN the file is shown with its date`() {
        // Act
        val actual = build(CsvHistoryLoadState.Completed(wallet, report, COMPLETED_AT_MILLIS))

        // Assert
        assertThat(actual).isInstanceOf(State.Exported::class.java)
        actual as State.Exported
        assertThat(actual.fileName).isEqualTo("Main wallet_2026-11-27_14-30-05.csv")
        assertThat(actual.label).isEqualTo(resourceReference(R.string.wallet_settings_export_history_file_label))
        assertThat(actual.description).isEqualTo(
            resourceReference(
                id = R.string.wallet_settings_export_history_exported_on,
                formatArgs = wrappedList("date of $COMPLETED_AT_MILLIS"),
            ),
        )
        assertThat(actual.exportAgain)
            .isEqualTo(resourceReference(R.string.wallet_settings_export_history_export_again))
    }

    @Test
    fun `GIVEN an exported file WHEN share is clicked THEN the report file is shared`() {
        // Arrange
        val actual = build(CsvHistoryLoadState.Completed(wallet, report, COMPLETED_AT_MILLIS)) as State.Exported

        // Act
        actual.onShareClick()

        // Assert
        assertThat(sharedFiles).containsExactly(report)
    }

    @Test
    fun `GIVEN an exported file WHEN export again is clicked THEN the export again action runs`() {
        // Arrange
        val actual = build(CsvHistoryLoadState.Completed(wallet, report, COMPLETED_AT_MILLIS)) as State.Exported

        // Act
        actual.onExportAgainClick()

        // Assert
        assertThat(exportAgainClicks).isEqualTo(1)
        assertThat(exportClicks).isEqualTo(0)
    }

    @Test
    fun `GIVEN a report of another wallet WHEN build THEN the export is available`() {
        // Act
        val actual = build(CsvHistoryLoadState.Completed(otherWallet, report, COMPLETED_AT_MILLIS))

        // Assert
        assertThat(actual).isInstanceOf(State.Available::class.java)
    }

    @Test
    fun `GIVEN the loading of this wallet failed WHEN build THEN the export failed`() {
        // Act
        val actual = build(CsvHistoryLoadState.Failed(wallet))

        // Assert
        assertThat(actual).isEqualTo(
            State.Failed(
                title = resourceReference(R.string.wallet_settings_export_history_failed_title),
                subtitle = resourceReference(R.string.wallet_settings_export_history_failed_subtitle),
                description = resourceReference(R.string.wallet_settings_export_history_description),
                onRetryClick = onExportAgainClick,
            ),
        )
    }

    @Test
    fun `GIVEN the loading of another wallet failed WHEN build THEN the export is available`() {
        // Act
        val actual = build(CsvHistoryLoadState.Failed(otherWallet))

        // Assert
        assertThat(actual).isInstanceOf(State.Available::class.java)
    }

    @Test
    fun `GIVEN the loading of this wallet failed WHEN retry is clicked THEN the export again action runs`() {
        // Arrange
        val actual = build(CsvHistoryLoadState.Failed(wallet)) as State.Failed

        // Act
        actual.onRetryClick()

        // Assert
        assertThat(exportAgainClicks).isEqualTo(1)
        assertThat(exportClicks).isEqualTo(0)
    }

    private fun build(loadState: CsvHistoryLoadState): State {
        return builder.build(
            userWalletId = wallet,
            loadState = loadState,
            onExportClick = onExportClick,
            onExportAgainClick = onExportAgainClick,
            onShareClick = { file -> sharedFiles.add(file) },
            formatDate = { millis -> "date of $millis" },
        ).state
    }

    private companion object {
        const val COMPLETED_AT_MILLIS = 1_790_025_057_000L
    }
}