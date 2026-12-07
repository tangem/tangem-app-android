package com.tangem.domain.jointaccount.usecase

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.jointaccount.gas.SafeTxGasBuilder
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationSubject
import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.JointYieldSwitch
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.safe.JointOperationSubjectResolver
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.MockAccounts
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetJointYieldSwitchUseCaseTest {

    private val jointAccountListSupplier: SingleJointAccountListSupplier = mockk()
    private val subjectResolver: JointOperationSubjectResolver = mockk()
    private val networkReader: JointNetworkReader = mockk()

    private val network: Network = mockk()
    private val token: CryptoCurrency.Token = mockk {
        every { this@mockk.network } returns this@GetJointYieldSwitchUseCaseTest.network
    }
    private val account = MockAccounts.createJointAccount(ownerKeyIndex = 0, cryptoCurrencies = listOf(token))

    private val useCase = GetJointYieldSwitchUseCase(
        jointAccountListSupplier = jointAccountListSupplier,
        subjectResolver = subjectResolver,
        networkReader = networkReader,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(jointAccountListSupplier, subjectResolver, networkReader)
        coEvery { networkReader.getChainId(network = network) } returns CHAIN_ID.right()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a sent operation WHEN invoke THEN the switch follows what the operation does`(model: SubjectModel) =
        runTest {
            // Arrange
            stubJointAccount(operation = operation(status = JointOperation.Status.PENDING))
            coEvery { subjectResolver.resolve(any(), any(), any(), any(), any()) } returns model.subject(token)

            // Act
            val actual = useCase(account = account, token = token).first()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

    @Test
    fun `GIVEN an enabling awaiting signatures WHEN invoke THEN the enabling is requested`() = runTest {
        // Arrange
        stubJointAccount(operation = operation(status = JointOperation.Status.AWAITING_SIGNATURES))
        coEvery { subjectResolver.resolve(any(), any(), any(), any(), any()) } returns enabling(token)

        // Act
        val actual = useCase(account = account, token = token).first()

        // Assert
        assertThat(actual).isEqualTo(JointYieldSwitch.ENABLE_REQUESTED)
    }

    @Test
    fun `GIVEN a disabling awaiting signatures WHEN invoke THEN nothing is switching yet`() = runTest {
        // Arrange
        stubJointAccount(operation = operation(status = JointOperation.Status.AWAITING_SIGNATURES))
        coEvery { subjectResolver.resolve(any(), any(), any(), any(), any()) } returns disabling(token)

        // Act
        val actual = useCase(account = account, token = token).first()

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN an operation of an unknown status WHEN invoke THEN nothing is switching`() = runTest {
        // Arrange
        stubJointAccount(operation = operation(status = JointOperation.Status.UNKNOWN))

        // Act
        val actual = useCase(account = account, token = token).first()

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { subjectResolver.resolve(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN no operation in the network of the token WHEN invoke THEN nothing is switching`() = runTest {
        // Arrange
        stubJointAccount(operation = null)

        // Act
        val actual = useCase(account = account, token = token).first()

        // Assert
        assertThat(actual).isNull()
    }

    private fun provideTestModels() = listOf(
        SubjectModel(name = "enable", expected = JointYieldSwitch.ENABLING, subject = ::enabling),
        SubjectModel(name = "disable", expected = JointYieldSwitch.DISABLING, subject = ::disabling),
        SubjectModel(name = "approve", expected = null) { token ->
            JointOperationYield(
                currency = token,
                intent = JointYieldIntent.Approve(tokenContract = TOKEN_CONTRACT, moduleAddress = MODULE_ADDRESS),
            )
        },
        SubjectModel(name = "transfer", expected = null) { token ->
            JointOperationTransfer(
                currency = token,
                intent = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = BigInteger.ONE),
            )
        },
        SubjectModel(name = "unresolved", expected = null) { null },
    )

    private fun enabling(token: CryptoCurrency.Token) = JointOperationYield(
        currency = token,
        intent = JointYieldIntent.Enable(
            tokenContract = TOKEN_CONTRACT,
            moduleAddress = MODULE_ADDRESS,
            maxNetworkFee = BigInteger.ONE,
            activation = JointYieldIntent.Activation.Init,
        ),
    )

    private fun disabling(token: CryptoCurrency.Token) = JointOperationYield(
        currency = token,
        intent = JointYieldIntent.Disable(tokenContract = TOKEN_CONTRACT, moduleAddress = MODULE_ADDRESS),
    )

    private fun stubJointAccount(operation: JointOperation?) {
        val jointAccount = JointAccount(
            cryptoAccountId = account.accountId.value,
            membersCount = 2,
            threshold = 2,
            safeAddress = SAFE_ADDRESS,
            status = JointAccount.Status.ACTIVE,
            members = emptyList(),
            source = StatusSource.ACTUAL,
            inFlightOperations = listOfNotNull(operation).associateBy { it.chainId },
        )
        every { jointAccountListSupplier(userWalletId = account.userWalletId) } returns flowOf(listOf(jointAccount))
    }

    private fun operation(status: JointOperation.Status) = JointOperation(
        operationId = "3f1a2b4c-5d6e-7f80-91a2-b3c4d5e6f708",
        chainId = CHAIN_ID,
        safeTx = SafeTx(
            to = MODULE_ADDRESS,
            value = BigInteger.ZERO,
            data = "0x",
            operation = SafeTx.OPERATION_CALL,
            safeTxGas = BigInteger("150000"),
            baseGas = SafeTxGasBuilder.SAFE_BASE_GAS,
            gasPrice = BigInteger("60000000000"),
            gasToken = SafeTxGasBuilder.NATIVE_GAS_TOKEN,
            refundReceiver = "0xfee0000000000000000000000000000000000001",
            nonce = BigInteger.ZERO,
        ),
        status = status,
        initiator = null,
        signatures = emptyList(),
    )

    class SubjectModel(
        private val name: String,
        val expected: JointYieldSwitch?,
        val subject: (CryptoCurrency.Token) -> JointOperationSubject?,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val CHAIN_ID = 137L
        const val SAFE_ADDRESS = "0x5afe000000000000000000000000000000000001"
        const val MODULE_ADDRESS = "0x2222222222222222222222222222222222222222"
        const val TOKEN_CONTRACT = "0x3333333333333333333333333333333333333333"
        const val RECIPIENT = "0x1111111111111111111111111111111111111111"
    }
}