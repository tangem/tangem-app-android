package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures
import com.tangem.data.txhistory.dump.DumpFixtures
import com.tangem.data.txhistory.type.coinAmount
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BlockpitFailedBlockBookTest {

    private val ethereum = DumpFixtures.coin(Blockchain.Ethereum)
    private val converter = BlockpitRowConverter(ethereum, "Test", ADDRESS)
    private val type = TxType.ContractCall(methodId = METHOD_ID, methodName = null)
    private val feeType = TxFeeType.Network(coinAmount(ethereum, BigDecimal(FEE)))

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a failed transaction with transfers of the address WHEN the row is made THEN only the fee is written`(
        model: FailedModel,
    ) {
        // Arrange
        val transaction = transaction(TxInfo.TransactionStatus.Failed, model)

        // Act
        val actual = rowOf(transaction)

        // Assert
        assertThat(actual).isEqualTo(Columns(label = "Fee", outgoing = "$FEE ETH", incoming = ""))
    }

    @Test
    fun `GIVEN the same transfers in a successful transaction WHEN the row is made THEN they are the columns`() {
        // Arrange
        val transaction = transaction(TxInfo.TransactionStatus.Confirmed, FailedModel(internalAmount = INTERNAL_AMOUNT))

        // Act
        val actual = rowOf(transaction)

        // Assert
        assertThat(actual).isEqualTo(Columns(label = "Deposit", outgoing = "", incoming = "$INTERNAL_AMOUNT ETH"))
    }

    private fun transaction(status: TxInfo.TransactionStatus, model: FailedModel) = BlockBookModelFixtures.transaction(
        fee = FEE,
        inputs = listOf(BlockBookModelFixtures.input(ADDRESS)),
        outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
        internalTransfers = listOfNotNull(
            model.internalAmount?.let { BlockBookModelFixtures.internalTransfer(CONTRACT, ADDRESS, it, ADDRESS) },
        ),
        tokenTransfers = listOfNotNull(
            model.tokenAmount?.let {
                BlockBookModelFixtures.tokenTransfer(CONTRACT, ADDRESS, amount = it, address = ADDRESS)
            },
        ),
        call = BlockBookModelFixtures.call(status = status, methodId = METHOD_ID),
    )

    private fun rowOf(transaction: BlockBookTransaction): Columns {
        val row = converter.convert(
            info = BlockpitInfo.of(transaction, ADDRESS, ethereum),
            type = type,
            feeType = feeType,
            source = BlockpitSource.blockBook(transaction, ADDRESS),
        ).single()

        return Columns(
            label = row.label,
            outgoing = listOf(row.outgoingAmount, row.outgoingAsset).filter(String::isNotEmpty).joinToString(" "),
            incoming = listOf(row.incomingAmount, row.incomingAsset).filter(String::isNotEmpty).joinToString(" "),
        )
    }

    private fun provideTestModels() = listOf(
        FailedModel(internalAmount = INTERNAL_AMOUNT),
        FailedModel(tokenAmount = "5"),
        FailedModel(internalAmount = INTERNAL_AMOUNT, tokenAmount = "5"),
    )

    data class FailedModel(val internalAmount: String? = null, val tokenAmount: String? = null)

    private data class Columns(val label: String, val outgoing: String, val incoming: String)

    private companion object {
        const val ADDRESS = "0x35D71a34c30f618B333786Af4316c19161b261d2"
        const val CONTRACT = "0x4c09BC47db288F998b33CD63BCc1b6ddCCe13F33"
        const val METHOD_ID = "0xac9650d8"
        const val FEE = "0.001233856060892648"
        const val INTERNAL_AMOUNT = "0.012981915712196182"
    }
}