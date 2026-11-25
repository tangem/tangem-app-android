package com.tangem.data.blockaid

import com.domain.blockaid.models.dapp.CheckDAppResult
import com.domain.blockaid.models.dapp.DAppData
import com.domain.blockaid.models.transaction.CheckTransactionResult
import com.domain.blockaid.models.transaction.TransactionData
import com.domain.blockaid.models.transaction.TransactionParams
import com.google.common.truth.Truth
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyEnterWithNativeCallData
import com.tangem.domain.models.network.Network
import com.tangem.store.datasource.blockaid.BlockAidApi
import com.tangem.store.datasource.blockaid.models.request.DomainScanRequest
import com.tangem.store.datasource.blockaid.models.request.EvmTransactionBulkScanRequest
import com.tangem.store.datasource.blockaid.models.request.EvmTransactionScanRequest
import com.tangem.store.datasource.blockaid.models.request.SolanaTransactionScanRequest
import com.tangem.store.datasource.blockaid.models.response.DomainScanResponse
import com.tangem.store.datasource.blockaid.models.response.SolanaTransactionResponse
import com.tangem.store.datasource.blockaid.models.response.TransactionScanResponse
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.*
import io.mockk.impl.annotations.MockK
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import com.tangem.blockchain.common.TransactionData as SDKTransactionData

class DefaultBlockAidRepositoryTest {

    @MockK
    private lateinit var api: BlockAidApi

    @MockK
    private lateinit var mapper: BlockAidMapper

    private lateinit var repository: DefaultBlockAidRepository

    private val dispatchers = TestingCoroutineDispatcherProvider()

    @BeforeEach
    fun setup() {
        MockKAnnotations.init(this)
        repository = DefaultBlockAidRepository(api, dispatchers, mapper)
    }

    @Test
    fun `when verify app domain then calls api and maps result`() = runTest {
        val url = "https://example.com"
        val domainData = DAppData(url)
        val domainResponse = DomainScanResponse(status = "hit", isMalicious = false)
        val expectedResult = CheckDAppResult.SAFE

        coEvery { api.scanDomain(DomainScanRequest(url)) } returns domainResponse
        every { mapper.mapToDomain(domainResponse) } returns expectedResult

        val result = repository.verifyDAppDomain(domainData)

        Truth.assertThat(result).isEqualTo(expectedResult)
        coVerify { api.scanDomain(DomainScanRequest(url)) }
        verify { mapper.mapToDomain(domainResponse) }
    }

    @Test
    fun `when verify evm transaction then calls scan json rpc and maps result`() = runTest {
        val data = TransactionData(
            chain = "ethereum",
            accountAddress = "0xabc",
            domainUrl = "https://uniswap.org",
            method = "eth_sendTransaction",
            params = TransactionParams.Evm(params = "some-params"),
        )

        val request = mockk<EvmTransactionScanRequest>()
        val response = mockk<TransactionScanResponse>()
        val expectedResult = mockk<CheckTransactionResult>()

        every { mapper.mapToEvmRequest(data) } returns request
        coEvery { api.scanJsonRpc(request) } returns response
        every { mapper.mapToDomain(response) } returns expectedResult

        val result = repository.verifyTransaction(data)

        Truth.assertThat(result).isEqualTo(expectedResult)
        coVerify { api.scanJsonRpc(request) }
        verify { mapper.mapToEvmRequest(data) }
        verify { mapper.mapToDomain(response) }
    }

    @Test
    fun `when verify solana transaction then calls scan solana message and maps result`() = runTest {
        val data = TransactionData(
            chain = "mainnet",
            accountAddress = "/Rd2TLl...",
            domainUrl = "https://example.com",
            method = "signTransaction",
            params = TransactionParams.Solana(transactions = listOf("TX_PAYLOAD_BASE64")),
        )

        val request = mockk<SolanaTransactionScanRequest>()
        val response = mockk<SolanaTransactionResponse>()
        val expectedResult = mockk<CheckTransactionResult>()

        every { mapper.mapToSolanaRequest(data) } returns request
        coEvery { api.scanSolanaMessage(request) } returns response
        every { mapper.mapToDomain(response) } returns expectedResult

        val result = repository.verifyTransaction(data)

        Truth.assertThat(result).isEqualTo(expectedResult)
        coVerify { api.scanSolanaMessage(request) }
        verify { mapper.mapToSolanaRequest(data) }
        verify { mapper.mapToDomain(response) }
    }

    @Test
    fun `GIVEN evm transactions WHEN verify transaction batch THEN one aggregated validation is asked and mapped`() =
        runTest {
            // Arrange
            val network = mockk<Network> { every { id.rawId } returns Network.RawID(value = "ethereum") }
            val transaction = SDKTransactionData.Uncompiled(
                amount = Amount(value = BigDecimal.ZERO, blockchain = Blockchain.Ethereum),
                fee = null,
                sourceAddress = "0x1111111111111111111111111111111111111111",
                destinationAddress = "0x2222222222222222222222222222222222222222",
                extras = EthereumTransactionExtras(callData = EthereumYieldSupplyEnterWithNativeCallData),
            )
            val request = slot<EvmTransactionBulkScanRequest>()
            val response = mockk<TransactionScanResponse>()
            val expected = mockk<CheckTransactionResult>()
            coEvery { api.validateEvmTransactionBulk(capture(request)) } returns listOf(response)
            every { mapper.mapToDomain(response) } returns expected

            // Act
            val actual = repository.verifyTransactionBatch(network = network, transactionDataList = listOf(transaction))

            // Assert
            Truth.assertThat(actual).isEqualTo(expected)
            Truth.assertThat(request.captured.options).containsExactly("validation", "simulation").inOrder()
            Truth.assertThat(request.captured.aggregated).isTrue()
            Truth.assertThat(request.captured.data).hasSize(1)
        }
}