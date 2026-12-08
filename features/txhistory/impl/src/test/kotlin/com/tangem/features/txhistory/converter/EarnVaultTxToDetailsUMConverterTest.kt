package com.tangem.features.txhistory.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.Content.Status
import com.tangem.core.ui.components.transactions.state.TxIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_down_20
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_20
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.SdkAmount
import com.tangem.domain.models.network.TxInfo.TransactionType
import com.tangem.domain.txhistory.model.EarnVaultOperation
import com.tangem.domain.txhistory.model.EarnVaultTx
import com.tangem.domain.txhistory.model.OnChainTx
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.features.txhistory.impl.R
import com.tangem.test.mock.earn.MockEarnVault
import com.tangem.utils.StringsSigns
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Test
import java.math.BigDecimal

/** Dates are formatted with [headerSubtitle]: the literal depends on the JVM's time zone and locale. */
internal class EarnVaultTxToDetailsUMConverterTest : TxDetailsConverterTestBase() {

    private val converter by lazy { createConverter(currency) }

    private val marketToken by lazy {
        mockCurrencyFactory.createToken(blockchain = Blockchain.Ethereum, symbol = "USDC", decimals = 6)
    }

    private fun createConverter(viewed: CryptoCurrency) =
        EarnVaultTxToDetailsUMConverter(
            currency = viewed,
            menu = persistentListOf(),
            isBalanceHidden = false,
            fiatConversion = FiatConversion.NONE,
        )

    @Test
    fun `GIVEN completed deposit WHEN convert THEN the card shows what the history row shows`() {
        // Arrange
        val vaultTx = vaultTx(type = EarnVaultOperation.Type.DEPOSIT, status = EarnVaultOperation.Status.COMPLETED)

        // Act
        val result = converter.convert(vaultTx)

        // Assert
        val expected = expectedUM(
            icon = TxIcon.Vector(Icons.ic_arrow_up_20),
            status = Status.Confirmed,
            title = resourceReference(R.string.transaction_history_deposited),
            amount = "− 1.50 ETH",
        )
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun `GIVEN submitted deposit WHEN convert THEN pending title`() {
        // Arrange
        val vaultTx = vaultTx(type = EarnVaultOperation.Type.DEPOSIT, status = EarnVaultOperation.Status.SUBMITTED)

        // Act
        val result = converter.convert(vaultTx)

        // Assert
        val expected = expectedUM(
            icon = TxIcon.Vector(Icons.ic_arrow_up_20),
            status = Status.Unconfirmed,
            title = resourceReference(R.string.common_depositing),
            amount = "− 1.50 ETH",
        )
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun `GIVEN completed withdrawal with a received amount WHEN convert THEN incoming received amount`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.WITHDRAW,
            status = EarnVaultOperation.Status.COMPLETED,
            receivedAmount = BigDecimal("1.4"),
        )

        // Act
        val result = converter.convert(vaultTx)

        // Assert
        val expected = expectedUM(
            icon = TxIcon.Vector(Icons.ic_arrow_down_20),
            status = Status.Confirmed,
            title = resourceReference(R.string.transaction_history_withdrawn),
            amount = "+ 1.40 ETH",
        )
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun `GIVEN failed deposit WHEN convert THEN failed amount without a sign`() {
        // Arrange
        val vaultTx = vaultTx(type = EarnVaultOperation.Type.DEPOSIT, status = EarnVaultOperation.Status.FAILED)

        // Act
        val result = converter.convert(vaultTx)

        // Assert
        val expected = expectedUM(
            icon = TxIcon.Vector(Icons.ic_arrow_up_20),
            status = Status.Failed,
            title = resourceReference(R.string.transaction_history_status_deposit_failed),
            amount = "1.50 ETH",
            isFailed = true,
        )
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun `GIVEN withdrawal in progress with an expected time WHEN convert THEN the expected time is shown`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.WITHDRAW,
            status = EarnVaultOperation.Status.WITHDRAWAL_IN_PROGRESS,
            expectedByMillis = EXPECTED_BY,
        )

        // Act
        val result = converter.convert(vaultTx)

        // Assert
        val expected = expectedUM(
            icon = TxIcon.Vector(Icons.ic_arrow_down_20),
            status = Status.Unconfirmed,
            title = resourceReference(R.string.transaction_history_withdrawal_in_progress),
            amount = "+ 1.50 ETH",
            label = resourceReference(R.string.transaction_history_expected_by, wrappedList(headerSubtitle(EXPECTED_BY))),
        )
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun `GIVEN instant withdrawal in progress with an expected time WHEN convert THEN no expected time`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.WITHDRAW,
            status = EarnVaultOperation.Status.WITHDRAWAL_IN_PROGRESS,
            expectedByMillis = EXPECTED_BY,
            isQueued = false,
        )

        // Act
        val result = converter.convert(vaultTx)

        // Assert
        val expected = expectedUM(
            icon = TxIcon.Vector(Icons.ic_arrow_down_20),
            status = Status.Unconfirmed,
            title = resourceReference(R.string.transaction_history_withdrawal_in_progress),
            amount = "+ 1.50 ETH",
        )
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun `GIVEN completed withdrawal with an expected time WHEN convert THEN no expected time`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.WITHDRAW,
            status = EarnVaultOperation.Status.COMPLETED,
            expectedByMillis = EXPECTED_BY,
        )

        // Act
        val result = converter.convert(vaultTx)

        // Assert
        val expected = expectedUM(
            icon = TxIcon.Vector(Icons.ic_arrow_down_20),
            status = Status.Confirmed,
            title = resourceReference(R.string.transaction_history_withdrawn),
            amount = "+ 1.50 ETH",
        )
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun `GIVEN two legs with fees WHEN convert THEN the network fee is their sum`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.DEPOSIT,
            status = EarnVaultOperation.Status.COMPLETED,
            legs = listOf(
                leg(hash = TX_HASH, fee = BigDecimal("0.001")),
                leg(hash = APPROVE_HASH, fee = BigDecimal("0.002")),
            ),
        )

        // Act
        val rows = converter.convert(vaultTx).rows

        // Assert
        assertThat(rows).containsExactly(feeRow("0.003 ETH"))
    }

    @Test
    fun `GIVEN legs where only one fee is known WHEN convert THEN the network fee is the known one`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.DEPOSIT,
            status = EarnVaultOperation.Status.COMPLETED,
            legs = listOf(leg(hash = TX_HASH, fee = BigDecimal("0.001")), leg(hash = APPROVE_HASH, fee = null)),
        )

        // Act
        val rows = converter.convert(vaultTx).rows

        // Assert
        assertThat(rows).containsExactly(feeRow("0.001 ETH"))
    }

    @Test
    fun `GIVEN two rows of one transaction among the legs WHEN convert THEN its fee is counted once`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.DEPOSIT,
            status = EarnVaultOperation.Status.COMPLETED,
            legs = listOf(
                leg(hash = TX_HASH, fee = BigDecimal("0.001")),
                leg(hash = TX_HASH, fee = BigDecimal("0.001"), type = TransactionType.UnknownOperation),
            ),
        )

        // Act
        val rows = converter.convert(vaultTx).rows

        // Assert
        assertThat(rows).containsExactly(feeRow("0.001 ETH"))
    }

    @Test
    fun `GIVEN a sibling row without a fee listed first WHEN convert THEN the known fee of that hash is used`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.DEPOSIT,
            status = EarnVaultOperation.Status.COMPLETED,
            legs = listOf(
                leg(hash = TX_HASH, fee = null, type = TransactionType.UnknownOperation),
                leg(hash = TX_HASH, fee = BigDecimal("0.001")),
            ),
        )

        // Act
        val rows = converter.convert(vaultTx).rows

        // Assert
        assertThat(rows).containsExactly(feeRow("0.001 ETH"))
    }

    @Test
    fun `GIVEN legs whose fees sum to zero WHEN convert THEN no fee row`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.DEPOSIT,
            status = EarnVaultOperation.Status.COMPLETED,
            legs = listOf(leg(hash = TX_HASH, fee = BigDecimal.ZERO)),
        )

        // Act
        val rows = converter.convert(vaultTx).rows

        // Assert
        assertThat(rows).isEmpty()
    }

    @Test
    fun `GIVEN no legs WHEN convert THEN no fee row`() {
        // Arrange
        val vaultTx = vaultTx(type = EarnVaultOperation.Type.DEPOSIT, status = EarnVaultOperation.Status.SUBMITTED)

        // Act
        val rows = converter.convert(vaultTx).rows

        // Assert
        assertThat(rows).isEmpty()
    }

    @Test
    fun `GIVEN settlement leg sent by the keeper WHEN convert THEN its fee is not counted`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.WITHDRAW,
            status = EarnVaultOperation.Status.COMPLETED,
            settlementTxHash = SETTLEMENT_HASH,
            legs = listOf(
                leg(hash = TX_HASH, fee = BigDecimal("0.001")),
                leg(hash = SETTLEMENT_HASH, fee = BigDecimal("0.004"), isOutgoing = false),
            ),
        )

        // Act
        val rows = converter.convert(vaultTx).rows

        // Assert
        assertThat(rows).containsExactly(feeRow("0.001${StringsSigns.NON_BREAKING_SPACE}ETH"))
    }

    @Test
    fun `GIVEN only legs sent by others WHEN convert THEN no fee row`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.WITHDRAW,
            status = EarnVaultOperation.Status.COMPLETED,
            settlementTxHash = SETTLEMENT_HASH,
            legs = listOf(leg(hash = SETTLEMENT_HASH, fee = BigDecimal("0.004"), isOutgoing = false)),
        )

        // Act
        val rows = converter.convert(vaultTx).rows

        // Assert
        assertThat(rows).isEmpty()
    }

    @Test
    fun `GIVEN gasless fee among legs WHEN convert THEN the fee is the gasless amount, not the relayer gas`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.DEPOSIT,
            status = EarnVaultOperation.Status.COMPLETED,
            legs = listOf(
                leg(hash = TX_HASH, fee = BigDecimal("0.004")),
                leg(
                    hash = TX_HASH,
                    fee = BigDecimal("0.004"),
                    type = TransactionType.GaslessFee,
                    amount = BigDecimal("0.0005"),
                ),
            ),
        )

        // Act
        val rows = converter.convert(vaultTx).rows

        // Assert
        assertThat(rows).containsExactly(feeRow("0.0005${StringsSigns.NON_BREAKING_SPACE}ETH"))
    }

    @Test
    fun `GIVEN redeem leg incoming in a token market history WHEN convert THEN the user's fee is counted`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.WITHDRAW,
            status = EarnVaultOperation.Status.COMPLETED,
            legs = listOf(leg(hash = TX_HASH, fee = BigDecimal("0.001"), isOutgoing = false)),
        )

        // Act
        val rows = createConverter(marketToken).convert(vaultTx).rows

        // Assert
        assertThat(rows).containsExactly(feeRow("0.001${StringsSigns.NON_BREAKING_SPACE}ETH"))
    }

    @Test
    fun `GIVEN settlement leg in a token market history WHEN convert THEN its fee is not counted`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.WITHDRAW,
            status = EarnVaultOperation.Status.COMPLETED,
            settlementTxHash = SETTLEMENT_HASH,
            legs = listOf(leg(hash = SETTLEMENT_HASH, fee = BigDecimal("0.004"), isOutgoing = false)),
        )

        // Act
        val rows = createConverter(marketToken).convert(vaultTx).rows

        // Assert
        assertThat(rows).isEmpty()
    }

    @Test
    fun `GIVEN main transaction sent by a relayer in coin history WHEN convert THEN its gas is not the user's fee`() {
        // Arrange
        val vaultTx = vaultTx(
            type = EarnVaultOperation.Type.WITHDRAW,
            status = EarnVaultOperation.Status.COMPLETED,
            legs = listOf(leg(hash = TX_HASH, fee = BigDecimal("0.004"), isOutgoing = false)),
        )

        // Act
        val rows = converter.convert(vaultTx).rows

        // Assert
        assertThat(rows).isEmpty()
    }

    @Suppress("LongParameterList")
    private fun expectedUM(
        icon: TxIcon,
        status: Status,
        title: TextReference,
        amount: String,
        isFailed: Boolean = false,
        label: TextReference? = null,
        rows: ImmutableList<TxHistoryDetailsUM.InfoRowUM> = persistentListOf(),
    ) = TxHistoryDetailsUM.SingleAsset(
        header = TxHistoryDetailsUM.HeaderUM(
            icon = icon,
            status = status,
            title = title,
            subtitle = headerSubtitle(SUBMITTED_AT),
            menu = persistentListOf(),
        ),
        isBalanceHidden = false,
        amountBlock = TxHistoryDetailsUM.AmountBlockUM(
            icon = TxHistoryDetailsUM.AmountIconUM.Single(CryptoCurrencyToIconStateConverter().convert(currency)),
            amount = stringReference(amount),
            label = label,
            isFailed = isFailed,
        ),
        counterparty = null,
        rows = rows,
    )

    private fun feeRow(value: String) = TxHistoryDetailsUM.InfoRowUM(
        label = resourceReference(R.string.common_network_fee_title),
        value = stringReference(value),
        isValueHideable = true,
    )

    private fun leg(
        hash: String,
        fee: BigDecimal?,
        type: TransactionType = TransactionType.Transfer,
        isOutgoing: Boolean = true,
        amount: BigDecimal = BigDecimal("1.5"),
    ) = OnChainTx.BSDK(
        txInfo(
            type = type,
            isOutgoing = isOutgoing,
            amount = amount,
            fee = fee?.let { SdkAmount(currencySymbol = "ETH", value = it, decimals = 18) },
            txHash = hash,
        ),
    )

    private fun vaultTx(
        type: EarnVaultOperation.Type,
        status: EarnVaultOperation.Status,
        receivedAmount: BigDecimal? = null,
        expectedByMillis: Long? = null,
        isQueued: Boolean = expectedByMillis != null,
        settlementTxHash: String? = null,
        legs: List<OnChainTx.BSDK> = emptyList(),
    ) = EarnVaultTx(
        operation = MockEarnVault.createEarnVaultOperation(
            type = type,
            status = status,
            amount = BigDecimal("1.5"),
            receivedAmount = receivedAmount,
            txHash = TX_HASH,
            stepTxHashes = listOf(APPROVE_HASH),
            settlementTxHash = settlementTxHash,
            isQueued = isQueued,
            submittedAtMillis = SUBMITTED_AT,
            expectedByMillis = expectedByMillis,
        ),
        isIncoming = type != EarnVaultOperation.Type.DEPOSIT,
        legs = legs,
    )

    private companion object {
        const val APPROVE_HASH = "0xapprove"
        const val SETTLEMENT_HASH = "0xsettlement"
        const val SUBMITTED_AT = 1_700_000_000_000L
        const val EXPECTED_BY = 1_700_259_200_000L
    }
}