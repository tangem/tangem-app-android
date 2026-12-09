package com.tangem.feature.swap.domain.tron

import com.squareup.wire.AnyMessage
import com.tangem.blockchain.extensions.decodeBase58
import com.tangem.common.extensions.hexToBytes
import com.tangem.common.extensions.toHexString
import okio.ByteString.Companion.toByteString
import org.tron.protos.Transaction
import org.tron.protos.contract.TriggerSmartContract

/** Synthetic addresses: `0x41` + a repeated byte, so none of them belongs to anyone. */
internal object TronTransferFixtures {
    const val SENDER = "TBXSw8fM4jpQkGc6zZjsVABFpVN7UvXPdV"
    const val ROUTER = "TD5gsCwxykWsLN9aPrq2TAfNjByuZKYp4E"
    const val DEPOSIT = "TEdvoHEatmDKvTh3o9vBRB9Vdtbhn4QFhy"
    const val TRON_USDT = "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"

    /** Router entry-point selector followed by a stand-in for the provider's offer blob. */
    const val ROUTER_CALL_DATA = "3110c7b9" + "00112233445566778899aabbccddeeff"

    /** SwapKit's live USDT sell call data (dev Express, 2026-12-04): a THORChain inbound vault, 8.574288 USDT. */
    const val SWAPKIT_CALL_DATA = "a9059cbb" +
        "0000000000000000000000008c479a5882246ee5dd6937f128712e7f30eeb3a5" +
        "000000000000000000000000000000000000000000000000000000000082d550"
    const val SWAPKIT_DESTINATION = "TNkwNyP15SMzRiaa14HKH5H4ScYt61toky"
    const val SWAPKIT_AMOUNT_BASE_UNITS = 8_574_288L

    private const val WORD_HEX_LENGTH = 64
    private const val HEX_RADIX = 16

    /**
     * `transfer(address,uint256)` to [destination]. The address word holds the bare 20-byte body as EVM tooling (and
     * SwapKit) writes it, or with [isTronPrefixed] the whole 21-byte address as Tron's own tooling writes it.
     */
    fun transferCallData(destination: String, amountBaseUnits: Long, isTronPrefixed: Boolean = false): String {
        val address = destination.decodeBase58(checked = true)!!
        val addressWord = (if (isTronPrefixed) address else address.drop(1).toByteArray()).toHexString()
        return "a9059cbb" + addressWord.padStart(WORD_HEX_LENGTH, '0') +
            amountBaseUnits.toString(HEX_RADIX).padStart(WORD_HEX_LENGTH, '0')
    }

    /** A serialized `Transaction.raw` with one `TriggerSmartContract` on [contract], the shape Express delivers. */
    fun serializedContractCall(callData: String, contract: String = TRON_USDT, memo: String? = null): String {
        val trigger = TriggerSmartContract(
            owner_address = SENDER.toAddressBytes(),
            contract_address = contract.toAddressBytes(),
            call_value = 0,
            data_ = callData.hexToBytes().toByteString(),
        )
        return Transaction.raw(
            contract = listOf(
                Transaction.Contract(
                    type = Transaction.Contract.ContractType.TriggerSmartContract,
                    parameter = AnyMessage.pack(trigger),
                ),
            ),
            data_ = memo?.encodeToByteArray()?.toByteString() ?: okio.ByteString.EMPTY,
        ).encode().toHexString().lowercase()
    }

    private fun String.toAddressBytes() = decodeBase58(checked = true)!!.toByteString()
}