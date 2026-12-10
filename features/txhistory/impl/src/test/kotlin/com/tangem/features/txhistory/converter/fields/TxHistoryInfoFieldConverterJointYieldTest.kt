package com.tangem.features.txhistory.converter.fields

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.core.ui.components.transactions.state.TransactionItemUM
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.Content.Status
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.PillKind
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.jointaccount.model.FinishedJointOperation
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.features.txhistory.impl.R
import com.tangem.features.txhistory.model.TxHistoryLookupContext
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.StringsSigns
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TxHistoryInfoFieldConverterJointYieldTest {

    private val onRowClick: (TxHistoryInfo) -> Unit = mockk(relaxed = true)
    private val currency: CryptoCurrency.Token = MockCryptoCurrencyFactory().createToken(
        blockchain = Blockchain.Ethereum,
        contractAddress = TOKEN_CONTRACT,
        symbol = "USDT",
        decimals = 6,
    )

    private val converter = TxHistoryInfoFieldConverter(
        currency = currency,
        onRowClick = onRowClick,
        lookup = TxHistoryLookupContext(
            ownAccountByNetwork = emptyMap(),
            isAccountsModeEnabled = false,
            walletInfoById = emptyMap(),
        ),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(onRowClick)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a joint Yield Mode operation WHEN convert THEN the chip follows what it did and how it ended`(
        model: PillModel,
    ) {
        // Act
        val actual = converter.convert(yieldOperation(intent = model.intent, status = model.status))

        // Assert
        val pill = actual as TransactionItemUM.Pill
        assertThat(listOf(pill.kind, pill.status, pill.label, pill.amount, pill.currencySymbol, pill.subtitle))
            .containsExactly(
                model.expectedKind,
                model.expectedStatus,
                model.expectedLabel,
                model.expectedAmount,
                model.expectedSymbol,
                model.expectedSubtitle,
            )
            .inOrder()
    }

    @Test
    fun `GIVEN a joint Yield Mode chip WHEN clicked THEN its details are opened`() {
        // Arrange
        val operation = yieldOperation(intent = ENABLE, status = FinishedJointOperation.Status.CANCELLED)
        val pill = converter.convert(operation) as TransactionItemUM.Pill

        // Act
        pill.onClick()

        // Assert
        verify(exactly = 1) { onRowClick(operation) }
    }

    @Test
    fun `GIVEN the chip of a repeated approve WHEN clicked THEN nothing is opened`() {
        // Arrange
        val approve = JointYieldIntent.Approve(tokenContract = TOKEN_CONTRACT, moduleAddress = MODULE)
        val pill = converter.convert(
            yieldOperation(intent = approve, status = FinishedJointOperation.Status.EXECUTED),
        ) as TransactionItemUM.Pill

        // Act
        pill.onClick()

        // Assert
        verify(exactly = 0) { onRowClick(any()) }
    }

    @Test
    fun `GIVEN a token sent through its module WHEN convert THEN an outgoing transfer row that opens its details`() {
        // Arrange
        val send = JointYieldIntent.Send(
            tokenContract = TOKEN_CONTRACT,
            moduleAddress = MODULE,
            recipient = RECIPIENT,
            amountWei = BigInteger.valueOf(1_500_000),
        )

        val operation = yieldOperation(intent = send, status = FinishedJointOperation.Status.EXECUTED)

        // Act
        val row = converter.convert(operation) as TransactionItemUM.Content
        row.onClick()

        // Assert
        assertThat(listOf(row.status, row.title, row.amount)).containsExactly(
            Status.Confirmed,
            resourceReference(R.string.common_sent),
            "${StringsSigns.MINUS_SIGN}1.50",
        ).inOrder()
        verify(exactly = 1) { onRowClick(operation) }
    }

    internal data class PillModel(
        val intent: JointYieldIntent,
        val status: FinishedJointOperation.Status,
        val expectedKind: PillKind,
        val expectedStatus: Status,
        val expectedLabel: TextReference,
        val expectedAmount: TextReference? = null,
        val expectedSymbol: String? = null,
        val expectedSubtitle: TransactionItemUM.PillSubtitle? = null,
    )

    private fun provideTestModels() = listOf(
        PillModel(
            intent = ENABLE,
            status = FinishedJointOperation.Status.EXECUTED,
            expectedKind = PillKind.YIELD_MODE,
            expectedStatus = Status.Confirmed,
            expectedLabel = resourceReference(R.string.common_yield_mode_inline),
            expectedAmount = resourceReference(R.string.common_enabled),
        ),
        PillModel(
            intent = ENABLE,
            status = FinishedJointOperation.Status.CANCELLED,
            expectedKind = PillKind.YIELD_MODE,
            expectedStatus = Status.Failed,
            expectedLabel = resourceReference(R.string.transaction_history_yield_mode_not_enabled),
        ),
        PillModel(
            intent = ENABLE,
            status = FinishedJointOperation.Status.FAILED,
            expectedKind = PillKind.YIELD_MODE,
            expectedStatus = Status.Failed,
            expectedLabel = resourceReference(R.string.transaction_history_yield_mode_not_enabled),
        ),
        PillModel(
            intent = JointYieldIntent.Disable(tokenContract = TOKEN_CONTRACT, moduleAddress = MODULE),
            status = FinishedJointOperation.Status.EXECUTED,
            expectedKind = PillKind.YIELD_MODE,
            expectedStatus = Status.Confirmed,
            expectedLabel = resourceReference(R.string.common_yield_mode_inline),
            expectedAmount = resourceReference(R.string.common_disabled),
        ),
        PillModel(
            intent = JointYieldIntent.Approve(tokenContract = TOKEN_CONTRACT, moduleAddress = MODULE),
            status = FinishedJointOperation.Status.EXECUTED,
            expectedKind = PillKind.APPROVE,
            expectedStatus = Status.Confirmed,
            expectedLabel = resourceReference(R.string.common_approved),
            expectedAmount = resourceReference(R.string.transaction_history_unlimited),
            expectedSymbol = "USDT",
            expectedSubtitle = TransactionItemUM.PillSubtitle.Address(rawAddress = MODULE),
        ),
    )

    private fun yieldOperation(intent: JointYieldIntent, status: FinishedJointOperation.Status) = JointOperationTx.Yield(
        operation = FinishedJointOperation(
            operationId = "operation-1",
            chainId = 1,
            safeAddress = "0xsafe",
            safeTx = SafeTx(
                to = MODULE,
                value = BigInteger.ZERO,
                data = "0x",
                operation = SafeTx.OPERATION_CALL,
                safeTxGas = BigInteger.ONE,
                baseGas = BigInteger.ONE,
                gasPrice = BigInteger.ONE,
                gasToken = "0x0",
                refundReceiver = "0xrelayer",
                nonce = BigInteger.ONE,
            ),
            status = status,
            initiator = RECIPIENT,
            signatures = emptyList(),
            createdAt = "2026-09-08T09:20:37.000Z",
            finishedAtMillis = 1_700_000_000_000L,
            txHash = null,
        ),
        yield = JointOperationYield(currency = currency, intent = intent),
        txInfo = null,
    )

    private companion object {
        const val TOKEN_CONTRACT = "0xdac17f958d2ee523a2206206994597c13d831ec7"
        const val MODULE = "0x2222222222222222222222222222222222222222"
        const val RECIPIENT = "0x1111111111111111111111111111111111111111"
        val ENABLE = JointYieldIntent.Enable(
            tokenContract = TOKEN_CONTRACT,
            moduleAddress = MODULE,
            maxNetworkFee = BigInteger.ONE,
            activation = JointYieldIntent.Activation.Init,
        )
    }
}