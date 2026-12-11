package com.tangem.feature.qrscanning.presentation.transformers

import com.tangem.core.res.R
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.qrscanning.models.QrResultSource
import com.tangem.domain.qrscanning.models.SourceType
import com.tangem.feature.qrscanning.model.QrScanningClickIntents
import com.tangem.feature.qrscanning.presentation.PasteAction
import com.tangem.feature.qrscanning.presentation.QrScanningState
import com.tangem.feature.qrscanning.presentation.TopBarConfig
import com.tangem.core.ui.R as CoreUiR

internal class InitializeQrScanningStateTransformer(
    private val clickIntents: QrScanningClickIntents,
    private val clipboardManager: ClipboardManager,
    private val source: SourceType,
    private val network: String?,
) : QrScanningTransformer {

    override fun transform(prevState: QrScanningState): QrScanningState {
        val message = when (source) {
            SourceType.SEND -> network?.let { resourceReference(R.string.send_qrcode_scan_info, wrappedList(it)) }
            SourceType.WALLET_CONNECT -> resourceReference(R.string.wc_qr_scan_hint)
            SourceType.MAIN_SCREEN -> resourceReference(R.string.main_qr_scan_hint)
            SourceType.ADDRESS_BOOK -> resourceReference(R.string.main_qr_scan_hint)
        }

        return QrScanningState(
            topBarConfig = constructTopBarConfig(),
            message = message,
            onBackClick = clickIntents::onBackClick,
            onQrScanned = { qrCode -> clickIntents.onQrScanned(qrCode, QrResultSource.CAMERA) },
            onGalleryClick = clickIntents::onGalleryClicked,
            pasteAction = constructPasteAction(),
        )
    }

    private fun constructTopBarConfig(): TopBarConfig {
        return when (source) {
            SourceType.SEND -> TopBarConfig(
                title = resourceReference(R.string.common_send),
                startIcon = CoreUiR.drawable.ic_back_24,
            )
            SourceType.WALLET_CONNECT -> TopBarConfig(
                title = resourceReference(R.string.wc_new_connection),
                startIcon = CoreUiR.drawable.ic_close_24,
            )
            SourceType.MAIN_SCREEN -> TopBarConfig(
                title = null,
                startIcon = CoreUiR.drawable.ic_close_24,
            )
            SourceType.ADDRESS_BOOK -> TopBarConfig(
                title = null,
                startIcon = CoreUiR.drawable.ic_back_24,
            )
        }
    }

    private fun constructPasteAction(): PasteAction {
        val uri = clipboardManager.getText()
        return if (uri != null) {
            PasteAction.Perform { clickIntents.onQrScanned(uri, QrResultSource.CLIPBOARD) }
        } else {
            PasteAction.None
        }
    }
}