package com.tangem.data.txhistory.solana

import com.tangem.blockchain.transactionhistory.blockchains.solana.network.SolanaAddressTransaction
import com.tangem.blockchain.transactionhistory.blockchains.solana.network.SolanaAddressTransaction.AccountKey
import com.tangem.blockchain.transactionhistory.blockchains.solana.network.SolanaAddressTransaction.Instruction
import com.tangem.blockchain.transactionhistory.blockchains.solana.network.SolanaAddressTransaction.Meta

internal object SolanaFixtures {

    const val WALLET = "86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY"
    const val TOKEN_ACCOUNT = "9SHQTA66Ekh7ZgMnKWsjxXk6DwXku8przs45E8bcEe38"
    const val OTHER = "5tzFkiKscXHK5ZXCGbXZxdw7gTjjD1mBwuoFbhUvuAi9"
    const val MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
    const val TOKEN_PROGRAM = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    const val SYSTEM_PROGRAM = "11111111111111111111111111111111"
    const val TIME_SECONDS = 1_700_000_000L

    val TRANSFER_PARSED = """{"info":{"destination":"$OTHER","lamports":1000000,"source":"$WALLET"},"type":"transfer"}"""

    @Suppress("LongParameterList")
    fun transaction(
        signature: String = "sig1",
        slot: Long = 100,
        transactionIndex: Int? = 5,
        blockTime: Long? = TIME_SECONDS,
        version: String? = "0",
        accountKeys: List<AccountKey> = listOf(accountKey(WALLET, isSigner = true), accountKey(OTHER)),
        instructions: List<Instruction> = listOf(transferInstruction()),
        meta: Meta? = meta(),
        hasMessage: Boolean = true,
    ) = SolanaAddressTransaction(
        slot = slot,
        transactionIndex = transactionIndex,
        blockTime = blockTime,
        version = version,
        transaction = SolanaAddressTransaction.Body(
            signatures = listOf(signature, "second-signature"),
            message = if (hasMessage) SolanaAddressTransaction.Message(accountKeys, instructions) else null,
        ),
        meta = meta,
    )

    fun accountKey(pubkey: String, isSigner: Boolean = false, source: String? = "transaction") =
        AccountKey(pubkey = pubkey, isSigner = isSigner, isWritable = true, source = source)

    fun transferInstruction(stackHeight: Int? = 1) = Instruction(
        programId = SYSTEM_PROGRAM,
        program = "system",
        parsed = TRANSFER_PARSED,
        accounts = null,
        data = null,
        stackHeight = stackHeight,
    )

    fun unreadInstruction(accounts: List<String> = listOf(WALLET, OTHER), data: String = "3GAG5eogvTjV") = Instruction(
        programId = "6EF8rrecthR5Dkzon8Nwu78hRvfCKubJ14M5uBEwF6P",
        program = null,
        parsed = null,
        accounts = accounts,
        data = data,
        stackHeight = 1,
    )

    @Suppress("LongParameterList")
    fun meta(
        err: String? = null,
        fee: Long = 5_000,
        preBalances: List<Long>? = listOf(5_000_000, 100),
        postBalances: List<Long>? = listOf(3_995_000, 1_000_100),
        preTokenBalances: List<SolanaAddressTransaction.TokenBalance>? = emptyList(),
        postTokenBalances: List<SolanaAddressTransaction.TokenBalance>? = emptyList(),
        innerInstructions: List<SolanaAddressTransaction.InnerInstructions>? = emptyList(),
        logMessages: List<String>? = listOf("Program 11111111111111111111111111111111 invoke [1]"),
        rewards: String? = "[]",
    ) = Meta(
        err = err,
        fee = fee,
        computeUnitsConsumed = 150,
        costUnits = 300,
        preBalances = preBalances,
        postBalances = postBalances,
        preTokenBalances = preTokenBalances,
        postTokenBalances = postTokenBalances,
        innerInstructions = innerInstructions,
        logMessages = logMessages,
        rewards = rewards,
    )

    fun tokenBalance(
        accountIndex: Int,
        amount: String,
        decimals: Int = 6,
        uiAmount: String? = null,
        mint: String = MINT,
    ) = SolanaAddressTransaction.TokenBalance(
        accountIndex = accountIndex,
        mint = mint,
        owner = WALLET,
        programId = TOKEN_PROGRAM,
        uiTokenAmount = SolanaAddressTransaction.TokenAmount(amount, decimals, uiAmount),
    )
}