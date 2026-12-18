package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.BTC_ADDRESS
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.BTC_RECIPIENT
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.BTC_SENDER
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.TIME_MILLIS
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.TRON_ADDRESS
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.TRON_OTHER
import com.tangem.data.txhistory.dump.DumpFixtures
import com.tangem.data.txhistory.type.claimRewardsType
import com.tangem.data.txhistory.type.coinAmount
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class BlockpitInfoBlockBookTest {

    private val ethereum = DumpFixtures.coin(Blockchain.Ethereum)
    private val bitcoin = DumpFixtures.coin(Blockchain.Bitcoin)
    private val tron = DumpFixtures.coin(Blockchain.Tron)

    @Nested
    inner class Ethereum {

        @Test
        fun `GIVEN coin sent WHEN of THEN the call is the address's own and the coin goes to the recipient`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                txid = "0xabc",
                value = "1.5",
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(ETH_OTHER, value = "1.5")),
                call = BlockBookModelFixtures.call(),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum)

            // Assert
            assertThat(actual.hash).isEqualTo("0xabc")
            assertThat(actual.timestampMillis).isEqualTo(TIME_MILLIS)
            assertThat(actual.hasCall).isTrue()
            assertThat(actual.isSignedByUs).isTrue()
            assertThat(actual.movements).containsExactly(
                BlockpitMovement("ETH", "", BigDecimal("1.5"), true, true, ETH_OTHER, BlockpitLegSource.Call),
            )
        }

        @Test
        fun `GIVEN a token the app knows WHEN of THEN the app's name goes before the one of the provider`() {
            // Arrange
            val transaction = tokenSent(symbol = "USDt")

            // Act
            val known = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum) { "USDT" }
            val unknown = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum) { null }
            val unnamed = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum) { " " }

            // Assert
            assertThat(known.movements.last().asset).isEqualTo("USDT")
            assertThat(unknown.movements.last().asset).isEqualTo("USDt")
            assertThat(unnamed.movements.last().asset).isEqualTo("USDt")
        }

        private fun tokenSent(symbol: String) = BlockBookModelFixtures.transaction(
            inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
            outputs = listOf(BlockBookModelFixtures.output(ETH_OTHER, value = "0")),
            tokenTransfers = listOf(
                BlockBookModelFixtures.tokenTransfer(
                    from = ETH_ADDRESS,
                    to = ETH_OTHER,
                    amount = "1",
                    address = ETH_ADDRESS,
                    symbol = symbol,
                ),
            ),
            call = BlockBookModelFixtures.call(),
        )

        @Test
        fun `GIVEN coin received WHEN of THEN the coin comes from the sender`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "1",
                inputs = listOf(BlockBookModelFixtures.input(ETH_OTHER)),
                outputs = listOf(BlockBookModelFixtures.output(ETH_ADDRESS.lowercase(), value = "1")),
                call = BlockBookModelFixtures.call(),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum)

            // Assert
            assertThat(actual.isSignedByUs).isFalse()
            assertThat(actual.sender).isEqualTo(ETH_OTHER)
            assertThat(actual.movements.single().isOutgoing).isFalse()
            assertThat(actual.movements.single().counterparty).isEqualTo(ETH_OTHER)
        }

        @Test
        fun `GIVEN a payout by a transaction of others WHEN of THEN it has no call and only its legs move`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "0",
                inputs = listOf(BlockBookModelFixtures.input(ETH_OTHER)),
                outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                tokenTransfers = listOf(
                    BlockBookModelFixtures.tokenTransfer(ETH_OTHER, ETH_ADDRESS, amount = "5", address = ETH_ADDRESS),
                ),
                call = BlockBookModelFixtures.call(methodId = "0xe4457a8a"),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum)

            // Assert
            assertThat(actual.hasCall).isFalse()
            assertThat(actual.methodId).isEqualTo("0xe4457a8a")
            assertThat(actual.sender).isEqualTo(ETH_OTHER)
            assertThat(actual.movements.map { it.source }).containsExactly(BlockpitLegSource.Token)
        }

        @Test
        fun `GIVEN an NFT transfer WHEN of THEN it is no movement`() {
            // Arrange
            val nft = BlockBookModelFixtures.tokenTransfer(ETH_OTHER, ETH_ADDRESS, amount = "1", address = ETH_ADDRESS)
                .copy(standard = "ERC721", amount = null)
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(ETH_OTHER)),
                outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                tokenTransfers = listOf(nft),
                call = BlockBookModelFixtures.call(),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum)

            // Assert
            assertThat(actual.movements).isEmpty()
        }

        @Test
        fun `GIVEN internal and token transfers WHEN of THEN each is a movement of its own kind after the call`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                internalTransfers = listOf(BlockBookModelFixtures.internalTransfer(CONTRACT, ETH_ADDRESS, "2", ETH_ADDRESS)),
                tokenTransfers = listOf(
                    BlockBookModelFixtures.tokenTransfer(ETH_ADDRESS, CONTRACT, amount = "5", address = ETH_ADDRESS),
                ),
                call = BlockBookModelFixtures.call(),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum)

            // Assert
            assertThat(actual.movements.map { it.source to it.isOutgoing }).containsExactly(
                BlockpitLegSource.Call to true,
                BlockpitLegSource.Internal to false,
                BlockpitLegSource.Token to true,
            ).inOrder()
        }

        @Test
        fun `GIVEN a failed transaction WHEN of THEN it is failed and the coin does not move`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "1",
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "1")),
                call = BlockBookModelFixtures.call(status = TxInfo.TransactionStatus.Failed, methodId = "0xa66f42c0"),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum)

            // Assert
            assertThat(actual.isFailed).isTrue()
            assertThat(actual.movements).isEmpty()
        }

        @Test
        fun `GIVEN a contract creation WHEN of THEN it is a creation`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(null, value = "0")),
                call = BlockBookModelFixtures.call(createdContract = CONTRACT),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum)

            // Assert
            assertThat(actual.isContractCreation).isTrue()
        }

        @Test
        fun `GIVEN a transfer to oneself WHEN of THEN nothing moves`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "1",
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(ETH_ADDRESS, value = "1")),
                call = BlockBookModelFixtures.call(),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum)

            // Assert
            assertThat(actual.isSelfTransfer).isTrue()
            assertThat(actual.movements).isEmpty()
        }

        @Test
        fun `GIVEN a token sent to oneself WHEN of THEN nothing moves`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                tokenTransfers = listOf(
                    BlockBookModelFixtures.tokenTransfer(ETH_ADDRESS, ETH_ADDRESS, amount = "5", address = ETH_ADDRESS),
                ),
                call = BlockBookModelFixtures.call(methodId = "0xa9059cbb"),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, ETH_ADDRESS, ethereum)

            // Assert
            assertThat(actual.isSelfTransfer).isTrue()
            assertThat(actual.movements.mapNotNull(BlockpitMovement::toLeg)).isEmpty()
        }

        @Test
        fun `GIVEN names of methods WHEN of THEN only the name of a call with a selector is kept`() {
            // Arrange
            val plain = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(ETH_OTHER, value = "1")),
                call = BlockBookModelFixtures.call(methodName = "Transfer"),
            )
            val named = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                call = BlockBookModelFixtures.call(methodId = "0x7ff36ab5", methodName = "swapExactETHForTokens(uint256)"),
            )

            // Act
            val plainInfo = BlockpitInfo.of(plain, ETH_ADDRESS, ethereum)
            val namedInfo = BlockpitInfo.of(named, ETH_ADDRESS, ethereum)

            // Assert
            assertThat(plainInfo.methodName).isNull()
            assertThat(namedInfo.methodName).isEqualTo("swapExactETHForTokens")
        }
    }

    @Nested
    inner class Tron {

        @Test
        fun `GIVEN a stake WHEN of THEN no coin moves and it is no transfer to oneself`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "2",
                inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(TRON_ADDRESS, value = "2", isOwn = true)),
                call = BlockBookModelFixtures.call(),
                tron = BlockBookModelFixtures.tron(contractType = "FreezeBalanceV2Contract"),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, TRON_ADDRESS, tron)

            // Assert
            assertThat(actual.hasCall).isTrue()
            assertThat(actual.isSelfTransfer).isFalse()
            assertThat(actual.movements).isEmpty()
        }

        @Test
        fun `GIVEN a claim of rewards WHEN of THEN the reward is an incoming movement of the coin`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(null, value = "0")),
                call = BlockBookModelFixtures.call(),
                tron = BlockBookModelFixtures.tron(contractType = "WithdrawBalanceContract", totalFee = "0.246")
                    .copy(claimedVoteReward = BigDecimal("0.173534")),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, TRON_ADDRESS, tron)

            // Assert
            assertThat(actual.movements).containsExactly(
                BlockpitMovement("TRX", "", BigDecimal("0.173534"), false, true, null, BlockpitLegSource.Reward),
            )
        }

        @Test
        fun `GIVEN a claim of rewards WHEN the row is made THEN the reward is in the incoming column`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(null, value = "0")),
                call = BlockBookModelFixtures.call(),
                tron = BlockBookModelFixtures.tron(contractType = "WithdrawBalanceContract", totalFee = "0.246")
                    .copy(claimedVoteReward = BigDecimal("0.173534")),
            )
            val fee = TxFeeType.Network(coinAmount(tron, BigDecimal("0.246")))

            // Act
            val actual = BlockpitRowConverter(tron, "Test", TRON_ADDRESS).convert(
                BlockpitInfo.of(transaction, TRON_ADDRESS, tron),
                claimRewardsType(coinAmount(tron, BigDecimal("0.173534"))),
                fee,
                BlockpitSource.blockBook(transaction, TRON_ADDRESS),
            ).single()

            // Assert
            assertThat(actual.incomingAsset).isEqualTo("TRX")
            assertThat(actual.incomingAmount).isEqualTo("0.173534")
            assertThat(actual.outgoingAsset).isEmpty()
            assertThat(actual.feeAmount).isEqualTo("0.246")
        }

        @Test
        fun `GIVEN a vote WHEN of THEN no coin moves`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(null, value = "0")),
                call = BlockBookModelFixtures.call(),
                tron = BlockBookModelFixtures.tron(
                    contractType = "VoteWitnessContract",
                    votes = listOf(BlockBookTransaction.Tron.Vote("TValidator1", 160)),
                ),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, TRON_ADDRESS, tron)

            // Assert
            assertThat(actual.movements).isEmpty()
        }

        @Test
        fun `GIVEN a transfer WHEN of THEN the coin goes to the recipient`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "3",
                inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(TRON_OTHER, value = "3")),
                call = BlockBookModelFixtures.call(),
                tron = BlockBookModelFixtures.tron(contractType = "TransferContract"),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, TRON_ADDRESS, tron)

            // Assert
            assertThat(actual.movements.single().counterparty).isEqualTo(TRON_OTHER)
            assertThat(actual.movements.single().isOutgoing).isTrue()
        }
    }

    @Nested
    inner class Utxo {

        @Test
        fun `GIVEN bitcoin sent with change WHEN of THEN the coin that left the address goes to the recipient`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                fee = "0.0001",
                inputs = listOf(BlockBookModelFixtures.input(BTC_ADDRESS, value = "1", isOwn = true)),
                outputs = listOf(
                    BlockBookModelFixtures.output(BTC_RECIPIENT, value = "0.3", n = 0),
                    BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.6999", isOwn = true, n = 1),
                ),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, BTC_ADDRESS, bitcoin)

            // Assert
            val movement = actual.movements.single()
            assertThat(actual.hasCall).isTrue()
            assertThat(actual.isSignedByUs).isTrue()
            assertThat(movement.isOutgoing).isTrue()
            assertThat(movement.counterparty).isEqualTo(BTC_RECIPIENT)
            assertThat(movement.source).isEqualTo(BlockpitLegSource.Utxo)
            assertThat(movement.amount).isEquivalentAccordingToCompareTo(BigDecimal("0.3"))
        }

        @Test
        fun `GIVEN several recipients and a script output WHEN of THEN the sum goes to the first address`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                fee = "0.0001",
                inputs = listOf(BlockBookModelFixtures.input(BTC_ADDRESS, value = "1", isOwn = true)),
                outputs = listOf(
                    BlockBookModelFixtures.output("OP_RETURN (0xcb02)", value = "0", n = 0).copy(isAddress = false),
                    BlockBookModelFixtures.output("bc1qfirst", value = "0.2", n = 1),
                    BlockBookModelFixtures.output("bc1qsecond", value = "0.3", n = 2),
                    BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.4999", isOwn = true, n = 3),
                ),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, BTC_ADDRESS, bitcoin)

            // Assert
            assertThat(actual.movements.single().counterparty).isEqualTo("bc1qfirst")
            assertThat(actual.movements.single().amount).isEquivalentAccordingToCompareTo(BigDecimal("0.5"))
        }

        @Test
        fun `GIVEN everything given back to the address WHEN of THEN nothing moves`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                fee = "0.0001",
                inputs = listOf(BlockBookModelFixtures.input(BTC_ADDRESS, value = "1", isOwn = true)),
                outputs = listOf(BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.9999", isOwn = true)),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, BTC_ADDRESS, bitcoin)

            // Assert
            assertThat(actual.isSelfTransfer).isTrue()
            assertThat(actual.movements).isEmpty()
        }

        @Test
        fun `GIVEN somebody else's input too and everything given to the address WHEN of THEN no transfer to itself`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                fee = "0.00000496",
                inputs = listOf(
                    BlockBookModelFixtures.input(BTC_SENDER, value = "0.00004201", n = 0),
                    BlockBookModelFixtures.input(BTC_ADDRESS, value = "0.00001401", isOwn = true, n = 1),
                    BlockBookModelFixtures.input(BTC_ADDRESS, value = "0.00002344", isOwn = true, n = 2),
                ),
                outputs = listOf(BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.00007450", isOwn = true)),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, BTC_ADDRESS, bitcoin)

            // Assert
            assertThat(actual.isSelfTransfer).isFalse()
            assertThat(actual.isSignedByUs).isTrue()
            assertThat(actual.sender).isEqualTo(BTC_SENDER)
        }

        @Test
        fun `GIVEN inputs of other addresses too WHEN of THEN what left the address is its inputs less its outputs`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                fee = "0.0002",
                inputs = listOf(
                    BlockBookModelFixtures.input(BTC_ADDRESS, value = "1", isOwn = true, n = 0),
                    BlockBookModelFixtures.input(BTC_SENDER, value = "2", n = 1),
                ),
                outputs = listOf(BlockBookModelFixtures.output(BTC_RECIPIENT, value = "2.9998")),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, BTC_ADDRESS, bitcoin)

            // Assert
            assertThat(actual.movements.single().amount).isEquivalentAccordingToCompareTo(BigDecimal("1"))
        }

        @Test
        fun `GIVEN bitcoin received WHEN of THEN the coin comes from the first input`() {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(BTC_SENDER, value = "1")),
                outputs = listOf(
                    BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.4", isOwn = true, n = 0),
                    BlockBookModelFixtures.output(BTC_SENDER, value = "0.5999", n = 1),
                ),
            )

            // Act
            val actual = BlockpitInfo.of(transaction, BTC_ADDRESS, bitcoin)

            // Assert
            val movement = actual.movements.single()
            assertThat(actual.isSignedByUs).isFalse()
            assertThat(actual.sender).isEqualTo(BTC_SENDER)
            assertThat(movement.isOutgoing).isFalse()
            assertThat(movement.counterparty).isEqualTo(BTC_SENDER)
            assertThat(movement.amount).isEquivalentAccordingToCompareTo(BigDecimal("0.4"))
        }
    }

    private companion object {
        const val ETH_ADDRESS = "0x35D71a34c30f618B333786Af4316c19161b261d2"
        const val ETH_OTHER = "0x91Df2cFD281f523CB2e95D3617C2705E5EA0aFD7"
        const val CONTRACT = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    }
}