package com.tangem.feature.qrscanning.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.domain.qrscanning.models.SourceType
import com.tangem.feature.qrscanning.QrScanningComponent
import com.tangem.feature.qrscanning.QrScanningFeatureEntry
import javax.inject.Inject

internal class DefaultQrScanningComponentFactory @Inject constructor(
    private val qrScanningComponentFactory: QrScanningComponent.Factory,
) : FeatureComponentFactory<QrScanningFeatureEntry> {

    override fun create(context: AppComponentContext, entry: QrScanningFeatureEntry): ComposableContentComponent {
        val source = when (entry.source) {
            is QrScanningFeatureEntry.Source.Send -> SourceType.SEND
            is QrScanningFeatureEntry.Source.WalletConnect -> SourceType.WALLET_CONNECT
            is QrScanningFeatureEntry.Source.MainScreen -> SourceType.MAIN_SCREEN
            is QrScanningFeatureEntry.Source.AddressBook -> SourceType.ADDRESS_BOOK
        }

        return qrScanningComponentFactory.create(
            context = context,
            params = QrScanningComponent.Params(
                source = source,
                networkName = (entry.source as? QrScanningFeatureEntry.Source.Send)?.networkName,
            ),
        )
    }
}