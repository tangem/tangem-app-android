package com.tangem.features.send.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.send.api.NFTSendComponent
import com.tangem.features.send.api.SendComponent
import com.tangem.features.send.api.SendFeatureEntry
import com.tangem.features.send.api.SendEntryPointComponent
import javax.inject.Inject

internal class DefaultSendComponentFactory @Inject constructor(
    private val nftSendComponentFactory: NFTSendComponent.Factory,
    private val sendComponentFactory: SendComponent.Factory,
    private val sendEntryPointComponentFactory: SendEntryPointComponent.Factory,
) : FeatureComponentFactory<SendFeatureEntry> {

    override fun create(context: AppComponentContext, entry: SendFeatureEntry): ComposableContentComponent =
        when (entry) {
            is SendFeatureEntry.Send -> sendComponentFactory.create(
                context = context,
                params = SendComponent.Params(
                    userWalletId = entry.userWalletId,
                    currency = entry.currency,
                    transactionId = entry.transactionId,
                    amount = entry.amount,
                    tag = entry.tag,
                    destinationAddress = entry.destinationAddress,
                    entryType = entry.entryType.toSendEntryType(),
                    intentId = entry.intentId,
                ),
            )
            is SendFeatureEntry.NFTSend -> nftSendComponentFactory.create(
                context = context,
                params = NFTSendComponent.Params(
                    userWalletId = entry.userWalletId,
                    nftAsset = entry.nftAsset,
                    nftCollectionName = entry.nftCollectionName,
                ),
            )
            is SendFeatureEntry.SendEntryPoint -> sendEntryPointComponentFactory.create(
                context = context,
                params = SendEntryPointComponent.Params(
                    userWalletId = entry.userWalletId,
                    cryptoCurrency = entry.currency,
                    shouldStartWithSwap = entry.shouldStartWithSwap,
                ),
            )
        }
}

private fun SendFeatureEntry.Send.EntryType.toSendEntryType(): SendComponent.EntryType = when (this) {
    SendFeatureEntry.Send.EntryType.Manual -> SendComponent.EntryType.Manual
    SendFeatureEntry.Send.EntryType.QR -> SendComponent.EntryType.QR
}