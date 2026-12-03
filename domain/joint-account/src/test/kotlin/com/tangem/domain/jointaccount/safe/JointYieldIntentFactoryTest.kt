package com.tangem.domain.jointaccount.safe

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent.Activation
import com.tangem.domain.jointaccount.model.JointYieldTokenState
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.MockAccounts
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class JointYieldIntentFactoryTest {

    private val networkReader: JointNetworkReader = mockk()
    private val factory = JointYieldIntentFactory(networkReader = networkReader)

    private val network: Network = mockk()
    private val token: CryptoCurrency.Token = mockk {
        every { contractAddress } returns TOKEN
        every { this@mockk.network } returns this@JointYieldIntentFactoryTest.network
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(networkReader)
        coEvery { networkReader.getYieldModuleAddress(MockAccounts.userWalletId, network) } returns MODULE.right()
        coEvery { networkReader.getYieldFactoryAddress(MockAccounts.userWalletId, network) } returns FACTORY.right()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun enable(model: EnableModel) = runTest {
        // Arrange
        stubState(model.state)

        // Act
        val actual = factory.enable(
            userWalletId = MockAccounts.userWalletId,
            token = token,
            safeAddress = SAFE,
            maxNetworkFee = MAX_FEE,
        )

        // Assert
        val expected = JointYieldIntent.Enable(
            tokenContract = TOKEN,
            moduleAddress = MODULE,
            maxNetworkFee = MAX_FEE,
            activation = model.expected,
        )
        assertThat(actual).isEqualTo(expected.right())
    }

    private fun provideTestModels() = listOf(
        EnableModel(
            state = JointYieldTokenState.NO_MODULE,
            expected = Activation.Deploy(factoryAddress = FACTORY, ownerAddress = SAFE),
        ),
        EnableModel(state = state(isInitialized = false), expected = Activation.Init),
        // An approval left from an earlier deployment does not make a never-held token a reactivation
        EnableModel(state = state(isInitialized = false, isAllowedToSpend = true), expected = Activation.Init),
        EnableModel(
            state = state(isInitialized = true, isAllowedToSpend = true),
            expected = Activation.Reactivate(isApprovalIncluded = false),
        ),
        EnableModel(
            state = state(isInitialized = true, isAllowedToSpend = false),
            expected = Activation.Reactivate(isApprovalIncluded = true),
        ),
    )

    @Test
    fun `GIVEN the token is already active WHEN enable THEN YieldStateReached`() = runTest {
        // Arrange
        stubState(state(isInitialized = true, isActive = true))

        // Act
        val actual = factory.enable(
            userWalletId = MockAccounts.userWalletId,
            token = token,
            safeAddress = SAFE,
            maxNetworkFee = MAX_FEE,
        )

        // Assert
        assertThat(actual).isEqualTo(JointOperationCreateError.YieldStateReached.left())
    }

    @Test
    fun `GIVEN the state cannot be read WHEN enable THEN Failed with the cause`() = runTest {
        // Arrange
        val error = IllegalStateException("rpc")
        coEvery { networkReader.getYieldTokenState(MockAccounts.userWalletId, network, token) } returns error.left()

        // Act
        val actual = factory.enable(
            userWalletId = MockAccounts.userWalletId,
            token = token,
            safeAddress = SAFE,
            maxNetworkFee = MAX_FEE,
        )

        // Assert
        assertThat(actual).isEqualTo(JointOperationCreateError.Failed(cause = error).left())
    }

    @Test
    fun `GIVEN an active token WHEN disable THEN the position is withdrawn from the module`() = runTest {
        // Arrange
        stubState(state(isInitialized = true, isActive = true))

        // Act
        val actual = factory.disable(userWalletId = MockAccounts.userWalletId, token = token)

        // Assert
        assertThat(actual).isEqualTo(JointYieldIntent.Disable(tokenContract = TOKEN, moduleAddress = MODULE).right())
    }

    @Test
    fun `GIVEN a token WHEN send THEN the transfer goes through the module read from the network`() = runTest {
        // Act
        val actual = factory.send(
            userWalletId = MockAccounts.userWalletId,
            token = token,
            recipient = RECIPIENT,
            amountWei = BigInteger.TEN,
        )

        // Assert
        val expected = JointYieldIntent.Send(
            tokenContract = TOKEN,
            moduleAddress = MODULE,
            recipient = RECIPIENT,
            amountWei = BigInteger.TEN,
        )
        assertThat(actual).isEqualTo(expected.right())
    }

    @Test
    fun `GIVEN the module address cannot be read WHEN send THEN Failed with the cause`() = runTest {
        // Arrange
        val cause = IllegalStateException("rpc")
        coEvery { networkReader.getYieldModuleAddress(MockAccounts.userWalletId, network) } returns cause.left()

        // Act
        val actual = factory.send(
            userWalletId = MockAccounts.userWalletId,
            token = token,
            recipient = RECIPIENT,
            amountWei = BigInteger.TEN,
        )

        // Assert
        assertThat(actual).isEqualTo(JointOperationCreateError.Failed(cause).left())
    }

    @Test
    fun `GIVEN the token is not active WHEN disable THEN YieldStateReached`() = runTest {
        // Arrange
        stubState(state(isInitialized = true, isActive = false))

        // Act
        val actual = factory.disable(userWalletId = MockAccounts.userWalletId, token = token)

        // Assert
        assertThat(actual).isEqualTo(JointOperationCreateError.YieldStateReached.left())
    }

    private fun stubState(state: JointYieldTokenState) {
        coEvery { networkReader.getYieldTokenState(MockAccounts.userWalletId, network, token) } returns state.right()
    }

    private fun state(isInitialized: Boolean, isActive: Boolean = false, isAllowedToSpend: Boolean = false) =
        JointYieldTokenState(
            isModuleDeployed = true,
            isInitialized = isInitialized,
            isActive = isActive,
            isAllowedToSpend = isAllowedToSpend,
        )

    data class EnableModel(val state: JointYieldTokenState, val expected: Activation)

    private companion object {
        const val SAFE = "0x5afe000000000000000000000000000000000001"
        const val TOKEN = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val MODULE = "0x2222222222222222222222222222222222222222"
        const val FACTORY = "0x3333333333333333333333333333333333333333"
        const val RECIPIENT = "0x4444444444444444444444444444444444444444"
        val MAX_FEE: BigInteger = BigInteger("1000000")
    }
}