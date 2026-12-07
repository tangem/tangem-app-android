package com.tangem.domain.jointaccount.safe

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationSubject
import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.verifier.JointOperationDisplayGate
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigInteger

internal class JointOperationSubjectResolverTest {

    private val transferResolver: JointOperationTransferResolver = mockk()
    private val yieldResolver: JointOperationYieldResolver = mockk()
    private val displayGate: JointOperationDisplayGate = mockk()
    private var isYieldModeEnabled = true

    private val account: Account.Joint = mockk()
    private val jointAccount: JointAccount = mockk { every { safeAddress } returns SAFE_ADDRESS }
    private val operation: JointOperation = mockk { every { safeTx } returns mockk() }
    private val network: Network = mockk()
    private val token: CryptoCurrency.Token = mockk()

    private val transfer = JointOperationTransfer(
        currency = token,
        intent = JointTransferIntent.Native(recipient = "0xrecipient", amountWei = BigInteger.ONE),
    )
    private val feeWithdraw = JointYieldIntent.Withdraw(
        tokenContract = "0xtoken",
        moduleAddress = "0xmodule",
        amountWei = BigInteger.TEN,
    )
    private val disable = JointOperationYield(
        currency = token,
        intent = JointYieldIntent.Disable(tokenContract = "0xtoken", moduleAddress = "0xmodule"),
    )

    private val resolver = JointOperationSubjectResolver(
        transferResolver = transferResolver,
        yieldResolver = yieldResolver,
        displayGate = displayGate,
        isYieldModeEnabled = { isYieldModeEnabled },
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(transferResolver, yieldResolver, displayGate)
        isYieldModeEnabled = true
        every { transferResolver.resolve(any(), any(), any(), any()) } returns null
        every { yieldResolver.resolve(any(), any(), any(), any()) } returns null
        coEvery { displayGate.isShown(any(), any(), any(), any(), any()) } returns true
        coEvery { displayGate.isYieldShown(any(), any(), any(), any(), any()) } returns true
    }

    @Test
    fun `GIVEN a transfer the gate shows WHEN resolve THEN the transfer`() = runTest {
        // Arrange
        every { transferResolver.resolve(any(), any(), any(), any()) } returns transfer

        // Act
        val actual = resolve()

        // Assert
        assertThat(actual).isEqualTo(transfer)
        coVerify(exactly = 0) { displayGate.isYieldShown(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a transfer the gate hides WHEN resolve THEN null without trying Yield Mode`() = runTest {
        // Arrange
        every { transferResolver.resolve(any(), any(), any(), any()) } returns transfer
        coEvery { displayGate.isShown(any(), any(), any(), any(), any()) } returns false

        // Act
        val actual = resolve()

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { yieldResolver.resolve(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a Yield Mode operation the gate shows WHEN resolve THEN the operation`() = runTest {
        // Arrange
        every { yieldResolver.resolve(any(), any(), any(), any()) } returns disable

        // Act
        val actual = resolve()

        // Assert
        assertThat(actual).isEqualTo(disable)
        coVerify(exactly = 1) {
            displayGate.isYieldShown(
                account = account,
                jointAccount = jointAccount,
                operation = operation,
                network = network,
                yield = disable,
            )
        }
    }

    @Test
    fun `GIVEN a Yield Mode operation the gate hides WHEN resolve THEN null`() = runTest {
        // Arrange
        every { yieldResolver.resolve(any(), any(), any(), any()) } returns disable
        coEvery { displayGate.isYieldShown(any(), any(), any(), any(), any()) } returns false

        // Act
        val actual = resolve()

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN the Yield Mode toggle is off WHEN resolve THEN a Yield Mode operation is not read`() = runTest {
        // Arrange
        isYieldModeEnabled = false
        every { yieldResolver.resolve(any(), any(), any(), any()) } returns disable

        // Act
        val actual = resolve()

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { yieldResolver.resolve(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a pending approval WHEN resolve THEN null before the gate is asked`() = runTest {
        // Arrange
        every { yieldResolver.resolve(any(), any(), any(), any()) } returns JointOperationYield(
            currency = token,
            intent = JointYieldIntent.Approve(tokenContract = "0xtoken", moduleAddress = "0xmodule"),
        )

        // Act
        val actual = resolve()

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { displayGate.isYieldShown(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a lone withdraw WHEN resolve THEN null before the gate is asked`() = runTest {
        // Arrange
        every { yieldResolver.resolve(any(), any(), any(), any()) } returns JointOperationYield(
            currency = token,
            intent = feeWithdraw,
        )

        // Act
        val actual = resolve()

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { displayGate.isYieldShown(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a transfer closed by a withdraw of the fee WHEN resolve THEN the transfer with that withdraw`() =
        runTest {
            // Arrange
            val expected = transfer.copy(feeWithdraw = feeWithdraw)
            every { transferResolver.resolve(any(), any(), any(), any()) } returns expected

            // Act
            val actual = resolve()

            // Assert
            assertThat(actual).isEqualTo(expected)
        }

    @Test
    fun `GIVEN the Yield Mode toggle is off WHEN resolve THEN a transfer closed by a withdraw is not read`() =
        runTest {
            // Arrange
            isYieldModeEnabled = false
            every { transferResolver.resolve(any(), any(), any(), any()) } returns
                transfer.copy(feeWithdraw = feeWithdraw)

            // Act
            val actual = resolve()

            // Assert
            assertThat(actual).isNull()
            coVerify(exactly = 0) { displayGate.isShown(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN an account without a Safe address WHEN resolve THEN null`() = runTest {
        // Arrange
        every { jointAccount.safeAddress } returns null

        // Act
        val actual = resolve()

        // Assert
        assertThat(actual).isNull()
        every { jointAccount.safeAddress } returns SAFE_ADDRESS
    }

    private suspend fun resolve(): JointOperationSubject? = resolver.resolve(
        account = account,
        jointAccount = jointAccount,
        operation = operation,
        network = network,
        currencies = listOf(token),
    )

    private companion object {
        const val SAFE_ADDRESS = "0x5afe000000000000000000000000000000000001"
    }
}