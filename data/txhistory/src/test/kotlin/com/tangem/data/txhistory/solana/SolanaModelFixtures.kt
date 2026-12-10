package com.tangem.data.txhistory.solana

import com.tangem.data.txhistory.solana.converter.SolanaPrograms
import com.tangem.domain.txhistory.models.SolanaTransaction
import java.math.BigDecimal

/** Transactions of the domain model, built the way the node describes them */
internal object SolanaModelFixtures {

    const val WALLET = "FKvZwBTjikJVTKPvM1UzmA1GJwawWScLAMvC6XtNa7f5"
    const val OTHER = "86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY"
    const val WALLET_USDC = "Fg11VQXLBJfnYbiFkvnjGW4H78pZt1QqFgFLU1kn8vwR"
    const val OTHER_USDC = "9SHQTA66Ekh7ZgMnKWsjxXk6DwXku8przs45E8bcEe38"
    const val WALLET_BSOL = "Dgt8EtWbyhu1aenNTty6w9m6BvmyP22br8Ubdak2639V"
    const val USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
    const val BSOL_MINT = "bSo13r4TkiE4KumL71LsHTPpL2euBYLFx6h9HP3piy1"
    const val JUPITER = "JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4"
    const val UNKNOWN_PROGRAM = "T1TANpTeScyeqVzzgNViGDNrkQ6qHz9KrSBS4aNXvGT"
    const val STAKE_ACCOUNT = "9gQoAUyUhDCVvPphhYvDZyEoq8RGeSNbJmpqJDnbynKX"
    const val OTHER_STAKE_ACCOUNT = "3WhQ7ZpYtbbq7ycoBmtQgNHQbgUnpEFY6tCt1CNwqQeP"
    const val VOTE_ACCOUNT = "7K8DVxtNJGnMtUY1CQJT5jcs8sFGSZTDiG7kowvFpECh"
    const val TIME_MILLIS = 1_790_000_000_000L
    const val RENT = "0.002039280"

    /** SOL with the nine decimals the converter reads lamports with */
    fun sol(value: String): BigDecimal = BigDecimal(value).setScale(SOL_DECIMALS)

    fun account(index: Int, pubkey: String, pre: String, post: String, isSigner: Boolean = false) =
        SolanaTransaction.Account(
            index = index,
            pubkey = pubkey,
            isSigner = isSigner,
            isWritable = true,
            source = "transaction",
            preBalance = sol(pre),
            postBalance = sol(post),
        )

    fun tokenBalance(
        accountIndex: Int,
        mint: String,
        owner: String,
        amount: String,
        decimals: Int = TOKEN_DECIMALS,
    ) = SolanaTransaction.TokenBalance(
        accountIndex = accountIndex,
        mint = mint,
        owner = owner,
        programId = SolanaPrograms.SPL_TOKEN,
        amount = BigDecimal(amount).movePointRight(decimals).toBigInteger(),
        decimals = decimals,
        uiAmount = BigDecimal(amount),
    )

    fun instruction(
        programId: String,
        program: String? = null,
        parsed: String? = null,
        inner: List<SolanaTransaction.Instruction> = emptyList(),
    ) = SolanaTransaction.Instruction(
        programId = programId,
        program = program,
        parsed = parsed,
        accounts = emptyList(),
        data = null,
        stackHeight = 1,
        innerInstructions = inner,
    )

    fun systemTransfer(source: String, destination: String, lamports: Long) = instruction(
        programId = SolanaPrograms.SYSTEM,
        program = "system",
        parsed = """{"info":{"destination":"$destination","lamports":$lamports,"source":"$source"},""" +
            """"type":"transfer"}""",
    )

    fun tokenTransfer(source: String, destination: String, authority: String) = instruction(
        programId = SolanaPrograms.SPL_TOKEN,
        program = "spl-token",
        parsed = """{"info":{"amount":"1","authority":"$authority","destination":"$destination",""" +
            """"source":"$source"},"type":"transfer"}""",
    )

    fun typed(programId: String, program: String, type: String) = instruction(
        programId = programId,
        program = program,
        parsed = """{"info":{},"type":"$type"}""",
    )

    /** An instruction of the stake program, with the accounts and the lamports the node read out of it */
    fun stake(
        type: String,
        stakeAccount: String? = null,
        voteAccount: String? = null,
        lamports: Long? = null,
    ): SolanaTransaction.Instruction {
        val info = listOfNotNull(
            stakeAccount?.let { """"stakeAccount":"$it"""" },
            voteAccount?.let { """"voteAccount":"$it"""" },
            lamports?.let { """"lamports":$it""" },
        ).joinToString(separator = ",")

        return instruction(
            programId = SolanaPrograms.STAKE,
            program = "stake",
            parsed = """{"info":{$info},"type":"$type"}""",
        )
    }

    /** The wallet opens a token account: the associated token account program, which creates it with the system one */
    fun openAccount(payer: String, newAccount: String) = instruction(
        programId = SolanaPrograms.ASSOCIATED_TOKEN,
        program = "spl-associated-token-account",
        parsed = """{"info":{},"type":"createIdempotent"}""",
        inner = listOf(
            instruction(
                programId = SolanaPrograms.SYSTEM,
                program = "system",
                parsed = """{"info":{"newAccount":"$newAccount","source":"$payer","lamports":2039280},""" +
                    """"type":"createAccount"}""",
            ),
        ),
    )

    /** The wallet closes a token account and takes the lamports of it */
    fun closeAccount(account: String, destination: String) = instruction(
        programId = SolanaPrograms.SPL_TOKEN,
        program = "spl-token",
        parsed = """{"info":{"account":"$account","destination":"$destination","owner":"$destination"},""" +
            """"type":"closeAccount"}""",
    )

    fun computeBudget() = instruction(programId = SolanaPrograms.COMPUTE_BUDGET)

    @Suppress("LongParameterList")
    fun transaction(
        accounts: List<SolanaTransaction.Account>,
        instructions: List<SolanaTransaction.Instruction>,
        fee: String = "0.000005",
        error: String? = null,
        pre: List<SolanaTransaction.TokenBalance> = emptyList(),
        post: List<SolanaTransaction.TokenBalance> = emptyList(),
        signature: String = "sig",
    ) = SolanaTransaction(
        signature = signature,
        slot = 100L,
        transactionIndex = 1,
        timestampMillis = TIME_MILLIS,
        version = "legacy",
        fee = sol(fee),
        error = error,
        computeUnitsConsumed = null,
        costUnits = null,
        accounts = accounts,
        instructions = instructions,
        preTokenBalances = pre,
        postTokenBalances = post,
        logMessages = emptyList(),
        rewards = null,
    )

    /** The wallet pays the fee and sends [lamports] of SOL to [OTHER] */
    fun solSent(amount: String = "0.5", fee: String = "0.000005"): SolanaTransaction {
        val lamports = BigDecimal(amount).movePointRight(SOL_DECIMALS).toLong()

        return transaction(
            accounts = listOf(
                account(0, WALLET, pre = "1", post = walletPost(amount, fee), isSigner = true),
                account(1, OTHER, pre = "0", post = amount),
            ),
            instructions = listOf(systemTransfer(WALLET, OTHER, lamports)),
            fee = fee,
        )
    }

    private fun walletPost(amount: String, fee: String): String =
        (BigDecimal("1") - BigDecimal(amount) - BigDecimal(fee)).toPlainString()

    private const val SOL_DECIMALS = 9
    private const val TOKEN_DECIMALS = 6
}