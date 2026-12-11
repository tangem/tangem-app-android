package com.tangem.data.txhistory.solana.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.transactionhistory.blockchains.solana.network.SolanaAddressTransaction
import com.tangem.data.txhistory.solana.SolanaFixtures
import com.tangem.data.txhistory.solana.SolanaFixtures.MINT
import com.tangem.data.txhistory.solana.SolanaFixtures.OTHER
import com.tangem.data.txhistory.solana.SolanaFixtures.TIME_SECONDS
import com.tangem.data.txhistory.solana.SolanaFixtures.TOKEN_PROGRAM
import com.tangem.data.txhistory.solana.SolanaFixtures.WALLET
import com.tangem.domain.txhistory.models.SolanaTransaction
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.BigInteger

internal class SolanaTransactionConverterTest {

    private val converter = SolanaTransactionConverter(coinDecimals = 9)

    @Test
    fun `GIVEN the rows of a transaction WHEN convert THEN the whole transaction is put together`() {
        // Arrange
        val tx = SolanaFixtures.transaction(
            signature = "sig1",
            slot = 200,
            transactionIndex = 7,
            instructions = listOf(SolanaFixtures.transferInstruction(), SolanaFixtures.unreadInstruction()),
            meta = SolanaFixtures.meta(
                fee = 5_000,
                preBalances = listOf(5_000_000_000, 100),
                postBalances = listOf(3_999_995_000, 1_000_000_100),
                preTokenBalances = listOf(SolanaFixtures.tokenBalance(accountIndex = 1, amount = "1000")),
                postTokenBalances = listOf(
                    SolanaFixtures.tokenBalance(accountIndex = 1, amount = "400", uiAmount = "0.0004"),
                ),
                innerInstructions = listOf(
                    SolanaAddressTransaction.InnerInstructions(
                        index = 1,
                        instructions = listOf(SolanaFixtures.transferInstruction(stackHeight = 2)),
                    ),
                ),
                logMessages = listOf("Program log: Instruction: Swap"),
            ),
        )

        // Act
        val actual = converter.convert(rowsOf(tx))

        // Assert
        assertThat(actual).containsExactly(
            SolanaTransaction(
                signature = "sig1",
                slot = 200,
                transactionIndex = 7,
                timestampMillis = TIME_SECONDS * 1_000,
                version = "0",
                fee = BigDecimal("0.000005000"),
                error = null,
                computeUnitsConsumed = 150,
                costUnits = 300,
                accounts = listOf(
                    SolanaTransaction.Account(0, WALLET, true, true, "transaction", BigDecimal("5.000000000"), BigDecimal("3.999995000")),
                    SolanaTransaction.Account(1, OTHER, false, true, "transaction", BigDecimal("0.000000100"), BigDecimal("1.000000100")),
                ),
                instructions = listOf(
                    SolanaTransaction.Instruction(
                        programId = SolanaFixtures.SYSTEM_PROGRAM,
                        program = "system",
                        parsed = SolanaFixtures.TRANSFER_PARSED,
                        accounts = emptyList(),
                        data = null,
                        stackHeight = 1,
                        innerInstructions = emptyList(),
                    ),
                    SolanaTransaction.Instruction(
                        programId = "6EF8rrecthR5Dkzon8Nwu78hRvfCKubJ14M5uBEwF6P",
                        program = null,
                        parsed = null,
                        accounts = listOf(WALLET, OTHER),
                        data = "3GAG5eogvTjV",
                        stackHeight = 1,
                        innerInstructions = listOf(
                            SolanaTransaction.Instruction(
                                programId = SolanaFixtures.SYSTEM_PROGRAM,
                                program = "system",
                                parsed = SolanaFixtures.TRANSFER_PARSED,
                                accounts = emptyList(),
                                data = null,
                                stackHeight = 2,
                                innerInstructions = emptyList(),
                            ),
                        ),
                    ),
                ),
                preTokenBalances = listOf(
                    SolanaTransaction.TokenBalance(1, MINT, WALLET, TOKEN_PROGRAM, BigInteger("1000"), 6, null),
                ),
                postTokenBalances = listOf(
                    SolanaTransaction.TokenBalance(1, MINT, WALLET, TOKEN_PROGRAM, BigInteger("400"), 6, BigDecimal("0.0004")),
                ),
                logMessages = listOf("Program log: Instruction: Swap"),
                rewards = null,
            ),
        )
    }

    @Test
    fun `GIVEN transactions of several slots WHEN convert THEN they go newest first, by place in the block inside a slot`() {
        // Arrange
        val rows = rowsOf(
            SolanaFixtures.transaction(signature = "old", slot = 100, transactionIndex = 9),
            SolanaFixtures.transaction(signature = "early-in-new-slot", slot = 200, transactionIndex = 1),
            SolanaFixtures.transaction(signature = "late-in-new-slot", slot = 200, transactionIndex = 50),
        )

        // Act
        val actual = converter.convert(rows)

        // Assert
        assertThat(actual.map { it.signature }).containsExactly("late-in-new-slot", "early-in-new-slot", "old").inOrder()
    }

    @Test
    fun `GIVEN a failed transaction with rewards and no time WHEN convert THEN the error and the rewards stay as JSON`() {
        // Arrange
        val tx = SolanaFixtures.transaction(
            blockTime = null,
            meta = SolanaFixtures.meta(err = """{"Custom":1}""", rewards = """[{"lamports":1}]"""),
        )

        // Act
        val actual = converter.convert(rowsOf(tx)).single()

        // Assert
        assertThat(actual.error).isEqualTo("""{"Custom":1}""")
        assertThat(actual.rewards).isEqualTo("""[{"lamports":1}]""")
        assertThat(actual.timestampMillis).isNull()
    }

    @Test
    fun `GIVEN a token balance with an amount that does not fit a long WHEN convert THEN the raw amount is kept whole`() {
        // Arrange
        val tx = SolanaFixtures.transaction(
            meta = SolanaFixtures.meta(
                postTokenBalances = listOf(SolanaFixtures.tokenBalance(accountIndex = 1, amount = "18446744073709551615")),
            ),
        )

        // Act
        val actual = converter.convert(rowsOf(tx)).single()

        // Assert
        assertThat(actual.postTokenBalances.single().amount).isEqualTo(BigInteger("18446744073709551615"))
    }

    @Test
    fun `GIVEN no rows WHEN convert THEN nothing comes back`() {
        // Act
        val actual = converter.convert(rowsOf())

        // Assert
        assertThat(actual).isEmpty()
    }

    private fun rowsOf(vararg transactions: SolanaAddressTransaction): SolanaTransactionConverter.Rows {
        val rows = transactions.toList().toRows(blockchain = "solana", address = WALLET)

        return SolanaTransactionConverter.Rows(
            transactions = rows.map { it.tx },
            accounts = rows.flatMap { it.accounts },
            instructions = rows.flatMap { it.instructions },
            tokenBalances = rows.flatMap { it.tokenBalances },
        )
    }
}