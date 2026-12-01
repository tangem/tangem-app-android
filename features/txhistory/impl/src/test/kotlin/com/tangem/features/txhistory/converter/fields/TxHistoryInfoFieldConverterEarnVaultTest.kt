package com.tangem.features.txhistory.converter.fields

import android.text.format.DateFormat
import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.core.ui.components.transactions.state.TransactionItemUM
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.Content.Status
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.ContentSubtitle
import com.tangem.core.ui.components.transactions.state.TxIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_down_20
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_20
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.model.EarnVaultOperation.Status as OpStatus
import com.tangem.domain.txhistory.model.EarnVaultOperation.Type as OpType
import com.tangem.domain.txhistory.model.EarnVaultTx
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.features.txhistory.converter.headerSubtitle
import com.tangem.features.txhistory.impl.R
import com.tangem.features.txhistory.model.TxHistoryLookupContext
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.earn.MockEarnVault
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TxHistoryInfoFieldConverterEarnVaultTest {

    private val onRowClick: (TxHistoryInfo) -> Unit = mockk(relaxed = true)
    private val currency: CryptoCurrency = MockCryptoCurrencyFactory().ethereum

    private val converter = TxHistoryInfoFieldConverter(
        currency = currency,
        onRowClick = onRowClick,
        lookup = TxHistoryLookupContext(
            ownAccountByNetwork = emptyMap(),
            isAccountsModeEnabled = false,
            walletInfoById = emptyMap(),
        ),
    )

    @BeforeAll
    fun mockDateFormat() {
        // The "Expected by" subtitle formats its date via DateFormat.getBestDateTimePattern, an Android stub on the JVM.
        mockkStatic(DateFormat::class)
        every { DateFormat.getBestDateTimePattern(any(), any()) } answers { secondArg() }
    }

    @AfterAll
    fun unmockDateFormat() {
        unmockkStatic(DateFormat::class)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN vault operation WHEN convert THEN title status amount and icon follow its type and status`(
        model: RowModel,
    ) {
        // Act
        val result = converter.convert(model.row) as TransactionItemUM.Content

        // Assert
        assertThat(RowCells(result.title, result.status, result.amount, result.icon)).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN withdrawal in progress with expected time WHEN convert THEN subtitle names when it is expected`() {
        // Arrange
        val row = vaultTx(
            type = OpType.WITHDRAW,
            status = OpStatus.WITHDRAWAL_IN_PROGRESS,
            isIncoming = true,
            expectedByMillis = EXPECTED_BY_MILLIS,
        )

        // Act
        val result = converter.convert(row) as TransactionItemUM.Content

        // Assert
        assertThat(result.subtitle).isEqualTo(
            ContentSubtitle.Plain(
                resourceReference(
                    R.string.transaction_history_expected_by,
                    wrappedList(headerSubtitle(EXPECTED_BY_MILLIS)),
                ),
            ),
        )
    }

    @Test
    fun `GIVEN withdrawal in progress without expected time WHEN convert THEN subtitle is empty`() {
        // Arrange
        val row = vaultTx(type = OpType.WITHDRAW, status = OpStatus.WITHDRAWAL_IN_PROGRESS, isIncoming = true)

        // Act
        val result = converter.convert(row) as TransactionItemUM.Content

        // Assert
        assertThat(result.subtitle).isEqualTo(ContentSubtitle.Plain(TextReference.EMPTY))
    }

    @Test
    fun `GIVEN completed deposit WHEN convert THEN subtitle is empty`() {
        // Arrange
        val row = vaultTx(
            type = OpType.DEPOSIT,
            status = OpStatus.COMPLETED,
            isIncoming = false,
            expectedByMillis = EXPECTED_BY_MILLIS,
        )

        // Act
        val result = converter.convert(row) as TransactionItemUM.Content

        // Assert
        assertThat(result.subtitle).isEqualTo(ContentSubtitle.Plain(TextReference.EMPTY))
    }

    @Test
    fun `GIVEN vault operation not yet on chain WHEN row clicked THEN keyed by operation id and routes the row`() {
        // Arrange
        val row = vaultTx(type = OpType.DEPOSIT, status = OpStatus.SUBMITTED, isIncoming = false)

        // Act
        val result = converter.convert(row) as TransactionItemUM.Content
        result.onClick()

        // Assert
        assertThat(ClickCells(result.txHash, result.currencySymbol, result.warning))
            .isEqualTo(ClickCells(txHash = TX_HASH, currencySymbol = "ETH", warning = null))
        verify(exactly = 1) { onRowClick(row) }
    }

    internal data class RowModel(val row: EarnVaultTx, val expected: RowCells)

    internal data class RowCells(val title: TextReference, val status: Status, val amount: String?, val icon: TxIcon)

    private data class ClickCells(val txHash: String, val currencySymbol: String, val warning: TextReference?)

    private fun provideTestModels(): List<RowModel> {
        val up = TxIcon.Vector(Icons.ic_arrow_up_20)
        val down = TxIcon.Vector(Icons.ic_arrow_down_20)
        val minus = "\u2212"
        val plus = "+"
        val unwrapped = resourceReference(R.string.transaction_history_unwrapped, wrappedList("ETH"))

        return listOf(
            RowModel(
                vaultTx(OpType.DEPOSIT, OpStatus.SUBMITTED, isIncoming = false),
                RowCells(resourceReference(R.string.common_depositing), Status.Unconfirmed, "${minus}1.00", up),
            ),
            RowModel(
                vaultTx(OpType.DEPOSIT, OpStatus.COMPLETED, isIncoming = false),
                RowCells(resourceReference(R.string.transaction_history_deposited), Status.Confirmed, "${minus}1.00", up),
            ),
            RowModel(
                vaultTx(OpType.DEPOSIT, OpStatus.FAILED, isIncoming = false),
                RowCells(
                    resourceReference(R.string.transaction_history_status_deposit_failed),
                    Status.Failed,
                    "1.00",
                    up,
                ),
            ),
            RowModel(
                vaultTx(OpType.WITHDRAW, OpStatus.SUBMITTED, isIncoming = true),
                RowCells(resourceReference(R.string.common_withdrawing), Status.Unconfirmed, "${plus}1.00", down),
            ),
            RowModel(
                vaultTx(OpType.WITHDRAW, OpStatus.WITHDRAWAL_IN_PROGRESS, isIncoming = true),
                RowCells(
                    resourceReference(R.string.transaction_history_withdrawal_in_progress),
                    Status.Unconfirmed,
                    "${plus}1.00",
                    down,
                ),
            ),
            RowModel(
                vaultTx(OpType.WITHDRAW, OpStatus.COMPLETED, isIncoming = true, receivedAmount = BigDecimal("1.5")),
                RowCells(resourceReference(R.string.transaction_history_withdrawn), Status.Confirmed, "${plus}1.50", down),
            ),
            RowModel(
                vaultTx(OpType.WITHDRAW, OpStatus.COMPLETED, isIncoming = true),
                RowCells(resourceReference(R.string.transaction_history_withdrawn), Status.Confirmed, "${plus}1.00", down),
            ),
            RowModel(
                vaultTx(OpType.WITHDRAW, OpStatus.RETURNED, isIncoming = true),
                RowCells(resourceReference(R.string.transaction_history_returned), Status.Failed, "1.00", down),
            ),
            RowModel(
                vaultTx(OpType.WITHDRAW, OpStatus.FAILED, isIncoming = true),
                RowCells(
                    resourceReference(R.string.transaction_history_status_withdraw_failed),
                    Status.Failed,
                    "1.00",
                    down,
                ),
            ),
            RowModel(
                vaultTx(OpType.UNWRAP, OpStatus.COMPLETED, isIncoming = true),
                RowCells(unwrapped, Status.Confirmed, "${plus}1.00", down),
            ),
            RowModel(
                vaultTx(OpType.UNWRAP, OpStatus.COMPLETED, isIncoming = false),
                RowCells(unwrapped, Status.Confirmed, "${minus}1.00", up),
            ),
            RowModel(
                vaultTx(OpType.UNWRAP, OpStatus.SUBMITTED, isIncoming = true),
                RowCells(unwrapped, Status.Unconfirmed, "${plus}1.00", down),
            ),
            RowModel(
                vaultTx(OpType.UNWRAP, OpStatus.FAILED, isIncoming = true),
                RowCells(unwrapped, Status.Failed, "1.00", down),
            ),
        )
    }

    private fun vaultTx(
        type: OpType,
        status: OpStatus,
        isIncoming: Boolean,
        receivedAmount: BigDecimal? = null,
        expectedByMillis: Long? = null,
    ) = EarnVaultTx(
        operation = MockEarnVault.createEarnVaultOperation(
            id = TX_HASH,
            type = type,
            status = status,
            receivedAmount = receivedAmount,
            txHash = null,
            isQueued = expectedByMillis != null,
            submittedAtMillis = 1_700_000_000_000,
            expectedByMillis = expectedByMillis,
        ),
        isIncoming = isIncoming,
        legs = emptyList(),
    )

    private companion object {
        const val TX_HASH = "vault-operation-1"
        const val EXPECTED_BY_MILLIS = 1_700_100_000_000L
    }
}