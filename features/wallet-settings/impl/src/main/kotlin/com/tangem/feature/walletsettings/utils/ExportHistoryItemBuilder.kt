package com.tangem.feature.walletsettings.utils

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.formatAsDateTime
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.CsvHistoryLoadState
import com.tangem.feature.walletsettings.entity.WalletSettingsItemUM
import com.tangem.feature.walletsettings.impl.R
import java.io.File
import javax.inject.Inject

/**
 * Builds the history export block of one wallet from the state of the loading, which is one for the whole app:
 * the loading of another wallet makes the export unavailable, and a report of another wallet is not shown.
 */
@ModelScoped
internal class ExportHistoryItemBuilder @Inject constructor() {

    /**
     * @param isFailed the last start for this wallet failed; it comes before the state of the loading, which stays in
     * progress after a failure

     */
    @Suppress("LongParameterList")
    fun build(
        userWalletId: UserWalletId,
        loadState: CsvHistoryLoadState,
        isFailed: Boolean,
        onExportClick: () -> Unit,
        onShareClick: (File) -> Unit,
        formatDate: (Long) -> String = { it.formatAsDateTime(DateTimeFormatters.dateMMMdYYYY) },
    ): WalletSettingsItemUM.ExportHistory {
        val state = when {
            isFailed -> WalletSettingsItemUM.ExportHistory.State.Failed(
                title = resourceReference(R.string.wallet_settings_export_history_failed_title),
                subtitle = resourceReference(R.string.wallet_settings_export_history_failed_subtitle),
                description = resourceReference(R.string.wallet_settings_export_history_description),
                onRetryClick = onExportClick,
            )
            loadState is CsvHistoryLoadState.InProgress && loadState.userWalletId == userWalletId ->
                WalletSettingsItemUM.ExportHistory.State.InProgress(
                    title = resourceReference(R.string.wallet_settings_export_history_in_progress_title),
                    description = resourceReference(R.string.wallet_settings_export_history_in_progress_description),
                )
            loadState is CsvHistoryLoadState.InProgress -> WalletSettingsItemUM.ExportHistory.State.Unavailable(
                title = resourceReference(R.string.wallet_settings_export_history_title),
                description = resourceReference(R.string.wallet_settings_export_history_unavailable_description),
            )
            loadState is CsvHistoryLoadState.Completed && loadState.userWalletId == userWalletId ->
                WalletSettingsItemUM.ExportHistory.State.Exported(
                    label = resourceReference(R.string.wallet_settings_export_history_file_label),
                    fileName = loadState.file.name,
                    description = resourceReference(
                        id = R.string.wallet_settings_export_history_exported_on,
                        formatArgs = wrappedList(formatDate(loadState.completedAtMillis)),
                    ),
                    exportAgain = resourceReference(R.string.wallet_settings_export_history_export_again),
                    onShareClick = { onShareClick(loadState.file) },
                    onExportAgainClick = onExportClick,
                )
            else -> WalletSettingsItemUM.ExportHistory.State.Available(
                title = resourceReference(R.string.wallet_settings_export_history_title),
                description = resourceReference(R.string.wallet_settings_export_history_description),
                onClick = onExportClick,
            )
        }

        return WalletSettingsItemUM.ExportHistory(id = ID, state = state)
    }

    private companion object {
        const val ID = "export_history"
    }
}