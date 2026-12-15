package com.tangem.feature.walletsettings.utils

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.share.ShareManager
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.csv.CsvHistoryLoadManager
import com.tangem.domain.txhistory.models.CsvExportSource
import com.tangem.domain.wallets.extension.isAccountsSupported
import com.tangem.feature.walletsettings.analytics.ExportHistoryAnalyticsEvent
import com.tangem.feature.walletsettings.component.WalletSettingsComponent
import com.tangem.feature.walletsettings.entity.WalletSettingsItemUM
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject

/**
 * The history export block of the wallet: what it shows for the state of the loading, which is one for the whole app,
 * and what its buttons do.
 */
@ModelScoped
internal class ExportHistoryDelegate @Inject constructor(
    paramsContainer: ParamsContainer,
    private val csvHistoryLoadManager: CsvHistoryLoadManager,
    private val txHistoryFeatureToggles: TxHistoryFeatureToggles,
    private val itemBuilder: ExportHistoryItemBuilder,
    private val shareManager: ShareManager,
    private val analyticsEventHandler: AnalyticsEventHandler,
) {

    private val userWalletId = paramsContainer.require<WalletSettingsComponent.Params>().userWalletId

    /** `null` while the export is off or the wallet has no accounts to export */
    fun exportItemFlow(wallet: UserWallet): Flow<WalletSettingsItemUM.ExportHistory?> {
        if (!txHistoryFeatureToggles.isCsvExportEnabled || !wallet.isAccountsSupported) return flowOf(null)

        return csvHistoryLoadManager.state.map { loadState ->
            itemBuilder.build(
                userWalletId = userWalletId,
                loadState = loadState,
                onExportClick = { startExport(CsvExportSource.Upload) },
                onExportAgainClick = { startExport(CsvExportSource.ExportAgain) },
                onShareClick = ::onShareClick,
            )
        }
    }

    /** The export outlives the screen: the screen of another wallet shows it as in progress and waits for it */
    private fun startExport(source: CsvExportSource) {
        csvHistoryLoadManager.start(userWalletId, source)
    }

    private fun onShareClick(file: File) {
        analyticsEventHandler.send(ExportHistoryAnalyticsEvent.ButtonShare)
        shareManager.shareFile(file = file, mimeType = CSV_MIME_TYPE)
    }

    private companion object {
        const val CSV_MIME_TYPE = "text/csv"
    }
}