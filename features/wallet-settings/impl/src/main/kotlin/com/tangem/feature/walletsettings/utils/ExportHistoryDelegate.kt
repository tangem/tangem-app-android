package com.tangem.feature.walletsettings.utils

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.share.ShareManager
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.csv.CsvHistoryLoadManager
import com.tangem.domain.wallets.extension.isAccountsSupported
import com.tangem.feature.walletsettings.component.WalletSettingsComponent
import com.tangem.feature.walletsettings.entity.WalletSettingsItemUM
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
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
    private val appScope: AppCoroutineScope,
) {

    private val userWalletId = paramsContainer.require<WalletSettingsComponent.Params>().userWalletId

    private val isFailed = MutableStateFlow(false)

    /** `null` while the export is off or the wallet has no accounts to export */
    fun exportItemFlow(wallet: UserWallet): Flow<WalletSettingsItemUM.ExportHistory?> {
        if (!txHistoryFeatureToggles.isCsvExportEnabled || !wallet.isAccountsSupported) return flowOf(null)

        return combine(csvHistoryLoadManager.state, isFailed) { loadState, failed ->
            itemBuilder.build(
                userWalletId = userWalletId,
                loadState = loadState,
                isFailed = failed,
                onExportClick = ::onExportClick,
                onShareClick = ::onShareClick,
            )
        }
    }

    /** The export outlives the screen: the screen of another wallet shows it as in progress and waits for it */
    private fun onExportClick() {
        isFailed.value = false

        appScope.launch {
            runSuspendCatching { csvHistoryLoadManager.start(userWalletId) }
                .onFailure { error ->
                    TangemLogger.e("Unable to export the transaction history", error)
                    isFailed.value = true
                }
        }
    }

    private fun onShareClick(file: File) {
        shareManager.shareFile(file = file, mimeType = CSV_MIME_TYPE)
    }

    private companion object {
        const val CSV_MIME_TYPE = "text/csv"
    }
}