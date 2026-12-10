package com.tangem.data.txhistory.type

private const val WORD_HEX_LENGTH = 64
private const val WORD_BYTES = 32
private const val CALL_ARGUMENT_WORDS = 1

/**
 * The calldata of a `multicall(bytes[])` that carries one call for each of [innerSelectors]; a call is its selector and
 * one empty word of arguments.
 */
internal fun multicallCalldata(vararg innerSelectors: String): String {
    fun word(value: Int) = value.toString(16).padStart(WORD_HEX_LENGTH, '0')

    val calls = innerSelectors.map { selector ->
        val data = selector.removePrefix("0x") + "0".repeat(WORD_HEX_LENGTH * CALL_ARGUMENT_WORDS)
        val bytes = data.length / 2
        word(bytes) + data.padEnd((bytes + WORD_BYTES - 1) / WORD_BYTES * WORD_HEX_LENGTH, '0')
    }
    val callSizes = calls.map { it.length / 2 }
    val offsets = callSizes.indices.map { index ->
        word(innerSelectors.size * WORD_BYTES + callSizes.take(index).sum())
    }

    return "0xac9650d8" + word(WORD_BYTES) + word(innerSelectors.size) +
        offsets.joinToString("") + calls.joinToString("")
}