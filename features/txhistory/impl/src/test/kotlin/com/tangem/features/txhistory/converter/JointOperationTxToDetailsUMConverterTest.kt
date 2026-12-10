package com.tangem.features.txhistory.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.Content.Status
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.jointaccount.model.FinishedJointOperation
import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.models.network.TxInfo.TransactionType
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.domain.txhistory.model.OnChainTx
import com.tangem.features.txhistory.impl.R
import com.tangem.features.txhistory.model.resolveCounterparty
import com.tangem.test.core.ProvideTestModels
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class JointOperationTxToDetailsUMConverterTest : TxDetailsConverterTestBase() {

    private val converter by lazy {
        JointOperationTxToDetailsUMConverter(
            currency = currency,
            onCopyAddress = copiedAddresses::add,
            menu = persistentListOf(),
            isBalanceHidden = false,
            resolveRecipient = { address ->
                lookupOf().resolveCounterparty(address = address, networkRawId = currency.network.id.rawId)
            },
            fiatConversion = FiatConversion.NONE,
        )
    }

    @Test
    fun `GIVEN failed operation carrying its relayer tx WHEN convert THEN the refund paid is the network fee`() {
        // Arrange
        val relayerTx = TxInfo.MultiTransfer(
            amount = BigDecimal.ONE,
            isOutgoing = true,
            type = TransactionType.Transfer,
            destinationType = TxInfo.DestinationType.Single(TxInfo.AddressType.User(USER_ADDRESS)),
            sourceType = TxInfo.SourceType.Single(USER_ADDRESS),
            interactionAddressType = null,
            transfers = listOf(
                txInfo(type = TransactionType.Transfer, isOutgoing = true, status = TxInfo.TransactionStatus.Failed),
                txInfo(type = TransactionType.GaslessFee, isOutgoing = true, amount = BigDecimal("0.002")),
            ),
        )
        val operation = jointOperation(FinishedJointOperation.Status.FAILED)
            .copy(txInfo = OnChainTx.BSDK(relayerTx))

        // Act
        val rows = converter.convert(operation).rows

        // Assert
        val feeRow = rows.single()
        assertThat(feeRow.label).isEqualTo(resourceReference(R.string.common_network_fee_title))
        assertThat(feeRow.value.resolveString()).contains("0.002")
    }

    @Test
    fun `GIVEN cancelled operation WHEN convert THEN no fee row`() {
        // Act
        val rows = converter.convert(jointOperation(FinishedJointOperation.Status.CANCELLED)).rows

        // Assert
        assertThat(rows).isEmpty()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun yieldSwitch(model: YieldSwitchModel) {
        // Act
        val actual = converter.convert(yieldOperation(intent = model.intent, status = model.status))

        // Assert
        assertThat(listOf(actual.header.title, actual.header.status, actual.amountBlock, actual.counterparty))
            .containsExactly(model.expectedTitle, model.expectedStatus, null, null)
            .inOrder()
    }

    internal data class YieldSwitchModel(
        val intent: JointYieldIntent,
        val status: FinishedJointOperation.Status,
        val expectedTitle: TextReference,
        val expectedStatus: Status,
    )

    private fun provideTestModels() = listOf(
        YieldSwitchModel(
            intent = ENABLE,
            status = FinishedJointOperation.Status.EXECUTED,
            expectedTitle = resourceReference(R.string.yield_module_transaction_enter),
            expectedStatus = Status.Confirmed,
        ),
        YieldSwitchModel(
            intent = ENABLE,
            status = FinishedJointOperation.Status.CANCELLED,
            expectedTitle = resourceReference(R.string.transaction_history_yield_mode_not_enabled),
            expectedStatus = Status.Failed,
        ),
        YieldSwitchModel(
            intent = ENABLE,
            status = FinishedJointOperation.Status.FAILED,
            expectedTitle = resourceReference(R.string.transaction_history_yield_mode_not_enabled),
            expectedStatus = Status.Failed,
        ),
        YieldSwitchModel(
            intent = DISABLE,
            status = FinishedJointOperation.Status.EXECUTED,
            expectedTitle = resourceReference(R.string.yield_module_transaction_exit),
            expectedStatus = Status.Confirmed,
        ),
    )

    @Test
    fun `GIVEN a token sent through its module WHEN convert THEN the card of a transfer`() {
        // Arrange
        val send = JointYieldIntent.Send(
            tokenContract = TOKEN_CONTRACT,
            moduleAddress = MODULE,
            recipient = USER_ADDRESS,
            amountWei = BigInteger.TEN.pow(18),
        )

        // Act
        val actual = converter.convert(yieldOperation(intent = send, status = FinishedJointOperation.Status.EXECUTED))

        // Assert
        val transfer = converter.convert(jointOperation(FinishedJointOperation.Status.EXECUTED))
        assertThat(listOf(actual.header.title, actual.amountBlock, actual.counterparty?.title))
            .containsExactly(transfer.header.title, transfer.amountBlock, transfer.counterparty?.title)
            .inOrder()
    }

    private fun yieldOperation(intent: JointYieldIntent, status: FinishedJointOperation.Status): JointOperationTx.Yield {
        val transfer = jointOperation(status)

        return JointOperationTx.Yield(
            operation = transfer.operation,
            yield = JointOperationYield(
                currency = mockCurrencyFactory.createToken(blockchain = Blockchain.Ethereum),
                intent = intent,
            ),
            txInfo = null,
        )
    }

    private fun jointOperation(status: FinishedJointOperation.Status) = JointOperationTx.Transfer(
        operation = FinishedJointOperation(
            operationId = "operation-1",
            chainId = 1,
            safeAddress = "0xsafe",
            safeTx = SafeTx(
                to = USER_ADDRESS,
                value = BigInteger.TEN.pow(18),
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
            initiator = USER_ADDRESS,
            signatures = emptyList(),
            createdAt = "2026-09-08T09:20:37.000Z",
            finishedAtMillis = TIMESTAMP,
            txHash = TX_HASH.takeIf { status != FinishedJointOperation.Status.CANCELLED },
        ),
        transfer = JointOperationTransfer(
            currency = currency,
            intent = JointTransferIntent.Native(recipient = USER_ADDRESS, amountWei = BigInteger.TEN.pow(18)),
        ),
        txInfo = null,
    )

    private companion object {
        const val TOKEN_CONTRACT = "0x3333333333333333333333333333333333333333"
        const val MODULE = "0x4444444444444444444444444444444444444444"
        val ENABLE = JointYieldIntent.Enable(
            tokenContract = TOKEN_CONTRACT,
            moduleAddress = MODULE,
            maxNetworkFee = BigInteger.ONE,
            activation = JointYieldIntent.Activation.Init,
        )
        val DISABLE = JointYieldIntent.Disable(tokenContract = TOKEN_CONTRACT, moduleAddress = MODULE)
    }
}