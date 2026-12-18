package com.tangem.data.txhistory.solana.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.data.txhistory.solana.SolanaModelFixtures
import com.tangem.data.txhistory.solana.SolanaModelFixtures.BSOL_MINT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.JUPITER
import com.tangem.data.txhistory.solana.SolanaModelFixtures.OTHER
import com.tangem.data.txhistory.solana.SolanaModelFixtures.OTHER_USDC
import com.tangem.data.txhistory.solana.SolanaModelFixtures.RENT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.UNKNOWN_PROGRAM
import com.tangem.data.txhistory.solana.SolanaModelFixtures.USDC_MINT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET_BSOL
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET_USDC
import com.tangem.data.txhistory.solana.SolanaModelFixtures.account
import com.tangem.data.txhistory.solana.SolanaModelFixtures.instruction
import com.tangem.data.txhistory.solana.SolanaModelFixtures.sol
import com.tangem.data.txhistory.solana.SolanaModelFixtures.tokenBalance
import com.tangem.data.txhistory.solana.SolanaModelFixtures.transaction
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class SolanaWalletFlowTest {

    @Nested
    inner class Signing {

        @Test
        fun `GIVEN the wallet is the first account and a signer WHEN of THEN it signed and paid the fee`() {
            // Act
            val actual = SolanaWalletFlow.of(SolanaModelFixtures.solSent(), WALLET)

            // Assert
            assertThat(actual.isSigner).isTrue()
            assertThat(actual.isFeePayer).isTrue()
            assertThat(actual.fee).isEqualTo(sol("0.000005"))
        }

        @Test
        fun `GIVEN someone else signed and paid WHEN of THEN the wallet is no signer and no fee payer`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, OTHER, pre = "2", post = "1.499995", isSigner = true),
                    account(1, WALLET, pre = "1", post = "1.5"),
                ),
                instructions = listOf(SolanaModelFixtures.systemTransfer(OTHER, WALLET, 500_000_000)),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.isSigner).isFalse()
            assertThat(actual.isFeePayer).isFalse()
            assertThat(actual.isParty).isTrue()
        }

        @Test
        fun `GIVEN the wallet is not among the accounts WHEN of THEN it is no party and nothing moved`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(account(0, OTHER, pre = "2", post = "1.999995", isSigner = true)),
                instructions = emptyList(),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.isParty).isFalse()
            assertThat(actual.hasMovement).isFalse()
        }

        @Test
        fun `GIVEN the transaction failed WHEN of THEN it is marked failed`() {
            // Arrange
            val tx = SolanaModelFixtures.solSent().copy(error = """{"InstructionError":[0,"Custom"]}""")

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.isFailed).isTrue()
        }
    }

    @Nested
    inner class SolChange {

        @Test
        fun `GIVEN SOL sent and the fee paid WHEN of THEN the change is the amount without the fee and names the recipient`() {
            // Act
            val actual = SolanaWalletFlow.of(SolanaModelFixtures.solSent(amount = "0.5"), WALLET)

            // Assert
            assertThat(actual.solChange).isEqualTo(sol("-0.5"))
            assertThat(actual.solChangeWithoutRent).isEqualTo(sol("-0.5"))
            assertThat(actual.solCounterparty).isEqualTo(OTHER)
        }

        @Test
        fun `GIVEN SOL received WHEN of THEN the change is positive and names the sender`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, OTHER, pre = "2", post = "1.499995", isSigner = true),
                    account(1, WALLET, pre = "1", post = "1.5"),
                ),
                instructions = listOf(SolanaModelFixtures.systemTransfer(OTHER, WALLET, 500_000_000)),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.solChange).isEqualTo(sol("0.5"))
            assertThat(actual.solCounterparty).isEqualTo(OTHER)
        }

        @Test
        fun `GIVEN SOL sent to two addresses WHEN of THEN the counterparty is not one address`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "0.399995", isSigner = true),
                    account(1, OTHER, pre = "0", post = "0.3"),
                    account(2, OTHER_USDC, pre = "0", post = "0.3"),
                ),
                instructions = listOf(
                    SolanaModelFixtures.systemTransfer(WALLET, OTHER, 300_000_000),
                    SolanaModelFixtures.systemTransfer(WALLET, OTHER_USDC, 300_000_000),
                ),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.solCounterparty).isNull()
        }
    }

    @Nested
    inner class TokenChanges {

        @Test
        fun `GIVEN a token sent from an account of the wallet WHEN of THEN the change is negative and names the owner of the recipient`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
                    account(1, WALLET_USDC, pre = RENT, post = RENT),
                    account(2, OTHER_USDC, pre = RENT, post = RENT),
                ),
                instructions = listOf(SolanaModelFixtures.tokenTransfer(WALLET_USDC, OTHER_USDC, WALLET)),
                pre = listOf(
                    tokenBalance(1, USDC_MINT, WALLET, "10.000000"),
                    tokenBalance(2, USDC_MINT, OTHER, "0.000000"),
                ),
                post = listOf(
                    tokenBalance(1, USDC_MINT, WALLET, "4.000000"),
                    tokenBalance(2, USDC_MINT, OTHER, "6.000000"),
                ),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.tokenChanges).containsExactly(
                SolanaWalletFlow.TokenChange(USDC_MINT, 6, BigDecimal("-6.000000"), counterparty = OTHER),
            )
            assertThat(actual.solChange.signum()).isEqualTo(0)
        }

        @Test
        fun `GIVEN a token received into an account of the wallet WHEN of THEN the change is positive and names the sender owner`() {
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
                    tokenBalance(2, USDC_MINT, OTHER, "9.000000"),
                ),
                post = listOf(
                    tokenBalance(1, USDC_MINT, WALLET, "4.000000"),
                    tokenBalance(2, USDC_MINT, OTHER, "6.000000"),
                ),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.tokenChanges).containsExactly(
                SolanaWalletFlow.TokenChange(USDC_MINT, 6, BigDecimal("3.000000"), counterparty = OTHER),
            )
        }

        @Test
        fun `GIVEN balances of tokens the wallet does not own WHEN of THEN they are no change of the wallet`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, OTHER, pre = "1", post = "0.999995", isSigner = true),
                    account(1, OTHER_USDC, pre = RENT, post = RENT),
                ),
                instructions = emptyList(),
                pre = listOf(tokenBalance(1, USDC_MINT, OTHER, "1.000000")),
                post = listOf(tokenBalance(1, USDC_MINT, OTHER, "2.000000")),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.tokenChanges).isEmpty()
        }

        @Test
        fun `GIVEN a token whose balance did not change WHEN of THEN it is no change`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
                    account(1, WALLET_USDC, pre = RENT, post = RENT),
                ),
                instructions = emptyList(),
                pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "5.000000")),
                post = listOf(tokenBalance(1, USDC_MINT, WALLET, "5.000000")),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.tokenChanges).isEmpty()
        }
    }

    @Nested
    inner class Rent {

        @Test
        fun `GIVEN a token account the wallet opened WHEN of THEN its rent is not part of the change without rent`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "0.997955720", isSigner = true),
                    account(1, WALLET_BSOL, pre = "0", post = RENT),
                ),
                instructions = listOf(SolanaModelFixtures.openAccount(payer = WALLET, newAccount = WALLET_BSOL)),
                post = listOf(tokenBalance(1, BSOL_MINT, WALLET, "0.215263", decimals = 9)),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.solChange).isEqualTo(sol("-$RENT"))
            assertThat(actual.solChangeWithoutRent).isEqualTo(sol("0"))
        }

        @Test
        fun `GIVEN a token account the wallet opened for the recipient WHEN of THEN its rent is not part of the change`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "0.997955720", isSigner = true),
                    account(1, OTHER_USDC, pre = "0", post = RENT),
                ),
                instructions = listOf(SolanaModelFixtures.openAccount(payer = WALLET, newAccount = OTHER_USDC)),
                post = listOf(tokenBalance(1, USDC_MINT, OTHER, "5.000000")),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.solChangeWithoutRent).isEqualTo(sol("0"))
            assertThat(actual.hasMovement).isFalse()
        }

        @Test
        fun `GIVEN a token account someone else opened for the wallet WHEN of THEN the wallet paid no rent`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, OTHER, pre = "1", post = "0.997955720", isSigner = true),
                    account(1, WALLET, pre = "1", post = "1"),
                    account(2, WALLET_USDC, pre = "0", post = RENT),
                ),
                instructions = listOf(SolanaModelFixtures.openAccount(payer = OTHER, newAccount = WALLET_USDC)),
                post = listOf(tokenBalance(2, USDC_MINT, WALLET, "5.000000")),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.solChange).isEqualTo(sol("0"))
            assertThat(actual.solChangeWithoutRent).isEqualTo(sol("0"))
        }

        @Test
        fun `GIVEN a wrapped SOL account the wallet opened WHEN of THEN only the lamports above the wrapped amount are rent`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "2", post = "0.997955720", isSigner = true),
                    account(1, WALLET_BSOL, pre = "0", post = "1.002039280"),
                ),
                instructions = listOf(SolanaModelFixtures.openAccount(payer = WALLET, newAccount = WALLET_BSOL)),
                post = listOf(tokenBalance(1, SolanaPrograms.WRAPPED_SOL_MINT, WALLET, "1.000000000", decimals = 9)),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.solChange).isEqualTo(sol("-1.002039280"))
            assertThat(actual.solChangeWithoutRent).isEqualTo(sol("-1"))
        }

        @Test
        fun `GIVEN a token account closed in favour of the wallet WHEN of THEN the refunded rent is not part of the change`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "1.002034280", isSigner = true),
                    account(1, WALLET_USDC, pre = RENT, post = "0"),
                ),
                instructions = listOf(SolanaModelFixtures.closeAccount(account = WALLET_USDC, destination = WALLET)),
                pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "0.000000")),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.solChange).isEqualTo(sol(RENT))
            assertThat(actual.solChangeWithoutRent).isEqualTo(sol("0"))
            assertThat(actual.hasMovement).isFalse()
        }

        @Test
        fun `GIVEN a failed transaction that closed a token account of the wallet WHEN of THEN no rent is counted`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
                    account(1, WALLET_USDC, pre = RENT, post = RENT),
                ),
                instructions = listOf(SolanaModelFixtures.closeAccount(account = WALLET_USDC, destination = WALLET)),
                pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "0.000000")),
            ).copy(error = """{"InstructionError":[0,"Custom"]}""")

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.solChangeWithoutRent).isEqualTo(actual.solChange)
            assertThat(actual.hasMovement).isFalse()
        }

        @Test
        fun `GIVEN a token account closed in favour of someone else WHEN of THEN no rent is taken out of the change`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
                    account(1, WALLET_USDC, pre = RENT, post = "0"),
                ),
                instructions = listOf(SolanaModelFixtures.closeAccount(account = WALLET_USDC, destination = OTHER)),
                pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "0.000000")),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.solChangeWithoutRent).isEqualTo(actual.solChange)
        }
    }

    @Nested
    inner class Instructions {

        @Test
        fun `GIVEN stake instructions the wallet sent WHEN of THEN their kinds are the stake types`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
                instructions = listOf(
                    SolanaModelFixtures.computeBudget(),
                    SolanaModelFixtures.stake("deactivate"),
                    SolanaModelFixtures.stake("split"),
                ),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.stakeTypes).containsExactly("deactivate", "split")
            assertThat(actual.hasStakeInstruction).isTrue()
        }

        @Test
        fun `GIVEN a stake instruction a route called in turn WHEN of THEN it is no stake instruction of the wallet`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
                instructions = listOf(
                    instruction(UNKNOWN_PROGRAM, inner = listOf(SolanaModelFixtures.stake("withdraw"))),
                ),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.stakeTypes).isEmpty()
            assertThat(actual.hasStakeInstruction).isFalse()
            assertThat(actual.programIds).contains(SolanaPrograms.STAKE)
        }

        @Test
        fun `GIVEN a call to a known exchange anywhere WHEN of THEN the exchange is named`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
                instructions = listOf(instruction(UNKNOWN_PROGRAM, inner = listOf(instruction(JUPITER)))),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.exchange).isEqualTo("Jupiter")
            assertThat(actual.otherTopLevelProgramIds).containsExactly(UNKNOWN_PROGRAM)
        }

        @Test
        fun `GIVEN a closing of a token account after the compute budget WHEN of THEN the call is named after the closing`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
                instructions = listOf(
                    SolanaModelFixtures.computeBudget(),
                    SolanaModelFixtures.typed(SolanaPrograms.SPL_TOKEN, "spl-token", "closeAccount"),
                ),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.callName).isEqualTo("spl-token:closeAccount")
            assertThat(actual.hasTransfer).isFalse()
        }

        @Test
        fun `GIVEN a call to a program the node does not read WHEN of THEN the call is named by the program`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
                instructions = listOf(instruction(UNKNOWN_PROGRAM), instruction(JUPITER)),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.callName).isEqualTo(UNKNOWN_PROGRAM)
        }

        @Test
        fun `GIVEN a memo whose parsed text is no object WHEN of THEN the instruction is read without a type`() {
            // Arrange
            val tx = transaction(
                accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
                instructions = listOf(
                    instruction(SolanaPrograms.MEMO, program = "spl-memo", parsed = "\"Auto-Claim\""),
                ),
            )

            // Act
            val actual = SolanaWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.steps.single().type).isNull()
            assertThat(actual.callName).isEqualTo("spl-memo")
        }
    }
}