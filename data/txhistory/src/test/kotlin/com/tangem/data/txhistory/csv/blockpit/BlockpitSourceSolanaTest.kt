package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.data.txhistory.csv.blockpit.BlockpitCertainty.Assumed
import com.tangem.data.txhistory.solana.SolanaModelFixtures
import com.tangem.data.txhistory.solana.SolanaModelFixtures.BSOL_MINT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.JUPITER
import com.tangem.data.txhistory.solana.SolanaModelFixtures.RENT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.UNKNOWN_PROGRAM
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET_BSOL
import com.tangem.data.txhistory.solana.SolanaModelFixtures.account
import com.tangem.data.txhistory.solana.SolanaModelFixtures.instruction
import com.tangem.data.txhistory.solana.SolanaModelFixtures.stake
import com.tangem.data.txhistory.solana.SolanaModelFixtures.tokenBalance
import com.tangem.data.txhistory.solana.SolanaModelFixtures.transaction
import org.junit.jupiter.api.Test

internal class BlockpitSourceSolanaTest {

    @Test
    fun `GIVEN a transfer WHEN solana THEN the provider is Alchemy, the structure is counted and there are no methods`() {
        // Act
        val actual = BlockpitSource.solana(SolanaModelFixtures.solSent(), WALLET)

        // Assert
        assertThat(actual.provider).isEqualTo("Alchemy")
        assertThat(actual.structureLine).isEqualTo("инструкций 1, вложенных вызовов 0, токенов с изменением баланса 0")
        assertThat(actual.hasMethods).isFalse()
        assertThat(actual.extraLines).isEmpty()
        assertThat(actual.remarks.map { it.certainty to it.text }).containsExactly(
            Assumed to "суммы в колонках = изменение баланса адреса без комиссии; " +
                "кто отправитель и получатель, Solana не говорит",
        )
    }

    @Test
    fun `GIVEN calls to programs WHEN solana THEN they are listed by name or short address, housekeeping left out`() {
        // Arrange
        val tx = transaction(
            accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
            instructions = listOf(
                SolanaModelFixtures.computeBudget(),
                instruction(UNKNOWN_PROGRAM, inner = listOf(instruction(JUPITER))),
            ),
        )

        // Act
        val actual = BlockpitSource.solana(tx, WALLET)

        // Assert
        assertThat(actual.extraLines).containsExactly("программы: T1TANp…XvGT, Jupiter")
        assertThat(actual.structureLine).isEqualTo("инструкций 2, вложенных вызовов 1, токенов с изменением баланса 0")
    }

    @Test
    fun `GIVEN stake instructions WHEN solana THEN a line names them`() {
        // Arrange
        val tx = transaction(
            accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
            instructions = listOf(stake("deactivate"), stake("split")),
        )

        // Act
        val actual = BlockpitSource.solana(tx, WALLET)

        // Assert
        assertThat(actual.extraLines).containsExactly("инструкции стейкинга: deactivate, split")
    }

    @Test
    fun `GIVEN a token account that was opened WHEN solana THEN a remark tells the rent is left out of the amount`() {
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
        val actual = BlockpitSource.solana(tx, WALLET)

        // Assert
        assertThat(actual.remarks.map { it.text }).containsExactly(
            "аренда токен-аккаунтов 0.00203928 SOL (открытие или закрытие) в сумму не входит: " +
                "это депозит на своём аккаунте",
        )
    }
}