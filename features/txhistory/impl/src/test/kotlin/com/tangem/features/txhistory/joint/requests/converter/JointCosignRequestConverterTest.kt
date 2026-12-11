package com.tangem.features.txhistory.joint.requests.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.ui.account.toUM
import com.tangem.core.res.R
import com.tangem.core.ui.components.transactions.state.TransactionItemUM
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.ContentSubtitle
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.features.txhistory.converter.toPortfolioAvatar
import com.tangem.features.txhistory.joint.requests.model.JointCosignRequest
import com.tangem.features.txhistory.model.ResolvedOwner
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.MockAccounts
import com.tangem.utils.StringsSigns
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger
import com.tangem.core.ui.R as CoreUiR

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class JointCosignRequestConverterTest {

    private val currency = MockCryptoCurrencyFactory().ethereum

    private val openedOperations = mutableListOf<String>()

    private val converter = JointCosignRequestConverter(currency = currency, onClick = openedOperations::add)

    @BeforeEach
    fun resetClicks() {
        openedOperations.clear()
    }

    @Test
    fun `GIVEN the recipient is an own account WHEN converted THEN the row names it with its icon`() {
        // Arrange
        val account = MockAccounts.createAccount(derivationIndex = 0)
        val name = account.accountName.toUM().value

        // Act
        val actual = converter.convert(request(recipient = ResolvedOwner.OwnAccount(account)))

        // Assert
        assertThat((actual as TransactionItemUM.Content).subtitle).isEqualTo(
            ContentSubtitle.OwnAccount(
                direction = ContentSubtitle.Direction.TO,
                accountName = name,
                avatar = account.icon.toPortfolioAvatar(name = name),
            ),
        )
    }

    @Test
    fun `GIVEN an external recipient WHEN converted THEN the row shows its address`() {
        // Act
        val actual = converter.convert(request(recipient = ResolvedOwner.External(RECIPIENT)))

        // Assert
        assertThat((actual as TransactionItemUM.Content).subtitle).isEqualTo(
            ContentSubtitle.ExternalAddress(direction = ContentSubtitle.Direction.TO, rawAddress = RECIPIENT),
        )
    }

    @Test
    fun `GIVEN a transfer request WHEN its row is clicked THEN the operation is opened`() {
        // Arrange
        val row = converter.convert(request(recipient = ResolvedOwner.External(RECIPIENT))) as TransactionItemUM.Content

        // Act
        row.onClick()

        // Assert
        assertThat(openedOperations).containsExactly("operation-1")
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a request to switch Yield Mode WHEN converted THEN the row names the switch and opens its sheet`(
        model: YieldModeModel,
    ) {
        // Act
        val request = yieldRequest(intent = model.intent, balance = BigDecimal("12.5"))
        val row = converter.convert(request) as TransactionItemUM.Content
        row.onClick()

        // Assert
        assertThat(listOf(row.title, row.amount, row.status, row.subtitle)).containsExactly(
            resourceReference(model.expectedTitle),
            "12.50",
            TransactionItemUM.Content.Status.PendingSignature,
            ContentSubtitle.Provider(
                direction = model.expectedDirection,
                name = resourceReference(R.string.yield_module_provider),
                iconResId = CoreUiR.drawable.img_aave_22,
            ),
        ).inOrder()
        assertThat(openedOperations).containsExactly(request.operation.operationId)
    }

    @Test
    fun `GIVEN the balance is not loaded WHEN a Yield Mode request is converted THEN the row has no amount`() {
        // Act
        val row = converter.convert(yieldRequest(intent = ENABLE, balance = null)) as TransactionItemUM.Content

        // Assert
        assertThat(row.amount).isNull()
    }

    @Test
    fun `GIVEN a token sent through its module WHEN converted THEN a sending row that opens the operation`() {
        // Arrange
        val send = JointYieldIntent.Send(
            tokenContract = TOKEN_CONTRACT,
            moduleAddress = MODULE,
            recipient = RECIPIENT,
            amountWei = BigInteger.TEN.pow(18),
        )
        val request = yieldRequest(intent = send, balance = null)
            .copy(recipient = ResolvedOwner.External(RECIPIENT))

        // Act
        val row = converter.convert(request) as TransactionItemUM.Content
        row.onClick()

        // Assert
        assertThat(listOf(row.title, row.amount, row.subtitle)).containsExactly(
            resourceReference(R.string.common_sending),
            "${StringsSigns.MINUS}1.00",
            ContentSubtitle.ExternalAddress(direction = ContentSubtitle.Direction.TO, rawAddress = RECIPIENT),
        ).inOrder()
        assertThat(openedOperations).containsExactly(request.operation.operationId)
    }

    internal data class YieldModeModel(
        val intent: JointYieldIntent,
        val expectedTitle: Int,
        val expectedDirection: ContentSubtitle.Direction,
    )

    private fun provideTestModels() = listOf(
        YieldModeModel(
            intent = ENABLE,
            expectedTitle = R.string.transaction_history_enabling_yield_mode,
            expectedDirection = ContentSubtitle.Direction.TO,
        ),
        YieldModeModel(
            intent = JointYieldIntent.Disable(tokenContract = TOKEN_CONTRACT, moduleAddress = MODULE),
            expectedTitle = R.string.transaction_history_disabling_yield_mode,
            expectedDirection = ContentSubtitle.Direction.FROM,
        ),
    )

    private fun request(recipient: ResolvedOwner) = JointCosignRequest.Transfer(
        operation = operation(),
        transfer = JointOperationTransfer(
            currency = currency,
            intent = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = BigInteger.TEN),
        ),
        recipient = recipient,
    )

    private fun yieldRequest(intent: JointYieldIntent, balance: BigDecimal?) = JointCosignRequest.Yield(
        operation = operation(),
        yield = JointOperationYield(currency = mockk(), intent = intent),
        recipient = null,
        balance = balance,
    )

    private fun operation() = JointOperation(
        operationId = "operation-1",
        chainId = 1L,
        safeTx = SafeTx(
            to = RECIPIENT,
            value = BigInteger.TEN,
            data = "0x",
            operation = SafeTx.OPERATION_CALL,
            safeTxGas = BigInteger.ZERO,
            baseGas = BigInteger.ZERO,
            gasPrice = BigInteger.ZERO,
            gasToken = ZERO_ADDRESS,
            refundReceiver = ZERO_ADDRESS,
            nonce = BigInteger.ZERO,
        ),
        status = JointOperation.Status.AWAITING_SIGNATURES,
        initiator = null,
        signatures = emptyList(),
    )

    private companion object {
        const val RECIPIENT = "0xrecipient"
        const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"
        const val TOKEN_CONTRACT = "0xtoken"
        const val MODULE = "0xmodule"
        val ENABLE = JointYieldIntent.Enable(
            tokenContract = TOKEN_CONTRACT,
            moduleAddress = MODULE,
            maxNetworkFee = BigInteger.ONE,
            activation = JointYieldIntent.Activation.Init,
        )
    }
}