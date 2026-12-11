package com.tangem.data.txhistory.solana.converter

/** The Solana programs the history rules know by their address */
internal object SolanaPrograms {

    const val SYSTEM = "11111111111111111111111111111111"
    const val COMPUTE_BUDGET = "ComputeBudget111111111111111111111111111111"
    const val STAKE = "Stake11111111111111111111111111111111111111"
    const val SPL_TOKEN = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    const val TOKEN_2022 = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
    const val ASSOCIATED_TOKEN = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"
    const val ADDRESS_LOOKUP_TABLE = "AddressLookupTab1e1111111111111111111111111"
    const val MEMO = "MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr"
    const val MEMO_V1 = "Memo1UhkJRfHyvLMcVucJwxXeuD728EqVDDwQDxFMNo"

    const val WRAPPED_SOL_MINT = "So11111111111111111111111111111111111111112"

    /**
     * The programs of a DEX or of an aggregator: a transaction that calls one of them is a swap, whatever the shape of
     * what moved.
     */
    val exchanges: Map<String, String> = mapOf(
        "JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4" to "Jupiter",
        "675kPX9MHTjS2zt1qfr1NYHuzeLXfQM9H24wFSUt1Mp8" to "Raydium AMM",
        "CAMMCzo5YL8w4VFF8KVHrK22GGUsp5VTaW7grrKgrWqK" to "Raydium CLMM",
        "CPMMoo8L3F4NbTegBCKVNunggL7H1ZpdTHKxQB5qKP1C" to "Raydium CPMM",
        "routeUGWgWzqBWFcrCfv8tritsqukccJPu3q5GPP3xS" to "Raydium Route",
        "whirLbMiicVdio4qvUfM5KAg6Ct8VwpYzGff3uctyCc" to "Orca Whirlpool",
        "LBUZKhRxPF3XUpBCjp4YzTKgLccjZhTSDM9YuVaPwxo" to "Meteora DLMM",
        "PhoeNiXZ8ByJGLkxNfZRnkUfjvmuYqLR89jjFHGqdXY" to "Phoenix",
    )

    /** Programs that only keep the accounts of a wallet in order; a transaction of nothing else is no call to a contract */
    val infrastructure: Set<String> = setOf(
        SYSTEM,
        COMPUTE_BUDGET,
        SPL_TOKEN,
        TOKEN_2022,
        ASSOCIATED_TOKEN,
        ADDRESS_LOOKUP_TABLE,
        MEMO,
        MEMO_V1,
    )

    private val otherNames: Map<String, String> = mapOf(
        "worm2ZoG2kUd4vFXhvjh93UUH596ayRfgQ2MgjNMTth" to "Wormhole",
        "wormDTUJ6AWPNvk59vGQbDvGJmqbDTdgWgAqcLBCgUb" to "Wormhole token bridge",
    )

    /** The name of a program the rules know, `null` for any other */
    fun nameOf(programId: String): String? = exchanges[programId] ?: otherNames[programId]
}