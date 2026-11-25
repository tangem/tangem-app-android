package com.tangem.features.send.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.send.api.NFTSendComponent
import com.tangem.features.send.api.SendComponent
import com.tangem.features.send.api.SendEntry
import com.tangem.features.send.api.SendEntryPointComponent
import javax.inject.Inject

internal class DefaultSendComponentFactory @Inject constructor(
    private val nftSendComponentFactory: NFTSendComponent.Factory,
    private val sendComponentFactory: SendComponent.Factory,
    private val sendEntryPointComponentFactory: SendEntryPointComponent.Factory,
) : FeatureComponentFactory<SendEntry> {

    override fun create(context: AppComponentContext, entry: SendEntry): ComposableContentComponent =
        when (entry) {
            is SendEntry.Send -> sendComponentFactory.create(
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
            is SendEntry.NFTSend -> nftSendComponentFactory.create(
                context = context,
                params = NFTSendComponent.Params(
                    userWalletId = entry.userWalletId,
                    nftAsset = entry.nftAsset,
                    nftCollectionName = entry.nftCollectionName,
                ),
            )
            is SendEntry.SendEntryPoint -> sendEntryPointComponentFactory.create(
                context = context,
                params = SendEntryPointComponent.Params(
                    userWalletId = entry.userWalletId,
                    cryptoCurrency = entry.currency,
                    shouldStartWithSwap = entry.shouldStartWithSwap,
                ),
            )
        }
}

private fun SendEntry.Send.EntryType.toSendEntryType(): SendComponent.EntryType = when (this) {
    SendEntry.Send.EntryType.Manual -> SendComponent.EntryType.Manual
    SendEntry.Send.EntryType.QR -> SendComponent.EntryType.QR
}