package com.tangem.data.tangempay.datasource

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.tangempay.WithdrawalSignatureResult
import com.tangem.sdk.api.TangemSdkManager
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class DefaultTangemPayAuthDataSourceTest {

    private val tangemSdkManager: TangemSdkManager = mockk()
    private val tangemPayHotSdkManager: TangemPayHotSdkManager = mockk()
    private val hotWallet: UserWallet.Hot = mockk()

    private val dataSource = DefaultTangemPayAuthDataSource(
        tangemSdkManager = tangemSdkManager,
        tangemPayHotSdkManager = tangemPayHotSdkManager,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(tangemSdkManager, tangemPayHotSdkManager, hotWallet)
    }

    @Test
    fun `GIVEN a message WHEN signPersonalMessage THEN its EIP-191 hash is signed with the given key`() = runTest {
        // Arrange
        val hash = slot<String>()
        val expected = WithdrawalSignatureResult.Success(signature = "sig")
        coEvery { tangemPayHotSdkManager.signHash(hotWallet, capture(hash), DERIVATION_PATH) } returns expected.right()

        // Act
        val actual = dataSource.signPersonalMessage(
            userWallet = hotWallet,
            message = "hello",
            derivationPath = DERIVATION_PATH,
        )

        // Assert
        assertThat(actual).isEqualTo(expected.right())
        assertThat(hash.captured).ignoringCase().isEqualTo(HELLO_PERSONAL_MESSAGE_HASH)
    }

    private companion object {
        val DERIVATION_PATH = DerivationPath("m/44'/60'/999997'/0/0")
        const val HELLO_PERSONAL_MESSAGE_HASH = "50b2c43fd39106bafbba0da34fc430e1f91e3c96ea2acee2bc34119f92b37750"
    }
}