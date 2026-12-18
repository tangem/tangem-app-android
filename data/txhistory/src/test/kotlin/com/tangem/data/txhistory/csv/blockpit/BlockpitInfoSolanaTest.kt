package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.solana.SolanaModelFixtures
import com.tangem.data.txhistory.solana.SolanaModelFixtures.BSOL_MINT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.OTHER
import com.tangem.data.txhistory.solana.SolanaModelFixtures.OTHER_USDC
import com.tangem.data.txhistory.solana.SolanaModelFixtures.RENT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.USDC_MINT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET_BSOL
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET_USDC
import com.tangem.data.txhistory.solana.SolanaModelFixtures.account
import com.tangem.data.txhistory.solana.SolanaModelFixtures.sol
import com.tangem.data.txhistory.solana.SolanaModelFixtures.tokenBalance
import com.tangem.data.txhistory.solana.SolanaModelFixtures.transaction
import com.tangem.domain.txhistory.models.SolanaTransaction
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class BlockpitInfoSolanaTest {

    private val solana = MockCryptoCurrencyFactory().createCoin(Blockchain.Solana)
    private val symbols = mapOf(USDC_MINT to "USDC")

    @Test
    fun `GIVEN SOL sent and the fee paid WHEN of THEN one outgoing movement without the fee`() {
        // Act
        val actual = info(SolanaModelFixtures.solSent(amount = "0.5"))

        // Assert
        assertThat(actual.movements).containsExactly(
            BlockpitMovement(
                asset = solana.symbol,
                assetKey = "",
                amount = sol("0.5"),
                isOutgoing = true,
                isCoin = true,
                counterparty = OTHER,
                source = BlockpitLegSource.Balance,
            ),
        )
        assertThat(actual.hasCall).isTrue()
        assertThat(actual.isSignedByUs).isTrue()
        assertThat(actual.isFailed).isFalse()
        assertThat(actual.hash).isEqualTo("sig")
        assertThat(actual.timestampMillis).isEqualTo(SolanaModelFixtures.TIME_MILLIS)
        assertThat(actual.methodId).isNull()
    }

    @Test
    fun `GIVEN a token received into an account the transaction does not name the wallet of WHEN of THEN an incoming movement and no call`() {
        // Arrange
        val tx = transaction(
            accounts = listOf(
                account(0, OTHER, pre = "1", post = "0.999995", isSigner = true),
                account(1, WALLET_USDC, pre = RENT, post = RENT),
                account(2, OTHER_USDC, pre = RENT, post = RENT),
            ),
            instructions = listOf(SolanaModelFixtures.tokenTransfer(OTHER_USDC, WALLET_USDC, OTHER)),
            pre = listOf(
                tokenBalance(1, USDC_MINT, WALLET, "1.000000"),
                tokenBalance(2, USDC_MINT, OTHER, "30.000000"),
            ),
            post = listOf(
                tokenBalance(1, USDC_MINT, WALLET, "22.000000"),
                tokenBalance(2, USDC_MINT, OTHER, "9.000000"),
            ),
        )

        // Act
        val actual = info(tx)

        // Assert
        assertThat(actual.movements).containsExactly(
            BlockpitMovement(
                asset = "USDC",
                assetKey = USDC_MINT,
                amount = BigDecimal("21.000000"),
                isOutgoing = false,
                isCoin = false,
                counterparty = OTHER,
                source = BlockpitLegSource.Balance,
            ),
        )
        assertThat(actual.hasCall).isFalse()
        assertThat(actual.isSignedByUs).isFalse()
        assertThat(actual.sender).isEqualTo(OTHER)
    }

    @Test
    fun `GIVEN a token nobody knows the symbol of WHEN of THEN the mint stands in for the symbol`() {
        // Arrange
        val tx = transaction(
            accounts = listOf(
                account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
                account(1, WALLET_BSOL, pre = RENT, post = RENT),
            ),
            instructions = emptyList(),
            pre = listOf(tokenBalance(1, BSOL_MINT, WALLET, "1.000000000", decimals = 9)),
            post = listOf(tokenBalance(1, BSOL_MINT, WALLET, "0.500000000", decimals = 9)),
        )

        // Act
        val actual = info(tx)

        // Assert
        assertThat(actual.movements.single().asset).isEqualTo(BSOL_MINT)
    }

    @Test
    fun `GIVEN a symbol that is blank WHEN of THEN the mint stands in for the symbol`() {
        // Arrange
        val tx = transaction(
            accounts = listOf(
                account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
                account(1, WALLET_USDC, pre = RENT, post = RENT),
            ),
            instructions = emptyList(),
            pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "1.000000")),
            post = listOf(tokenBalance(1, USDC_MINT, WALLET, "0.500000")),
        )

        // Act
        val actual = BlockpitInfo.of(tx, WALLET, solana) { "  " }

        // Assert
        assertThat(actual.movements.single().asset).isEqualTo(USDC_MINT)
    }

    @Test
    fun `GIVEN an NFT bought for SOL WHEN of THEN only the SOL is a movement`() {
        // Act
        val actual = info(onePieceBought(mint = BSOL_MINT))

        // Assert
        assertThat(actual.movements.map { it.asset to it.isOutgoing }).containsExactly(solana.symbol to true)
    }

    @Test
    fun `GIVEN one piece of a token without decimals that the app knows WHEN of THEN it is a movement too`() {
        // Act
        val actual = info(onePieceBought(mint = USDC_MINT))

        // Assert
        assertThat(actual.movements.map { it.asset to it.isOutgoing })
            .containsExactly(solana.symbol to true, "USDC" to false)
            .inOrder()
    }

    private fun onePieceBought(mint: String) = transaction(
        accounts = listOf(
            account(0, WALLET, pre = "1", post = "0.399995", isSigner = true),
            account(1, WALLET_BSOL, pre = RENT, post = RENT),
        ),
        instructions = emptyList(),
        pre = listOf(tokenBalance(1, mint, WALLET, "0", decimals = 0)),
        post = listOf(tokenBalance(1, mint, WALLET, "1", decimals = 0)),
    )

    @Test
    fun `GIVEN a failed transaction WHEN of THEN it moved nothing`() {
        // Arrange
        val tx = SolanaModelFixtures.solSent().copy(error = """{"InstructionError":[0,"Custom"]}""")

        // Act
        val actual = info(tx)

        // Assert
        assertThat(actual.isFailed).isTrue()
        assertThat(actual.movements).isEmpty()
        assertThat(actual.isSignedByUs).isTrue()
    }

    @Test
    fun `GIVEN only the rent of a token account that was opened WHEN of THEN it is no movement`() {
        // Arrange
        val tx = transaction(
            accounts = listOf(
                account(0, WALLET, pre = "1", post = "0.997955720", isSigner = true),
                account(1, WALLET_BSOL, pre = "0", post = RENT),
            ),
            instructions = listOf(SolanaModelFixtures.openAccount(payer = WALLET, newAccount = WALLET_BSOL)),
            post = listOf(tokenBalance(1, BSOL_MINT, WALLET, "0.000000000", decimals = 9)),
        )

        // Act
        val actual = info(tx)

        // Assert
        assertThat(actual.movements).isEmpty()
        assertThat(actual.hasCall).isTrue()
    }

    private fun info(tx: SolanaTransaction) = BlockpitInfo.of(tx, WALLET, solana, symbols::get)
}