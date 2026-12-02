package com.tangem.domain.txhistory.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.network.TxInfo
import com.tangem.test.mock.earn.MockEarnVault
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class EarnVaultTxTest {

    @Test
    fun `GIVEN main leg loaded WHEN timestampMillis THEN main leg timestamp`() {
        // Arrange
        val tx = createTx(legs = listOf(createLeg(hash = "0xMAIN", timestamp = 500)))

        // Act
        val actual = tx.timestampMillis

        // Assert
        assertThat(actual).isEqualTo(500)
    }

    @Test
    fun `GIVEN only a settlement leg loaded WHEN timestampMillis THEN settlement leg timestamp`() {
        // Arrange
        val tx = createTx(legs = listOf(createLeg(hash = "0xsettle", timestamp = 500)))

        // Act
        val actual = tx.timestampMillis

        // Assert
        assertThat(actual).isEqualTo(500)
    }

    @Test
    fun `GIVEN no legs loaded WHEN timestampMillis THEN submission time`() {
        // Arrange
        val tx = createTx(legs = emptyList())

        // Act
        val actual = tx.timestampMillis

        // Assert
        assertThat(actual).isEqualTo(SUBMITTED_AT)
    }

    @Test
    fun `GIVEN main leg hash differing in case WHEN mainLeg THEN matched`() {
        // Arrange
        val leg = createLeg(hash = "0xmain", timestamp = 500)
        val tx = createTx(legs = listOf(leg))

        // Act
        val actual = tx.mainLeg

        // Assert
        assertThat(actual).isEqualTo(leg)
    }

    @Test
    fun `GIVEN no legs WHEN explorerHash and idToCopy THEN operation hash`() {
        // Arrange
        val tx = createTx(legs = emptyList())

        // Act
        val explorerHash = tx.explorerHash
        val idToCopy = tx.idToCopy

        // Assert
        assertThat(explorerHash).isEqualTo("0xMAIN")
        assertThat(idToCopy).isEqualTo("0xMAIN")
    }

    @Test
    fun `GIVEN main leg loaded WHEN explorerHash THEN leg hash`() {
        // Arrange
        val tx = createTx(legs = listOf(createLeg(hash = "0xmain", timestamp = 500)))

        // Act
        val actual = tx.explorerHash

        // Assert
        assertThat(actual).isEqualTo("0xmain")
    }

    @Test
    fun `GIVEN no operation hash but a loaded leg WHEN explorerHash and idToCopy THEN leg hash`() {
        // Arrange
        val tx = createTx(
            legs = listOf(createLeg(hash = "0xsettle", timestamp = 500)),
            operation = createOperation(txHash = null, settlementTxHash = "0xsettle"),
        )

        // Act
        val explorerHash = tx.explorerHash
        val idToCopy = tx.idToCopy

        // Assert
        assertThat(explorerHash).isEqualTo("0xsettle")
        assertThat(idToCopy).isEqualTo("0xsettle")
    }

    @Test
    fun `GIVEN no hash anywhere WHEN idToCopy THEN empty`() {
        // Arrange
        val tx = createTx(legs = emptyList(), operation = createOperation(txHash = null))

        // Act
        val actual = tx.idToCopy

        // Assert
        assertThat(tx.explorerHash).isNull()
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN all hash sources WHEN hashes THEN main then steps then settlement`() {
        // Arrange
        val operation = createOperation(
            txHash = "0xmain",
            stepTxHashes = listOf("0xs1", "0xs2"),
            settlementTxHash = "0xsettle",
        )

        // Act
        val actual = operation.hashes

        // Assert
        assertThat(actual).containsExactly("0xmain", "0xs1", "0xs2", "0xsettle").inOrder()
    }

    @Test
    fun `GIVEN no hashes WHEN hashes THEN empty`() {
        // Arrange
        val operation = createOperation(txHash = null, settlementTxHash = null)

        // Act
        val actual = operation.hashes

        // Assert
        assertThat(actual).isEmpty()
    }

    private fun createTx(
        legs: List<OnChainTx.BSDK>,
        operation: EarnVaultOperation = createOperation(),
    ) = EarnVaultTx(operation = operation, isIncoming = false, legs = legs)

    private fun createOperation(
        txHash: String? = "0xMAIN",
        stepTxHashes: List<String> = emptyList(),
        settlementTxHash: String? = null,
    ) = MockEarnVault.createEarnVaultOperation(
        txHash = txHash,
        stepTxHashes = stepTxHashes,
        settlementTxHash = settlementTxHash,
        submittedAtMillis = SUBMITTED_AT,
    )

    private fun createLeg(hash: String, timestamp: Long) = OnChainTx.BSDK(
        TxInfo.Single(
            txHash = hash,
            timestampInMillis = timestamp,
            isOutgoing = true,
            destinationType = TxInfo.DestinationType.Single(TxInfo.AddressType.User("addr")),
            sourceType = TxInfo.SourceType.Single("addr"),
            interactionAddressType = null,
            status = TxInfo.TransactionStatus.Confirmed,
            type = TxInfo.TransactionType.Transfer,
            amount = BigDecimal.ONE,
        ),
    )

    private companion object {
        const val SUBMITTED_AT = 100L
    }
}