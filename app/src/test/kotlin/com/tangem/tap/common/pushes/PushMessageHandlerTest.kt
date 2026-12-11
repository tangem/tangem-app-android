package com.tangem.tap.common.pushes

import android.net.Uri
import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.core.navigation.impl.deeplink.DeepLinkHandlerRegistry
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.net.URI
import javax.inject.Provider

/**
 * Characterization of the foreground push path.
 *
 * A `link` payload reaching this class at all is new: before it was routed like `deeplink`, the converter
 * returned `null` for one and `onMessageReceived` bailed out. These cases pin both that addition and the
 * pre-existing flat-key reaction it must not have displaced.
 */
private val openableFromPush = DeepLinkHandler {}

private val notOpenableFromPush = object : DeepLinkHandler {
    override val isOpenableFromPush: Boolean = false

    override fun handle(request: DeepLinkRequest) = Unit
}

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PushMessageHandlerTest {

    private val tokenDetailsPushHandler: TokenDetailsPushHandler = mockk(relaxed = true)

    private val jointAccountPushHandler: JointAccountPushHandler = mockk(relaxed = true)

    private val handler = PushMessageHandler(
        deepLinkHandlerRegistry = DeepLinkHandlerRegistry(
            handlers = mapOf(
                "tangem://token" to openableFromPush,
                "tangem://joint_account" to openableFromPush,
                "tangem://main" to openableFromPush,
                "tangem://wc" to notOpenableFromPush,
                "tangem://redirect_sell" to notOpenableFromPush,
            ).mapValues { (_, handler) -> Provider { handler } },
        ),
        tokenDetailsPushHandler = tokenDetailsPushHandler,
        jointAccountPushHandler = jointAccountPushHandler,
    )

    /**
     * `Uri.parse` is not available on the JVM, so it is redirected to a [URI]-based parser. The authority is read
     * instead of the host because hosts such as `redirect_sell` contain an underscore, which [URI] refuses to
     * expose as a host.
     *
     * The fakes are built up front rather than inside the `answers` block: creating a mock while MockK is
     * answering another one corrupts its recording state. [PayloadToDeeplinkConverter] is pure, so the exact set
     * of URLs the cases produce can be computed here without touching Android.
     */
    @BeforeAll
    fun mockUriParsing() {
        val urisByString = provideTestModels()
            .mapNotNull { PayloadToDeeplinkConverter.convert(it.payload) }
            .distinct()
            .associateWith(::fakeUri)

        mockkStatic(Uri::class)
        every { Uri.parse(any()) } answers { urisByString.getValue(firstArg()) }
    }

    @AfterAll
    fun unmockUriParsing() {
        unmockkStatic(Uri::class)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(tokenDetailsPushHandler, jointAccountPushHandler)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun onMessageReceived(model: Model) {
        // Act
        handler.onMessageReceived(model.payload)

        // Assert
        val expectedParams = model.expectedTokenParams
        if (expectedParams != null) {
            verify(exactly = 1) { tokenDetailsPushHandler.handle(expectedParams) }
        } else {
            verify(inverse = true) { tokenDetailsPushHandler.handle(any()) }
        }
        val expectedJointParams = model.expectedJointParams
        if (expectedJointParams != null) {
            verify(exactly = 1) { jointAccountPushHandler.handle(expectedJointParams) }
        } else {
            verify(inverse = true) { jointAccountPushHandler.handle(any()) }
        }
    }

    data class Model(
        val payload: Map<String, String>,
        val expectedTokenParams: Map<String, String>?,
        val expectedJointParams: Map<String, String>? = null,
    )

    private fun provideTestModels() = listOf(
        // The token flat keys the backend sends — the reaction that existed before `link` was routed
        Model(
            payload = mapOf(
                "type" to "token",
                "network_id" to "ethereum",
                "token_id" to "0x123",
                "user_wallet_id" to "wallet123",
            ),
            expectedTokenParams = mapOf(
                "network_id" to "ethereum",
                "token_id" to "0x123",
                "type" to "token",
                "user_wallet_id" to "wallet123",
            ),
        ),
        // A ready-made deeplink still reacts the same way
        Model(
            payload = mapOf("deeplink" to "tangem://token?network_id=ethereum&token_id=0x123"),
            expectedTokenParams = mapOf("network_id" to "ethereum", "token_id" to "0x123"),
        ),
        // New: a `link` pointing at a routable host reacts like a `deeplink`
        Model(
            payload = mapOf("link" to "tangem://token?network_id=ethereum&token_id=0x123"),
            expectedTokenParams = mapOf("network_id" to "ethereum", "token_id" to "0x123"),
        ),
        // A web page has no in-app reaction — a background push must not open a browser
        Model(payload = mapOf("link" to "https://tangem.com/pricing/"), expectedTokenParams = null),
        // Another routable host has no reaction in this path either
        Model(payload = mapOf("link" to "tangem://main"), expectedTokenParams = null),
        // Their handlers are not openable from push, so no routing happens
        Model(payload = mapOf("link" to "tangem://wc?uri=wc:topic@2"), expectedTokenParams = null),
        Model(payload = mapOf("deeplink" to "tangem://redirect_sell?transactionId=1"), expectedTokenParams = null),
        // Tangem Pay keys win over `link` and route to their own host, so no token reaction
        Model(
            payload = mapOf(
                "type" to "card_ready",
                "customer_wallet_id" to "wallet123",
                "link" to "tangem://token?network_id=ethereum&token_id=0x123",
            ),
            expectedTokenParams = null,
        ),
        Model(
            payload = mapOf("type" to "joint_tokens", "user_wallet_id" to "wallet123", "account_id" to "account123"),
            expectedTokenParams = null,
            expectedJointParams = mapOf(
                "user_wallet_id" to "wallet123",
                "account_id" to "account123",
                "type" to "joint_tokens",
            ),
        ),
        // Nothing to convert
        Model(payload = emptyMap(), expectedTokenParams = null),
        Model(payload = mapOf("title" to "Hi", "body" to "There"), expectedTokenParams = null),
    )

    private fun fakeUri(url: String): Uri {
        val parsed = URI.create(url)
        val queryParams = parsed.rawQuery.orEmpty()
            .split("&")
            .filter(String::isNotBlank)
            .associate { param -> param.substringBefore("=") to param.substringAfter("=", missingDelimiterValue = "") }

        return mockk {
            every { scheme } returns parsed.scheme
            every { host } returns parsed.authority
            every { pathSegments } returns parsed.path.orEmpty().split('/').filter(String::isNotEmpty)
            every { queryParameterNames } returns queryParams.keys
            every { getQueryParameter(any()) } answers { queryParams[firstArg()] }
        }
    }
}