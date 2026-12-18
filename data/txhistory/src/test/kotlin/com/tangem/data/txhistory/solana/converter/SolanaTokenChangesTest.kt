package com.tangem.data.txhistory.solana.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTokenBalanceEntity
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SolanaTokenChangesTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN token balances of a transaction WHEN tokenChangesOf THEN the change of each token of the owner`(
        model: ChangesModel,
    ) {
        // Act
        val actual = model.balances.tokenChangesOf(WALLET)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN tokens and an NFT that left the owner WHEN sentMintsOf THEN the NFT is not among them`() {
        // Arrange
        val balances = listOf(
            balance("1000", isPost = false),
            balance("400", isPost = true),
            balance("1", isPost = false, mint = NFT_MINT, accountIndex = 2, decimals = 0),
            balance("0", isPost = true, mint = NFT_MINT, accountIndex = 2, decimals = 0),
            balance("5", isPost = false, mint = INDIVISIBLE_MINT, accountIndex = 3, decimals = 0),
            balance("2", isPost = true, mint = INDIVISIBLE_MINT, accountIndex = 3, decimals = 0),
            balance("7", isPost = true, mint = OTHER_MINT, accountIndex = 4),
        )

        // Act
        val actual = balances.sentMintsOf(WALLET)

        // Assert
        assertThat(actual).containsExactly(MINT, INDIVISIBLE_MINT)
    }

    private fun provideTestModels() = listOf(
        ChangesModel(
            name = "sent",
            balances = listOf(balance("1000", isPost = false), balance("400", isPost = true)),
            expected = mapOf(MINT to BigInteger.valueOf(-600)),
        ),
        ChangesModel(
            name = "received to an account opened in the transaction",
            balances = listOf(balance("400", isPost = true)),
            expected = mapOf(MINT to BigInteger.valueOf(400)),
        ),
        ChangesModel(
            name = "sent whole and the account closed",
            balances = listOf(balance("1000", isPost = false)),
            expected = mapOf(MINT to BigInteger.valueOf(-1000)),
        ),
        ChangesModel(
            name = "moved between two accounts of the owner",
            balances = listOf(
                balance("1000", isPost = false, accountIndex = 1),
                balance("0", isPost = false, accountIndex = 2),
                balance("0", isPost = true, accountIndex = 1),
                balance("1000", isPost = true, accountIndex = 2),
            ),
            expected = emptyMap(),
        ),
        ChangesModel(
            name = "a token of somebody else",
            balances = listOf(
                balance("1000", isPost = true, owner = "other"),
                balance("5", isPost = true, owner = null),
            ),
            expected = emptyMap(),
        ),
        ChangesModel(
            name = "swapped, with an amount over Long",
            balances = listOf(
                balance("18446744073709551615", isPost = false),
                balance("0", isPost = true),
                balance("7", isPost = true, mint = OTHER_MINT, accountIndex = 2),
            ),
            expected = mapOf(MINT to BigInteger("-18446744073709551615"), OTHER_MINT to BigInteger.valueOf(7)),
        ),
        ChangesModel(
            name = "an amount the node did not give",
            balances = listOf(balance(null, isPost = false), balance(null, isPost = true)),
            expected = emptyMap(),
        ),
    )

    private fun balance(
        amount: String?,
        isPost: Boolean,
        mint: String = MINT,
        owner: String? = WALLET,
        accountIndex: Int = 1,
        decimals: Int = 6,
    ) = SolanaTokenBalanceEntity(
        blockchain = "solana",
        address = WALLET,
        signature = "sig",
        isPost = isPost,
        accountIndex = accountIndex,
        mint = mint,
        owner = owner,
        programId = null,
        amount = amount,
        decimals = decimals,
        uiAmountString = null,
    )

    data class ChangesModel(
        val name: String,
        val balances: List<SolanaTokenBalanceEntity>,
        val expected: Map<String, BigInteger>,
    ) {

        override fun toString(): String = name
    }

    private companion object {
        const val WALLET = "86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY"
        const val MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        const val OTHER_MINT = "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn"
        const val NFT_MINT = "AiAa94yM6QaWVNgwhB1mxLBMn2iZVksbJNNktG96wY67"
        const val INDIVISIBLE_MINT = "9tUfLhxZL6gJbVxoXUWBLvovSGP321VK1siodM6LWpgn"
    }
}