package com.tangem.data.txhistory.type

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class TransferNettingTest {

    private val coin: CryptoCurrency = coinAmount().currency

    @Nested
    inner class NetTransfer {

        @Test
        fun `GIVEN several incoming movements from one address WHEN net THEN their sum comes in from it`() {
            // Arrange
            val movements = listOf(movement("3", isOutgoing = false, ALICE), movement("2", isOutgoing = false, ALICE))

            // Act
            val actual = netTransfer(coin, movements)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(value = BigDecimal("5")), isOutgoing = false, counterparty = ALICE),
            )
        }

        @Test
        fun `GIVEN outgoing movements to two addresses WHEN net THEN their sum goes out and no counterparty`() {
            // Arrange
            val movements = listOf(movement("3", isOutgoing = true, ALICE), movement("2", isOutgoing = true, BOB))

            // Act
            val actual = netTransfer(coin, movements)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(value = BigDecimal("5")), isOutgoing = true, counterparty = null),
            )
        }

        @Test
        fun `GIVEN what went out and partly came back WHEN net THEN the rest goes out to the same address`() {
            // Arrange
            val movements = listOf(movement("5", isOutgoing = true, ALICE), movement("3", isOutgoing = false, ALICE))

            // Act
            val actual = netTransfer(coin, movements)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(value = BigDecimal("2")), isOutgoing = true, counterparty = ALICE),
            )
        }

        @Test
        fun `GIVEN a movement of the other direction WHEN net THEN its address is not the counterparty`() {
            // Arrange
            val movements = listOf(movement("5", isOutgoing = true, ALICE), movement("3", isOutgoing = false, BOB))

            // Act
            val actual = netTransfer(coin, movements)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(value = BigDecimal("2")), isOutgoing = true, counterparty = ALICE),
            )
        }

        @Test
        fun `GIVEN counterparties that differ in case only WHEN net THEN it is one address, the first one`() {
            // Arrange
            val movements = listOf(
                movement("1", isOutgoing = false, ALICE.uppercase().replaceFirst("0X", "0x")),
                movement("1", isOutgoing = false, ALICE),
            )

            // Act
            val actual = netTransfer(coin, movements)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(
                    amount = coinAmount(value = BigDecimal("2")),
                    isOutgoing = false,
                    counterparty = ALICE.uppercase().replaceFirst("0X", "0x"),
                ),
            )
        }

        @Test
        fun `GIVEN a movement with no address next to one with an address WHEN net THEN no counterparty`() {
            // Arrange
            val movements = listOf(movement("1", isOutgoing = false, null), movement("1", isOutgoing = false, ALICE))

            // Act
            val actual = netTransfer(coin, movements)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(value = BigDecimal("2")), isOutgoing = false, counterparty = null),
            )
        }

        @Nested
        @TestInstance(TestInstance.Lifecycle.PER_CLASS)
        inner class Direction {

            @ParameterizedTest
            @ProvideTestModels
            fun `GIVEN movements WHEN net THEN the sign of the net is the direction`(model: DirectionModel) {
                // Act
                val actual = netTransfer(coin, model.movements)

                // Assert
                assertThat(actual).isEqualTo(model.expected)
            }

            private fun provideTestModels() = listOf(
                DirectionModel(
                    movements = listOf(movement("4", isOutgoing = false, ALICE), movement("1", isOutgoing = true, BOB)),
                    expected = transfer(amount = "3", isOutgoing = false, counterparty = ALICE),
                ),
                DirectionModel(
                    movements = listOf(movement("1", isOutgoing = false, ALICE), movement("4", isOutgoing = true, BOB)),
                    expected = transfer(amount = "3", isOutgoing = true, counterparty = BOB),
                ),
                DirectionModel(
                    movements = listOf(movement("2", isOutgoing = true, ALICE), movement("2", isOutgoing = false, BOB)),
                    expected = transfer(amount = "0", isOutgoing = true, counterparty = ALICE),
                ),
                DirectionModel(
                    movements = listOf(movement("2", isOutgoing = false, BOB), movement("2", isOutgoing = true, ALICE)),
                    expected = transfer(amount = "0", isOutgoing = false, counterparty = BOB),
                ),
            )
        }
    }

    @Nested
    inner class ToTransferOrNull {

        @Test
        fun `GIVEN no legs WHEN toTransferOrNull THEN no transfer`() {
            // Act
            val actual = emptyList<Leg>().toTransferOrNull()

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN legs of the coin and of a token WHEN toTransferOrNull THEN no transfer`() {
            // Arrange
            val legs = listOf(leg(coin, "1", isOutgoing = true, ALICE), leg(token(), "1", isOutgoing = false, BOB))

            // Act
            val actual = legs.toTransferOrNull()

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN legs of two tokens WHEN toTransferOrNull THEN no transfer`() {
            // Arrange
            val legs = listOf(
                leg(token(), "1", isOutgoing = true, ALICE),
                leg(token(contract = OTHER_CONTRACT, symbol = "DAI"), "1", isOutgoing = true, ALICE),
            )

            // Act
            val actual = legs.toTransferOrNull()

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN an outgoing leg WHEN toTransferOrNull THEN the transfer goes to where the leg went`() {
            // Arrange
            val legs = listOf(leg(coin, "4", isOutgoing = true, counterparty = ALICE))

            // Act
            val actual = legs.toTransferOrNull()

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(value = BigDecimal("4")), isOutgoing = true, counterparty = ALICE),
            )
        }

        @Test
        fun `GIVEN an incoming leg WHEN toTransferOrNull THEN the transfer comes from where the leg came from`() {
            // Arrange
            val legs = listOf(leg(coin, "4", isOutgoing = false, counterparty = BOB))

            // Act
            val actual = legs.toTransferOrNull()

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(value = BigDecimal("4")), isOutgoing = false, counterparty = BOB),
            )
        }

        @Test
        fun `GIVEN legs of one token WHEN toTransferOrNull THEN the net of them in that token`() {
            // Arrange
            val legs = listOf(
                leg(token(), "3", isOutgoing = true, counterparty = ALICE),
                leg(token(), "1", isOutgoing = false, counterparty = ALICE),
                leg(token(), "5", isOutgoing = true, counterparty = ALICE),
            )

            // Act
            val actual = legs.toTransferOrNull()

            // Assert
            assertThat(actual).isEqualTo(
                transferType(tokenAmount(token(), BigDecimal("7")), isOutgoing = true, counterparty = ALICE),
            )
        }

        @Test
        fun `GIVEN legs of one token written in two cases WHEN toTransferOrNull THEN they are one asset`() {
            // Arrange
            val legs = listOf(
                leg(token(contract = CONTRACT), "3", isOutgoing = false, counterparty = ALICE),
                leg(token(contract = CONTRACT.uppercase().replaceFirst("0X", "0x")), "1", isOutgoing = false, ALICE),
            )

            // Act
            val actual = legs.toTransferOrNull()

            // Assert
            assertThat(actual).isEqualTo(
                transferType(tokenAmount(token(), BigDecimal("4")), isOutgoing = false, counterparty = ALICE),
            )
        }

        @Test
        fun `GIVEN a leg with no address on the other side WHEN toTransferOrNull THEN no counterparty`() {
            // Arrange
            val legs = listOf(leg(coin, "1", isOutgoing = true, counterparty = null))

            // Act
            val actual = legs.toTransferOrNull()

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(value = BigDecimal("1")), isOutgoing = true, counterparty = null),
            )
        }
    }

    @Nested
    inner class WithDirection {

        @Test
        fun `GIVEN an outgoing transfer WHEN asked through the interface THEN it is outgoing`() {
            // Arrange
            val type: TxType = transferType(isOutgoing = true)

            // Act
            val actual = (type as TxType.WithDirection).isOutgoing

            // Assert
            assertThat(actual).isTrue()
        }

        @Test
        fun `GIVEN an incoming transfer WHEN asked through the interface THEN it is not outgoing`() {
            // Arrange
            val type: TxType = transferType(isOutgoing = false)

            // Act
            val actual = (type as TxType.WithDirection).isOutgoing

            // Assert
            assertThat(actual).isFalse()
        }
    }

    data class DirectionModel(val movements: List<Movement>, val expected: TxType.Transfer)

    private fun transfer(amount: String, isOutgoing: Boolean, counterparty: String?) =
        transferType(coinAmount(value = BigDecimal(amount)), isOutgoing, counterparty)

    private fun token(contract: String = CONTRACT, symbol: String = "TKN") =
        customToken(contractAddress = contract, symbol = symbol)

    private fun leg(currency: CryptoCurrency, value: String, isOutgoing: Boolean, counterparty: String?) = Leg(
        from = if (isOutgoing) ME else counterparty.orEmpty(),
        to = if (isOutgoing) counterparty else ME,
        currency = currency,
        value = BigDecimal(value),
        isOutgoing = isOutgoing,
    )

    private fun movement(value: String, isOutgoing: Boolean, counterparty: String?) =
        Movement(amount = BigDecimal(value), isOutgoing = isOutgoing, counterparty = counterparty)

    private companion object {
        const val ME = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
        const val ALICE = "0x1111111111111111111111111111111111111111"
        const val BOB = "0x2222222222222222222222222222222222222222"
        const val CONTRACT = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val OTHER_CONTRACT = "0x6b175474e89094c44da98b954eedeac495271d0f"
    }
}