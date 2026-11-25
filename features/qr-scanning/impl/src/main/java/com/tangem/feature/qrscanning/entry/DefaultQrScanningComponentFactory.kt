package com.tangem.feature.qrscanning.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.domain.qrscanning.models.SourceType
import com.tangem.feature.qrscanning.QrScanningComponent
import com.tangem.feature.qrscanning.QrScanningEntry
import javax.inject.Inject

internal class DefaultQrScanningComponentFactory @Inject constructor(
    private val qrScanningComponentFactory: QrScanningComponent.Factory,
) : FeatureComponentFactory<QrScanningEntry> {

    override fun create(context: AppComponentContext, entry: QrScanningEntry): ComposableContentComponent {
        val source = when (entry.source) {
            is QrScanningEntry.Source.Send -> SourceType.SEND
            is QrScanningEntry.Source.WalletConnect -> SourceType.WALLET_CONNECT
            is QrScanningEntry.Source.MainScreen -> SourceType.MAIN_SCREEN
            is QrScanningEntry.Source.AddressBook -> SourceType.ADDRESS_BOOK
        }

        return qrScanningComponentFactory.create(
            context = context,
            params = QrScanningComponent.Params(
                source = source,
                networkName = (entry.source as? QrScanningEntry.Source.Send)?.networkName,
            ),
        )
/*                 val source = when (entry.source) {
                    is AppRoute.QrScanning.Source.Send -> SourceType.SEND
                    is AppRoute.QrScanning.Source.WalletConnect -> SourceType.WALLET_CONNECT
                    is AppRoute.QrScanning.Source.MainScreen -> SourceType.MAIN_SCREEN
                    is AppRoute.QrScanning.Source.AddressBook -> SourceType.ADDRESS_BOOK
                }
                createComponentChild(
                    context = context,
                    params = QrScanningComponent.Params(
                        source = source,
                        networkName = (entry.source as? AppRoute.QrScanning.Source.Send)?.networkName,
                    ),
                    componentFactory = qrScanningComponentFactory,
                ) */
    }
}