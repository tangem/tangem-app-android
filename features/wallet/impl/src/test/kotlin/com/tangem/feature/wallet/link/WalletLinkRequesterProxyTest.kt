package com.tangem.feature.wallet.link

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.registration.WalletLinkRequester
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class WalletLinkRequesterProxyTest {

    private val userWallet: UserWallet = mockk()

    @Test
    fun `GIVEN component attached WHEN requestLink THEN returns the component result`() = runTest {
        // Arrange
        val proxy = WalletLinkRequesterProxy()
        val component = mockk<WalletLinkRequester> {
            coEvery { requestLink(userWallet) } returns WalletLinkRequester.Result.Linked
        }
        proxy.componentRequester.value = component

        // Act
        val actual = proxy.requestLink(userWallet)

        // Assert
        assertThat(actual).isEqualTo(WalletLinkRequester.Result.Linked)
    }

    @Test
    fun `GIVEN no component attached WHEN requestLink THEN returns unavailable`() = runTest {
        // Arrange
        val proxy = WalletLinkRequesterProxy()

        // Act
        val actual = runCatching { proxy.requestLink(userWallet) }

        // Assert
        assertThat(actual.getOrNull()).isEqualTo(WalletLinkRequester.Result.Unavailable)
    }

    @Test
    fun `GIVEN no component attached WHEN caller cancelled while waiting THEN cancellation propagates`() = runTest {
        // Arrange
        val proxy = WalletLinkRequesterProxy()
        var result: WalletLinkRequester.Result? = null
        val caller = launch { result = proxy.requestLink(userWallet) }
        runCurrent()

        // Act
        caller.cancel()
        advanceUntilIdle()

        // Assert
        assertThat(caller.isCancelled).isTrue()
        assertThat(result).isNull()
    }
}