package com.tangem.feature.swap.model

import androidx.compose.runtime.MutableState
import arrow.core.left
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.ui.PermissionDataState
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

internal class SwapModelTronGaslessDexFeeTest : SwapModelTestBase() {

    private val swapDataModel: SwapDataModel = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        clearMocks(swapInteractor, isEvmGaslessFeeSupportedForNetwork)
        setUpBase()
        coEvery {
            swapInteractor.loadSwapFee(
                quotesLoadedState = any(),
                fromStatus = any(),
                toStatus = any(),
                amount = any(),
                swapData = any(),
                selectedFeeToken = any(),
                isGasless = any(),
                txType = any(),
            )
        } returns GetFeeError.UnknownError.left()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadFeeExtended {

        @Test
        fun `GIVEN Tron DEX swap WHEN loadFeeExtended THEN loads gasless fee for quoted swap data`() =
            runTest {
                // Arrange
                val fromStatus = swapCurrencyStatus(currency = token(Blockchain.Tron))
                val model = createLoadedModel(fromStatus)

                // Act
                model.feeSelectorRepository.loadFeeExtended(selectedToken = null)

                // Assert
                coVerify(exactly = 1) {
                    swapInteractor.loadSwapFee(
                        quotesLoadedState = any(),
                        fromStatus = fromStatus,
                        toStatus = any(),
                        amount = any(),
                        swapData = swapDataModel,
                        selectedFeeToken = null,
                        isGasless = true,
                        txType = any(),
                    )
                }
            }

        @Test
        fun `GIVEN EVM DEX swap and EVM gasless supported WHEN loadFeeExtended THEN loads gasless fee for quoted swap data`() =
            runTest {
                // Arrange
                every { isEvmGaslessFeeSupportedForNetwork(any()) } returns true
                val fromStatus = swapCurrencyStatus(currency = token(Blockchain.Ethereum))
                val model = createLoadedModel(fromStatus)

                // Act
                model.feeSelectorRepository.loadFeeExtended(selectedToken = null)

                // Assert
                coVerify(exactly = 1) {
                    swapInteractor.loadSwapFee(
                        quotesLoadedState = any(),
                        fromStatus = fromStatus,
                        toStatus = any(),
                        amount = any(),
                        swapData = swapDataModel,
                        selectedFeeToken = null,
                        isGasless = true,
                        txType = any(),
                    )
                }
            }

        @Test
        fun `GIVEN EVM DEX swap without EVM gasless support WHEN loadFeeExtended THEN network is not supported`() =
            runTest {
                // Arrange
                every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
                val fromStatus = swapCurrencyStatus(currency = token(Blockchain.Ethereum))
                val swapModel = createLoadedModel(fromStatus)

                // Act
                val result = swapModel.feeSelectorRepository.loadFeeExtended(selectedToken = null)

                // Assert
                assertThat(result).isEqualTo(GetFeeError.GaslessError.NetworkIsNotSupported.left())
                coVerify(exactly = 0) {
                    swapInteractor.loadSwapFee(any(), any(), any(), any(), any(), any(), any(), any())
                }
            }
    }

    private fun createLoadedModel(fromStatus: com.tangem.domain.swap.models.SwapCurrencyStatus): SwapModel {
        val provider = swapProvider()
        val quoteState = quotesLoadedState(provider = provider, permissionState = PermissionDataState.Empty).also {
            every { it.txType } returns null
            every { it.swapDataModel } returns swapDataModel
        }
        return createModel().apply {
            dataState = dataState.copy(
                fromSwapCurrencyStatus = fromStatus,
                toSwapCurrencyStatus = swapCurrencyStatus(),
                selectedProvider = provider,
                lastLoadedSwapStates = mapOf(provider to quoteState),
            )
            setLastAmount("10")
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun SwapModel.setLastAmount(amount: String) {
        val field = SwapModel::class.java.getDeclaredField("lastAmount").apply { isAccessible = true }
        (field.get(this) as MutableState<String>).value = amount
    }

    private fun token(blockchain: Blockchain): CryptoCurrency.Token = mockk(relaxed = true) {
        every { network.rawId } returns blockchain.toNetworkId()
        every { decimals } returns 6
    }
}