package com.tangem.lib.auth.http

import arrow.core.right
import com.tangem.lib.auth.api.RequiresSessionAuth
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.lib.auth.session.WalletNotAuthorizedErrorParser
import com.tangem.lib.auth.session.WalletRegistrar
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.AppCoroutineScope
import dagger.Lazy
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import retrofit2.Invocation
import java.lang.reflect.Method

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class StaleWalletLinkCleanerTest {

    private val walletRegistrar: WalletRegistrar = mockk()

    @BeforeEach
    fun setup() {
        clearMocks(walletRegistrar)
        coEvery { walletRegistrar.forgetRefusedRegistration(any()) } returns Unit.right()
    }

    @Test
    fun `GIVEN refusal with a hex wallet id WHEN response handled THEN the Base64 wallet id is forgotten`() = runTest {
        // Arrange
        val cleaner = createCleaner()
        val response = response(code = 403, body = refusal(walletId = "0A0B0C"))

        // Act
        cleaner.onResponse(response)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { walletRegistrar.forgetRefusedRegistration("CgsM") }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN response that is not a usable refusal WHEN response handled THEN nothing is forgotten`(
        model: IgnoredModel,
    ) = runTest {
        // Arrange
        val cleaner = createCleaner()
        val response = response(code = model.code, body = model.body, isSessionAuth = model.isSessionAuth)

        // Act
        cleaner.onResponse(response)
        runCurrent()

        // Assert
        coVerify(exactly = 0) { walletRegistrar.forgetRefusedRegistration(any()) }
    }

    @Test
    fun `GIVEN response other than 403 WHEN response handled THEN its body is not read`() = runTest {
        // Arrange
        val cleaner = createCleaner()
        val body: ResponseBody = mockk(relaxed = true)
        val response = response(code = 200, body = "").newBuilder().body(body).build()

        // Act
        cleaner.onResponse(response)

        // Assert
        verify(exactly = 0) { body.source() }
    }

    private fun provideTestModels() = listOf(
        IgnoredModel(name = "unannotated endpoint", body = refusal(walletId = "0A0B0C"), isSessionAuth = false),
        IgnoredModel(name = "status other than 403", body = refusal(walletId = "0A0B0C"), code = 401),
        IgnoredModel(name = "another 403 code", body = """{"code":"FORBIDDEN","walletId":"0A0B0C"}"""),
        IgnoredModel(name = "no wallet id", body = """{"code":"WALLET_NOT_AUTHORIZED"}"""),
        IgnoredModel(name = "malformed hex wallet id", body = refusal(walletId = "not-hex")),
        IgnoredModel(name = "body that is not json", body = "Forbidden"),
    )

    private fun TestScope.createCleaner(): StaleWalletLinkCleaner {
        val appScope = object : AppCoroutineScope, CoroutineScope by backgroundScope {}
        return StaleWalletLinkCleaner(
            errorParser = WalletNotAuthorizedErrorParser(NetworkJsonFactory.create()),
            walletRegistrar = Lazy { walletRegistrar },
            appScope = appScope,
        )
    }

    private fun refusal(walletId: String): String {
        return """{"message":"Wallet is not registered for this device","error":"Forbidden","statusCode":403,""" +
            """"code":"WALLET_NOT_AUTHORIZED","walletId":"$walletId"}"""
    }

    private fun response(code: Int, body: String, isSessionAuth: Boolean = true): Response {
        val method = mockk<Method>(relaxed = true)
        every { method.isAnnotationPresent(RequiresSessionAuth::class.java) } returns isSessionAuth
        val invocation = mockk<Invocation>()
        every { invocation.method() } returns method

        val request = Request.Builder()
            .url("https://example.com/api/v1/foo")
            .tag(Invocation::class.java, invocation)
            .build()

        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("message")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }

    internal data class IgnoredModel(
        val name: String,
        val body: String,
        val code: Int = 403,
        val isSessionAuth: Boolean = true,
    ) {
        override fun toString(): String = name
    }
}