package com.tangem.data.walletmanager

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.walletmanager.SafeTestFixtures.jointNetwork
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.yield.supply.YieldSupplyWrappedNativeFactory
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class InternalTransfersPolicyTest {

    private val wrappedNativeFactory: YieldSupplyWrappedNativeFactory = mockk()
    private val policy = InternalTransfersPolicy(wrappedNativeFactory)

    private val currencyFactory = MockCryptoCurrencyFactory()
    private val ethereum = currencyFactory.ethereum
    private val usdt = currencyFactory.createToken(Blockchain.Ethereum)
    private val chia = currencyFactory.chia

    @BeforeEach
    fun resetMocks() {
        clearMocks(wrappedNativeFactory)
        every { wrappedNativeFactory.create(any()) } returns null
        every { wrappedNativeFactory.create(ethereum.network) } returns usdt
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN currency WHEN shouldInclude THEN internal transfers requested as expected`(model: PolicyModel) {
        // Act
        val actual = policy.shouldInclude(model.currency)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        PolicyModel("lending coin", ethereum, expected = true),
        PolicyModel("coin without a wrapped native", chia, expected = false),
        PolicyModel("token on a lending network", usdt, expected = false),
        PolicyModel("joint coin", ethereum.copy(network = jointNetwork), expected = true),
        PolicyModel("joint token", usdt.copy(network = jointNetwork), expected = false),
    )

    data class PolicyModel(
        val name: String,
        val currency: CryptoCurrency,
        val expected: Boolean,
    ) {
        override fun toString(): String = name
    }
}