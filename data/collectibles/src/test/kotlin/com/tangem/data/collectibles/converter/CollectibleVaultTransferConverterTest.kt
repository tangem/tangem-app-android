package com.tangem.data.collectibles.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem.AddressType
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem.DestinationType
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem.SourceType
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem.TransactionStatus
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem.TransactionType
import com.tangem.domain.collectibles.models.CollectibleVaultTransfer
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.time.Instant

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectibleVaultTransferConverterTest {

    @Test
    fun `GIVEN an incoming transfer WHEN convert THEN its counterparty is the sender`() {
        // Act
        val actual = CollectibleVaultTransferConverter.convert(createItem(isOutgoing = false))

        // Assert
        assertThat(actual).isEqualTo(createTransfer(isOutgoing = false, counterparty = SENDER))
    }

    @Test
    fun `GIVEN an outgoing transfer WHEN convert THEN its counterparty is the recipient`() {
        // Act
        val actual = CollectibleVaultTransferConverter.convert(createItem(isOutgoing = true))

        // Assert
        assertThat(actual).isEqualTo(createTransfer(isOutgoing = true, counterparty = RECIPIENT))
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a not confirmed transaction WHEN convert THEN it is dropped`(status: TransactionStatus) {
        // Act
        val actual = CollectibleVaultTransferConverter.convert(createItem(status = status))

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN a transaction without an amount WHEN convert THEN it is dropped`() {
        // Act
        val actual = CollectibleVaultTransferConverter.convert(createItem(amount = null))

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN several senders WHEN convert THEN it is dropped`() {
        // Arrange
        val item = createItem(isOutgoing = false).copy(sourceType = SourceType.Multiple(listOf(SENDER, RECIPIENT)))

        // Act
        val actual = CollectibleVaultTransferConverter.convert(item)

        // Assert
        assertThat(actual).isNull()
    }

    private fun provideTestModels() = listOf(TransactionStatus.Failed, TransactionStatus.Unconfirmed)

    private fun createItem(
        isOutgoing: Boolean = false,
        status: TransactionStatus = TransactionStatus.Confirmed,
        amount: BigDecimal? = AMOUNT,
    ) = TransactionHistoryItem(
        txHash = TX_HASH,
        timestamp = OCCURRED_AT.toEpochMilli(),
        isOutgoing = isOutgoing,
        destinationType = DestinationType.Single(AddressType.User(RECIPIENT)),
        sourceType = SourceType.Single(SENDER),
        status = status,
        type = TransactionType.Transfer,
        amount = Amount(Blockchain.Solana).copy(value = amount),
        fee = Amount(Blockchain.Solana),
    )

    private fun createTransfer(isOutgoing: Boolean, counterparty: String) = CollectibleVaultTransfer(
        txHash = TX_HASH,
        occurredAt = OCCURRED_AT,
        isOutgoing = isOutgoing,
        amount = AMOUNT,
        counterpartyAddress = counterparty,
    )

    private companion object {
        const val TX_HASH = "5hashTx"
        const val SENDER = "sender"
        const val RECIPIENT = "recipient"
        val AMOUNT = BigDecimal("12.5")
        val OCCURRED_AT: Instant = Instant.parse("2026-11-26T12:00:00Z")
    }
}