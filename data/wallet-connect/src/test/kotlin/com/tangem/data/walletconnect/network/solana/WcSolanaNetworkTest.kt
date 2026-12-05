package com.tangem.data.walletconnect.network.solana

import com.domain.blockaid.models.dapp.CheckDAppResult
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.data.walletconnect.sign.WcMethodUseCaseContext
import com.tangem.data.walletconnect.utils.WcNetworksConverter
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.network.Network
import com.tangem.domain.walletconnect.model.HandleMethodError
import com.tangem.domain.walletconnect.model.WcSession
import com.tangem.domain.walletconnect.model.WcSolanaMethod
import com.tangem.domain.walletconnect.model.sdkcopy.WcAppMetaData
import com.tangem.domain.walletconnect.model.sdkcopy.WcSdkSession
import com.tangem.domain.walletconnect.model.sdkcopy.WcSdkSessionRequest
import com.tangem.domain.walletconnect.repository.WcSessionsManager
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class WcSolanaNetworkTest {

    private val wallet = MockUserWalletFactory.create()
    private val session = testSession()
    private val mainNetwork = MockCryptoCurrencyFactory(wallet).createCoin(Blockchain.Solana).network
    private val customDerivationPath = Network.DerivationPath.Custom("m/44'/501'/1'")
    private val customNetwork = mainNetwork.copy(
        id = Network.ID(value = mainNetwork.rawId, derivationPath = customDerivationPath),
        derivationPath = customDerivationPath,
    )

    private val sessionsManager: WcSessionsManager = mockk {
        every { sessions } returns emptyFlow()
        coEvery { findSessionByTopic(TOPIC) } returns session
    }
    private val networksConverter: WcNetworksConverter = mockk()
    private val signTransactionFactory: WcSolanaSignTransactionUseCase.Factory = mockk(relaxed = true)

    private val network = WcSolanaNetwork(
        moshi = Moshi.Builder().build(),
        sessionsManager = sessionsManager,
        factories = WcSolanaNetwork.Factories(
            messageSign = mockk(relaxed = true),
            signTransaction = signTransactionFactory,
            signAllTransaction = mockk(relaxed = true),
            signAndSendTransaction = mockk(relaxed = true),
        ),
        networksConverter = networksConverter,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(networksConverter, signTransactionFactory)
        coEvery { networksConverter.mainOrAnyWalletNetworkForRequest(CHAIN_ID, session.account) } returns mainNetwork
        coEvery { networksConverter.filterWalletNetworkForRequest(CHAIN_ID, session.account) } returns
            listOf(mainNetwork, customNetwork)
        coEvery { networksConverter.getAddressForWC(wallet.walletId, mainNetwork) } returns MAIN_ADDRESS
        coEvery { networksConverter.getAddressForWC(wallet.walletId, customNetwork) } returns CUSTOM_ADDRESS
        coEvery { networksConverter.findWalletNetworkForRequest(any(), session, any()) } answers {
            when (thirdArg<String>()) {
                MAIN_ADDRESS -> mainNetwork
                CUSTOM_ADDRESS -> customNetwork
                else -> null
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["\"\"", "\"0\"", "\"$FOREIGN_ADDRESS\"", "null"])
    fun `GIVEN feePayer not owned by wallet WHEN toUseCase THEN wallet address used`(feePayer: String) = runTest {
        // Arrange
        val request = createSignTransactionRequest(params = """{"transaction":"$TRANSACTION","feePayer":$feePayer}""")
        val contextSlot = slot<WcMethodUseCaseContext>()
        every { signTransactionFactory.create(capture(contextSlot), any()) } returns mockk(relaxed = true)

        // Act
        val result = network.toUseCase(request)

        // Assert
        assertThat(result.isRight()).isTrue()
        assertThat(contextSlot.captured.network).isEqualTo(mainNetwork)
        assertThat(contextSlot.captured.accountAddress).isEqualTo(MAIN_ADDRESS)
    }

    @Test
    fun `GIVEN feePayer missing WHEN toUseCase THEN wallet address used`() = runTest {
        // Arrange
        val request = createSignTransactionRequest(params = """{"transaction":"$TRANSACTION"}""")
        val contextSlot = slot<WcMethodUseCaseContext>()
        every { signTransactionFactory.create(capture(contextSlot), any()) } returns mockk(relaxed = true)

        // Act
        val result = network.toUseCase(request)

        // Assert
        assertThat(result.isRight()).isTrue()
        assertThat(contextSlot.captured.network).isEqualTo(mainNetwork)
        assertThat(contextSlot.captured.accountAddress).isEqualTo(MAIN_ADDRESS)
        coVerify(exactly = 0) { networksConverter.findWalletNetworkForRequest(any(), any(), any()) }
    }

    @Test
    fun `GIVEN feePayer matches custom derivation WHEN toUseCase THEN that derivation used`() = runTest {
        // Arrange
        val request = createSignTransactionRequest(
            params = """{"transaction":"$TRANSACTION","feePayer":"$CUSTOM_ADDRESS"}""",
        )
        val contextSlot = slot<WcMethodUseCaseContext>()
        val methodSlot = slot<WcSolanaMethod.SignTransaction>()
        every { signTransactionFactory.create(capture(contextSlot), capture(methodSlot)) } returns
            mockk(relaxed = true)

        // Act
        val result = network.toUseCase(request)

        // Assert
        assertThat(result.isRight()).isTrue()
        assertThat(contextSlot.captured.network).isEqualTo(customNetwork)
        assertThat(contextSlot.captured.accountAddress).isEqualTo(CUSTOM_ADDRESS)
        assertThat(contextSlot.captured.networkDerivationsCount).isEqualTo(2)
        assertThat(methodSlot.captured).isEqualTo(
            WcSolanaMethod.SignTransaction(transaction = TRANSACTION, address = CUSTOM_ADDRESS),
        )
    }

    @Test
    fun `GIVEN wallet address unresolvable WHEN toUseCase THEN returns error`() = runTest {
        // Arrange
        coEvery { networksConverter.getAddressForWC(wallet.walletId, mainNetwork) } returns null
        val request = createSignTransactionRequest(params = """{"transaction":"$TRANSACTION","feePayer":""}""")

        // Act
        val result = network.toUseCase(request)

        // Assert
        assertThat(result.leftOrNull()).isInstanceOf(HandleMethodError.UnknownError::class.java)
        coVerify(exactly = 0) { signTransactionFactory.create(any(), any()) }
    }

    @Test
    fun `GIVEN no Solana network in portfolio WHEN toUseCase THEN returns error`() = runTest {
        // Arrange
        coEvery { networksConverter.mainOrAnyWalletNetworkForRequest(CHAIN_ID, session.account) } returns null
        val request = createSignTransactionRequest(params = """{"transaction":"$TRANSACTION","feePayer":""}""")

        // Act
        val result = network.toUseCase(request)

        // Assert
        assertThat(result.leftOrNull()).isInstanceOf(HandleMethodError.UnknownError::class.java)
        coVerify(exactly = 0) { signTransactionFactory.create(any(), any()) }
    }

    private fun createSignTransactionRequest(params: String): WcSdkSessionRequest {
        return WcSdkSessionRequest(
            topic = TOPIC,
            chainId = CHAIN_ID,
            dAppMetaData = emptyMetadata(),
            request = WcSdkSessionRequest.JSONRPCRequest(
                id = 1L,
                method = "solana_signTransaction",
                params = params,
            ),
        )
    }

    private fun testSession(): WcSession {
        return WcSession(
            wallet = wallet,
            networks = setOf(),
            account = Account.Personal.createMainAccount(wallet.walletId),
            securityStatus = CheckDAppResult.FAILED_TO_VERIFY,
            connectingTime = 0L,
            sdkModel = WcSdkSession(
                topic = TOPIC,
                namespaces = mapOf(),
                appMetaData = emptyMetadata(),
            ),
            shouldShowWalletInfo = false,
        )
    }

    private fun emptyMetadata(): WcAppMetaData {
        return WcAppMetaData(name = "", description = "", url = "", icons = listOf(), redirect = "")
    }

    private companion object {
        const val TOPIC = "topic"
        const val CHAIN_ID = "solana:5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp"
        const val TRANSACTION = "AQAAAA=="
        const val MAIN_ADDRESS = "7Np41oeYqPefeNQEHSv1UDhYrehxin3NStELsSKCT4K2"
        const val CUSTOM_ADDRESS = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM"
        const val FOREIGN_ADDRESS = "4Nd1mBQtrMJVYVfKf2PJy9NZUZdTAsp7D4xWLs4gDB4T"
    }
}