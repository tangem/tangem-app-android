package com.tangem.features.onramp.deeplink

import android.net.Uri
import arrow.core.Either
import com.tangem.features.onramp.OnrampFeatureEntry
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.logging.TangemLogger
import io.mockk.*
import kotlinx.coroutines.CoroutineScope
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultBuyDeepLinkHandlerTest {

    private val router: Router = mockk(relaxed = true)
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase = mockk()

    private val handler = DefaultBuyDeepLinkHandler(getSelectedWalletSyncUseCase)

    @BeforeEach
    fun setUp() {
        clearMocks(router, getSelectedWalletSyncUseCase)
        mockkObject(TangemLogger)
        every { TangemLogger.e(any(), any(), any()) } just Runs
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(TangemLogger)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN selected wallet WHEN handled THEN opens buy for that wallet exactly once`(walletId: String) {
        // Arrange
        val userWalletId = UserWalletId(walletId)
        val userWallet: UserWallet = mockk { every { this@mockk.walletId } returns userWalletId }
        every { getSelectedWalletSyncUseCase() } returns Either.Right(userWallet)

        // Act
        handler.handle(createRequest())

        // Assert
        verify(exactly = 1) { getSelectedWalletSyncUseCase() }
        verify(exactly = 1) { router.push(OnrampFeatureEntry.Buy(userWalletId), any()) }
        confirmVerified(router, getSelectedWalletSyncUseCase)
        verify(exactly = 0) { TangemLogger.e(any(), any(), any()) }
    }

    @Test
    fun `GIVEN no selected wallet WHEN handled THEN logs error without navigation`() {
        // Arrange
        val error = GetUserWalletError.UserWalletNotFound
        every { getSelectedWalletSyncUseCase() } returns Either.Left(error)

        // Act
        handler.handle(createRequest())

        // Assert
        verify(exactly = 1) { getSelectedWalletSyncUseCase() }
        verify { router wasNot Called }
        verify(exactly = 1) { TangemLogger.e("Error on getting user wallet: $error", any(), any()) }
        confirmVerified(getSelectedWalletSyncUseCase)
    }

    private fun provideTestModels() = listOf("0011223344556677", "8899AABBCCDDEEFF")

    private fun createRequest() = DeepLinkRequest(
        uri = mockk<Uri>(),
        queryParams = emptyMap(),
        scope = mockk<CoroutineScope>(),
        isFromOnNewIntent = false,
        router = router,
    )
}