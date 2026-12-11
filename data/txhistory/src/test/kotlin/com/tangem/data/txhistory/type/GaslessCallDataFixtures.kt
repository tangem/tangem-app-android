package com.tangem.data.txhistory.type

import com.tangem.blockchain.blockchains.ethereum.gasless.GaslessExecuteCall

internal const val GASLESS_EXECUTOR = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
internal const val GASLESS_FEE_TOKEN = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359"
internal const val GASLESS_FEE_RECEIVER = "0xaf722f46145fbb106379d506ed3a5b96f110c8e5"

private const val WORD_HEX_LENGTH = 64
private const val WORD_BYTES = 32
private const val STRUCT_HEAD_WORDS = 8
private const val CALL_HEAD_WORDS = 4
private const val GASLESS_STRUCT_OFFSET = 0x80
private const val SIGNATURE_BYTES = 65

/**
 * The call data of a gasless `execute` (one call) or its batch form, laid out the way [GaslessExecuteCall.decode] reads
 * it. Each of [calls] is the target and the whole call data (`0x` and hex) of one call; the form is the batch one when
 * [isBatch] is set, which a call list of several calls always needs.
 */
internal fun gaslessCallData(
    calls: List<Pair<String, String>>,
    isBatch: Boolean = calls.size > 1,
    feeToken: String = GASLESS_FEE_TOKEN,
    feeReceiver: String = GASLESS_FEE_RECEIVER,
    executor: String = GASLESS_EXECUTOR,
): String {
    require(isBatch || calls.size == 1) { "Only a batch carries several calls" }

    val structs = calls.map { (target, data) -> callStruct(target, data) }
    val transactions = if (isBatch) batchRegion(structs) else structs.single()
    val gaslessTransaction = listOf(
        word(STRUCT_HEAD_WORDS * WORD_BYTES),
        addressWord(feeToken),
        word(0),
        word(0),
        word(0),
        word(0),
        addressWord(feeReceiver),
        word(1),
    ) + transactions
    val signatureOffset = GASLESS_STRUCT_OFFSET + gaslessTransaction.size * WORD_BYTES
    val head = listOf(word(GASLESS_STRUCT_OFFSET), word(signatureOffset), word(1), addressWord(executor))
    val signature = listOf(
        word(SIGNATURE_BYTES),
        "11".repeat(WORD_BYTES),
        "22".repeat(WORD_BYTES),
        "1b".padEnd(WORD_HEX_LENGTH, '0'),
    )
    val selector = if (isBatch) GaslessExecuteCall.BATCH_METHOD_ID else GaslessExecuteCall.METHOD_ID

    return selector + (head + gaslessTransaction + signature).joinToString("")
}

private fun batchRegion(structs: List<List<String>>): List<String> {
    var position = structs.size * WORD_BYTES
    val offsets = structs.map { struct -> word(position).also { position += struct.size * WORD_BYTES } }

    return listOf(word(structs.size)) + offsets + structs.flatten()
}

private fun callStruct(target: String, data: String): List<String> {
    val hex = data.removePrefix("0x")
    val dataWords = hex.padEnd((hex.length + WORD_HEX_LENGTH - 1) / WORD_HEX_LENGTH * WORD_HEX_LENGTH, '0')
        .chunked(WORD_HEX_LENGTH)
        .filter { it.isNotEmpty() }

    return listOf(
        addressWord(target),
        word(0),
        word(0),
        word(CALL_HEAD_WORDS * WORD_BYTES),
        word(hex.length / 2),
    ) + dataWords
}

private fun word(value: Int): String = value.toString(16).padStart(WORD_HEX_LENGTH, '0')

private fun addressWord(address: String): String = address.removePrefix("0x").padStart(WORD_HEX_LENGTH, '0')