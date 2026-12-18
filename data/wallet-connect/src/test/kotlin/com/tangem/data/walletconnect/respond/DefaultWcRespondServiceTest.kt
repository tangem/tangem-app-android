package com.tangem.data.walletconnect.respond

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.reown.walletkit.client.Wallet
import com.tangem.data.walletconnect.sdk.WcSdk
import com.tangem.domain.walletconnect.model.sdkcopy.WcAppMetaData
import com.tangem.domain.walletconnect.model.sdkcopy.WcSdkSessionRequest
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultWcRespondServiceTest {

    private val wcSdk: WcSdk = mockk()

    private val service = DefaultWcRespondService(wcSdk)

    @BeforeEach
    fun resetMocks() {
        clearMocks(wcSdk)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a response WHEN respond THEN the SDK always gets a result to write`(model: RespondModel) = runTest {
        // Arrange
        val paramsSlot = slot<Wallet.Params.SessionRequestResponse>()
        coEvery { wcSdk.respondSessionRequest(capture(paramsSlot)) } answers { paramsSlot.captured.right() }

        // Act
        service.respond(request = REQUEST, response = model.response)

        // Assert
        val expected = Wallet.Params.SessionRequestResponse(
            sessionTopic = TOPIC,
            jsonRpcResponse = Wallet.Model.JsonRpcResponse.JsonRpcResult(id = REQUEST_ID, result = model.sentResult),
        )
        assertThat(paramsSlot.captured).isEqualTo(expected)
    }

    private fun provideTestModels() = listOf(
        RespondModel(response = null, sentResult = ""),
        RespondModel(response = "0xhash", sentResult = "0xhash"),
    )

    data class RespondModel(val response: String?, val sentResult: String)

    private companion object {
        const val TOPIC = "topic"
        const val REQUEST_ID = 1L
        val REQUEST = WcSdkSessionRequest(
            topic = TOPIC,
            chainId = "eip155:137",
            dAppMetaData = WcAppMetaData(name = "", description = "", url = "", icons = listOf(), redirect = ""),
            request = WcSdkSessionRequest.JSONRPCRequest(
                id = REQUEST_ID,
                method = "wallet_addEthereumChain",
                params = "[]",
            ),
        )
    }
}