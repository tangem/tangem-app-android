package com.tangem.data.txhistory.solana.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.transactionhistory.blockchains.solana.network.SolanaAddressTransaction
import com.tangem.data.txhistory.solana.SolanaFixtures
import com.tangem.data.txhistory.solana.SolanaFixtures.MINT
import com.tangem.data.txhistory.solana.SolanaFixtures.OTHER
import com.tangem.data.txhistory.solana.SolanaFixtures.TIME_SECONDS
import com.tangem.data.txhistory.solana.SolanaFixtures.TOKEN_ACCOUNT
import com.tangem.data.txhistory.solana.SolanaFixtures.TOKEN_PROGRAM
import com.tangem.data.txhistory.solana.SolanaFixtures.WALLET
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaAccountEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaInstructionEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTokenBalanceEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTxEntity
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

internal class SolanaEntityConverterTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToRows {

        @Test
        fun `GIVEN a transaction WHEN toRows THEN it is stored as sent under the wallet and its first signature`() {
            // Arrange
            val tx = SolanaFixtures.transaction(
                signature = "sig1",
                slot = 476_874_178,
                transactionIndex = 266,
                meta = SolanaFixtures.meta(
                    err = """{"InsufficientFundsForRent":{"account_index":18}}""",
                    fee = 9_000,
                    logMessages = listOf("Program log: Instruction: Swap", "Program log: done"),
                    rewards = """[{"pubkey":"x","lamports":1}]""",
                ),
            )

            // Act
            val actual = tx.toRows(blockchain = "solana", address = WALLET)!!

            // Assert
            assertThat(actual.tx).isEqualTo(
                SolanaTxEntity(
                    blockchain = "solana",
                    address = WALLET,
                    signature = "sig1",
                    slot = 476_874_178,
                    transactionIndex = 266,
                    blockTimeSeconds = TIME_SECONDS,
                    version = "0",
                    fee = 9_000,
                    err = """{"InsufficientFundsForRent":{"account_index":18}}""",
                    computeUnitsConsumed = 150,
                    costUnits = 300,
                    logMessages = """["Program log: Instruction: Swap","Program log: done"]""",
                    rewards = """[{"pubkey":"x","lamports":1}]""",
                ),
            )
        }

        @Test
        fun `GIVEN empty rewards and no index and no time WHEN toRows THEN rewards are null, index is zero, time is null`() {
            // Arrange
            val tx = SolanaFixtures.transaction(transactionIndex = null, blockTime = null)

            // Act
            val actual = tx.toRows(blockchain = "solana", address = WALLET)!!

            // Assert
            assertThat(actual.tx.rewards).isNull()
            assertThat(actual.tx.transactionIndex).isEqualTo(0)
            assertThat(actual.tx.blockTimeSeconds).isNull()
            assertThat(actual.tx.err).isNull()
        }

        @Test
        fun `GIVEN accounts and balances WHEN toRows THEN every account keeps its place and its two balances`() {
            // Arrange
            val tx = SolanaFixtures.transaction(
                accountKeys = listOf(
                    SolanaFixtures.accountKey(WALLET, isSigner = true),
                    SolanaFixtures.accountKey(OTHER, source = "lookupTable"),
                ),
                meta = SolanaFixtures.meta(preBalances = listOf(10, 20), postBalances = listOf(7, 23)),
            )

            // Act
            val actual = tx.toRows(blockchain = "solana", address = WALLET)!!

            // Assert
            assertThat(actual.accounts).containsExactly(
                SolanaAccountEntity("solana", WALLET, "sig1", 0, WALLET, true, true, "transaction", 10, 7),
                SolanaAccountEntity("solana", WALLET, "sig1", 1, OTHER, false, true, "lookupTable", 20, 23),
            ).inOrder()
        }

        @Test
        fun `GIVEN balances shorter than the accounts WHEN toRows THEN the missing balances are null`() {
            // Arrange
            val tx = SolanaFixtures.transaction(
                meta = SolanaFixtures.meta(preBalances = listOf(10), postBalances = null),
            )

            // Act
            val actual = tx.toRows(blockchain = "solana", address = WALLET)!!

            // Assert
            assertThat(actual.accounts.map { it.preBalance to it.postBalance })
                .containsExactly(10L to null, null to null)
                .inOrder()
        }

        @Test
        fun `GIVEN instructions and calls WHEN toRows THEN the top level and the inner ones are told by the inner index`() {
            // Arrange
            val tx = SolanaFixtures.transaction(
                instructions = listOf(SolanaFixtures.unreadInstruction(), SolanaFixtures.transferInstruction()),
                meta = SolanaFixtures.meta(
                    innerInstructions = listOf(
                        SolanaAddressTransaction.InnerInstructions(
                            index = 0,
                            instructions = listOf(
                                SolanaFixtures.transferInstruction(stackHeight = 2),
                                SolanaFixtures.unreadInstruction(accounts = emptyList(), data = "abc"),
                            ),
                        ),
                    ),
                ),
            )

            // Act
            val actual = tx.toRows(blockchain = "solana", address = WALLET)!!

            // Assert
            assertThat(actual.instructions.map { Triple(it.instructionIndex, it.innerIndex, it.stackHeight) })
                .containsExactly(
                    Triple(0, SolanaInstructionEntity.TOP_LEVEL, 1),
                    Triple(1, SolanaInstructionEntity.TOP_LEVEL, 1),
                    Triple(0, 0, 2),
                    Triple(0, 1, 1),
                )
                .inOrder()
            assertThat(actual.instructions.first()).isEqualTo(
                SolanaInstructionEntity(
                    blockchain = "solana",
                    address = WALLET,
                    signature = "sig1",
                    instructionIndex = 0,
                    innerIndex = SolanaInstructionEntity.TOP_LEVEL,
                    programId = "6EF8rrecthR5Dkzon8Nwu78hRvfCKubJ14M5uBEwF6P",
                    program = null,
                    parsed = null,
                    accounts = "$WALLET,$OTHER",
                    data = "3GAG5eogvTjV",
                    stackHeight = 1,
                ),
            )
            assertThat(actual.instructions[1].parsed).isEqualTo(SolanaFixtures.TRANSFER_PARSED)
            assertThat(actual.instructions[1].accounts).isNull()
        }

        @Test
        fun `GIVEN token balances WHEN toRows THEN the ones before and after are told by is post`() {
            // Arrange
            val tx = SolanaFixtures.transaction(
                meta = SolanaFixtures.meta(
                    preTokenBalances = listOf(SolanaFixtures.tokenBalance(accountIndex = 1, amount = "1000")),
                    postTokenBalances = listOf(
                        SolanaFixtures.tokenBalance(accountIndex = 1, amount = "400", uiAmount = "0.0004"),
                    ),
                ),
            )

            // Act
            val actual = tx.toRows(blockchain = "solana", address = WALLET)!!

            // Assert
            assertThat(actual.tokenBalances).containsExactly(
                SolanaTokenBalanceEntity("solana", WALLET, "sig1", false, 1, MINT, WALLET, TOKEN_PROGRAM, "1000", 6, null),
                SolanaTokenBalanceEntity("solana", WALLET, "sig1", true, 1, MINT, WALLET, TOKEN_PROGRAM, "400", 6, "0.0004"),
            ).inOrder()
        }

        @Test
        fun `GIVEN a transaction found through a token account WHEN toRows THEN it is stored under the wallet`() {
            // Arrange
            val tx = SolanaFixtures.transaction(accountKeys = listOf(SolanaFixtures.accountKey(TOKEN_ACCOUNT)))

            // Act
            val actual = tx.toRows(blockchain = "solana", address = WALLET)!!

            // Assert
            assertThat(actual.tx.address).isEqualTo(WALLET)
            assertThat(actual.accounts.map { it.address }).containsExactly(WALLET)
        }

        @Test
        fun `GIVEN a transaction without a meta WHEN toRows THEN it is not stored`() {
            // Arrange
            val tx = SolanaFixtures.transaction(meta = null)

            // Act
            val actual = tx.toRows(blockchain = "solana", address = WALLET)

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN a transaction without a message WHEN toRows THEN it is not stored`() {
            // Arrange
            val tx = SolanaFixtures.transaction(hasMessage = false)

            // Act
            val actual = tx.toRows(blockchain = "solana", address = WALLET)

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN a page with a transaction that came without a body WHEN toRows THEN only the whole ones are stored`() {
            // Arrange
            val page = listOf(
                SolanaFixtures.transaction(signature = "a"),
                SolanaFixtures.transaction(signature = "b", meta = null),
                SolanaFixtures.transaction(signature = "c"),
            )

            // Act
            val actual = page.toRows(blockchain = "solana", address = WALLET)

            // Assert
            assertThat(actual.map { it.tx.signature }).containsExactly("a", "c").inOrder()
        }
    }
}