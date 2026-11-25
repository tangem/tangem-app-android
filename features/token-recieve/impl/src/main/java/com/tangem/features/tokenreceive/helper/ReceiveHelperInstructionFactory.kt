package com.tangem.features.tokenreceive.helper

import com.tangem.core.ui.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.anyDecimals
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.lib.crypto.receiveNetworkLabel
import kotlinx.collections.immutable.persistentListOf
import java.math.BigDecimal

internal class ReceiveHelperInstructionFactory(
    private val currency: CryptoCurrency,
    reserveAmount: BigDecimal?,
) {

    private val token = currency.helperTokenName()
    private val ticker = currency.symbol
    private val network = currency.helperNetworkName()

    private val memoNote = resourceReference(R.string.receive_helper_memo_not_needed)
        .takeIf { currency.network.transactionExtrasType != Network.TransactionExtrasType.NONE }

    private val reserve = reserveAmount?.format {
        crypto(cryptoCurrency = currency, ignoreSymbolPosition = true).anyDecimals(minDecimals = 0)
    }

    fun create(exchange: ReceiveHelperExchange): ReceiveHelperInstruction =
        exchange.texts?.let(::exchangeInstruction) ?: otherInstruction()

    private fun exchangeInstruction(texts: ReceiveHelperExchangeTexts) = ReceiveHelperInstruction(
        intro = texts.intro?.let(::resourceReference),
        steps = persistentListOf(
            ReceiveHelperStep.CopyAddress(
                title = resourceReference(R.string.receive_helper_copy_address_title, wrappedList(token, network)),
            ),
            ReceiveHelperStep.Text(
                title = resourceReference(texts.openTitle),
                description = resourceReference(texts.openDescription, wrappedList(token)),
            ),
            ReceiveHelperStep.Text(
                title = resourceReference(texts.pasteTitle),
                description = resourceReference(texts.pasteDescription, wrappedList(token)),
            ),
            ReceiveHelperStep.Text(
                title = resourceReference(texts.networkTitle, wrappedList(network)),
                description = resourceReference(texts.networkDescription, wrappedList(network)).withLine(memoNote),
            ),
            ReceiveHelperStep.Text(
                title = resourceReference(texts.sendTitle),
                description = resourceReference(texts.sendDescription).withLine(
                    reserve?.let { resourceReference(R.string.receive_helper_reserve_note, wrappedList(it)) },
                ),
            ),
        ),
        tip = resourceReference(R.string.receive_helper_other_tip),
    )

    private fun otherInstruction() = ReceiveHelperInstruction(
        intro = null,
        steps = persistentListOf(
            ReceiveHelperStep.CopyAddress(
                title = resourceReference(R.string.receive_helper_other_copy_address_title, wrappedList(ticker)),
            ),
            ReceiveHelperStep.Text(
                title = resourceReference(R.string.receive_helper_other_paste_title),
                description = resourceReference(R.string.receive_helper_other_paste_description, wrappedList(ticker)),
            ),
            ReceiveHelperStep.Text(
                title = resourceReference(R.string.receive_helper_other_network_title, wrappedList(network)),
                description = resourceReference(R.string.receive_helper_other_network_description, wrappedList(ticker))
                    .withLine(memoNote),
            ),
        ),
        tip = reserve?.let { resourceReference(R.string.receive_helper_other_tip_reserve, wrappedList(it)) }
            ?: resourceReference(R.string.receive_helper_other_tip),
    )

    private fun TextReference.withLine(line: TextReference?): TextReference =
        if (line == null) this else combinedReference(this, stringReference("\n"), line)
}

internal fun CryptoCurrency.helperTokenName(): String =
    if (name == symbol || name.endsWith("($symbol)")) name else "$name ($symbol)"

internal fun CryptoCurrency.helperNetworkName(): String =
    receiveNetworkLabel()?.let { label -> "${network.name} ($label)" } ?: network.name