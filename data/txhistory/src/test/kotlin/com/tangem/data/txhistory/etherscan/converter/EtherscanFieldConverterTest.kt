package com.tangem.data.txhistory.etherscan.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.network.TxInfo.TransactionStatus
import com.tangem.domain.txhistory.models.EtherscanTransaction.Reputation
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class EtherscanFieldConverterTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IsOutgoing {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a sender WHEN isOutgoing THEN true only for the address itself`(model: Case<String, Boolean>) {
            // Act
            val actual = EtherscanFieldConverter.isOutgoing(from = model.input, address = ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            Case(input = ADDRESS, expected = true),
            Case(input = ADDRESS.uppercase(), expected = true),
            Case(input = OTHER, expected = false),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToCallStatus {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN error flag, receipt status and confirmations WHEN toCallStatus THEN the receipt settles it`(
            model: Case<StatusInput, TransactionStatus>,
        ) {
            // Act
            val actual = EtherscanFieldConverter.toCallStatus(
                isError = model.input.isError,
                txReceiptStatus = model.input.txReceiptStatus,
                confirmations = model.input.confirmations,
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            Case(
                input = StatusInput(isError = "1", txReceiptStatus = "0", confirmations = "5"),
                expected = TransactionStatus.Failed,
            ),
            Case(
                input = StatusInput(isError = "1", txReceiptStatus = "1", confirmations = "5"),
                expected = TransactionStatus.Failed,
            ),
            Case(
                input = StatusInput(isError = "0", txReceiptStatus = "1", confirmations = "0"),
                expected = TransactionStatus.Confirmed,
            ),
            Case(
                input = StatusInput(isError = "0", txReceiptStatus = "1", confirmations = "12"),
                expected = TransactionStatus.Confirmed,
            ),
            Case(
                input = StatusInput(isError = "0", txReceiptStatus = "", confirmations = "12"),
                expected = TransactionStatus.Confirmed,
            ),
            Case(
                input = StatusInput(isError = "0", txReceiptStatus = "", confirmations = "0"),
                expected = TransactionStatus.Unconfirmed,
            ),
            Case(
                input = StatusInput(isError = null, txReceiptStatus = null, confirmations = "n/a"),
                expected = TransactionStatus.Unconfirmed,
            ),
            Case(
                input = StatusInput(isError = null, txReceiptStatus = null, confirmations = "3"),
                expected = TransactionStatus.Confirmed,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToReputation {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a reputation code WHEN toReputation THEN the matching reputation`(model: Case<String?, Reputation?>) {
            // Act
            val actual = EtherscanFieldConverter.toReputation(model.input)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            Case(input = "0", expected = Reputation.Unknown),
            Case(input = "1", expected = Reputation.Neutral),
            Case(input = "2", expected = Reputation.Unsafe),
            Case(input = "9", expected = null),
            Case(input = null, expected = null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToMethodId {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a selector and an input WHEN toMethodId THEN a lowercase selector with 0x or null`(
            model: Case<Pair<String?, String>, String?>,
        ) {
            // Act
            val actual = EtherscanFieldConverter.toMethodId(methodId = model.input.first, input = model.input.second)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            Case(input = "0xA9059CBB" to "0x", expected = "0xa9059cbb"),
            Case(input = "a9059cbb" to "0x", expected = "0xa9059cbb"),
            Case(input = "" to "0x2E1A7D4D0000000000000000", expected = "0x2e1a7d4d"),
            Case(input = null to "deprecated", expected = null),
            Case(input = "0x" to "0x", expected = null),
            Case(input = "0x1234" to "0x", expected = null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToCallData {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an input WHEN toCallData THEN null for an empty or a deprecated one`(model: Case<String, String?>) {
            // Act
            val actual = EtherscanFieldConverter.toCallData(model.input)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            Case(input = "0x", expected = null),
            Case(input = "", expected = null),
            Case(input = "deprecated", expected = null),
            Case(input = "0x095ea7b3", expected = "0x095ea7b3"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToPaidFee {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN gas and extra fees WHEN toPaidFee THEN the exact fee or the gas with the L1 part`(
            model: Case<FeeInput, BigDecimal?>,
        ) {
            // Act
            val actual = EtherscanFieldConverter.toPaidFee(
                gasUsed = model.input.gasUsed,
                gasPrice = model.input.gasPrice,
                l1FeesPaid = model.input.l1FeesPaid,
                fee = model.input.fee,
                decimals = DECIMALS,
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            Case(
                input = FeeInput(gasUsed = "21000", gasPrice = "1000000000", l1FeesPaid = null, fee = null),
                expected = BigDecimal("21000000000000").movePointLeft(DECIMALS),
            ),
            Case(
                input = FeeInput(gasUsed = "21000", gasPrice = "1000000000", l1FeesPaid = "7", fee = null),
                expected = BigDecimal("21000000000007").movePointLeft(DECIMALS),
            ),
            Case(
                input = FeeInput(gasUsed = "21000", gasPrice = "1000000000", l1FeesPaid = "7", fee = "9"),
                expected = BigDecimal("9").movePointLeft(DECIMALS),
            ),
            Case(
                input = FeeInput(gasUsed = "n/a", gasPrice = "1000000000", l1FeesPaid = null, fee = null),
                expected = null,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToInternalType {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a type and a call type WHEN toInternalType THEN a delegatecall is told from a call`(
            model: Case<Pair<String, String?>, String>,
        ) {
            // Act
            val actual = EtherscanFieldConverter.toInternalType(type = model.input.first, callType = model.input.second)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            Case(input = "call" to "delegatecall", expected = "delegatecall"),
            Case(input = "call" to null, expected = "call"),
            Case(input = "call" to "", expected = "call"),
            Case(input = "create" to "create2", expected = "create"),
        )
    }

    data class Case<I, O>(val input: I, val expected: O)

    data class FeeInput(val gasUsed: String, val gasPrice: String, val l1FeesPaid: String?, val fee: String?)

    data class StatusInput(val isError: String?, val txReceiptStatus: String?, val confirmations: String?)

    private companion object {
        const val DECIMALS = 18
        const val ADDRESS = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
        const val OTHER = "0x2c6e7c809ac1adf71c6dd0d67d488d2938eff69a"
    }
}